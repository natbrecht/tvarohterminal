package com.tvaroh.terminal

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.ui.BgObsidian
import com.tvaroh.terminal.ui.HomeScreen
import com.tvaroh.terminal.ui.ItemDetailScreen
import com.tvaroh.terminal.ui.ItemEditorScreen
import com.tvaroh.terminal.ui.ProductSheet
import com.tvaroh.terminal.ui.ScanOverlay
import com.tvaroh.terminal.ui.SettingsDialog
import com.tvaroh.terminal.work.Scanner
import com.tvaroh.terminal.work.Scheduler
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    companion object {
        const val EXTRA_ITEM = "item_id"
    }

    private var pendingItem by mutableStateOf<String?>(null)

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) pendingItem = intent.getStringExtra(EXTRA_ITEM)
        askNotificationsOnce()
        setContent { Root(pendingItem) { pendingItem = null } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_ITEM)?.let { pendingItem = it }
    }

    override fun onResume() {
        super.onResume()
        // Catch up on a missed slot (phone was offline / in deep Doze) the moment the app is opened.
        if (Repo.state.value.items.isNotEmpty() && !Repo.scan.value.running && Scheduler.isDue(Prefs.current)) {
            Scanner.launch(this, manual = false, notify = true)
        }
    }

    private fun askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        if (Prefs.current.notifPermissionAsked) return
        Prefs.update { it.copy(notifPermissionAsked = true) }
        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

private enum class Scr { HOME, DETAIL, EDIT }

@Composable
private fun Root(pendingItem: String?, consumePending: () -> Unit) {
    var scr by rememberSaveable { mutableStateOf(Scr.HOME) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var editPreset by rememberSaveable { mutableStateOf<String?>(null) }
    var editFromDetail by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var overlayHold by remember { mutableStateOf(false) }

    val scan by Repo.scan.collectAsState()
    val settings by Prefs.settings.collectAsState()

    LaunchedEffect(pendingItem) {
        val id = pendingItem ?: return@LaunchedEffect
        if (Repo.state.value.items.any { it.id == id }) {
            showSettings = false
            sheet = null
            detailId = id
            scr = Scr.DETAIL
        }
        consumePending()
    }
    LaunchedEffect(scan.finishedAt) {
        if (scan.manual && !scan.running && scan.finishedAt > 0 && System.currentTimeMillis() - scan.finishedAt < 2000) {
            overlayHold = true
            delay(1400)
            overlayHold = false
        }
    }

    Box(Modifier.fillMaxSize().background(BgObsidian)) {
        AnimatedContent(
            targetState = scr,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
            label = "screen"
        ) { target ->
            when (target) {
                Scr.HOME -> HomeScreen(
                    onOpenItem = { detailId = it; scr = Scr.DETAIL },
                    onAddItem = { preset -> editId = null; editPreset = preset; editFromDetail = false; scr = Scr.EDIT },
                    onOpenDeal = { v -> sheet = v.item.id to v.deal.productId },
                    onSettings = { showSettings = true },
                )
                Scr.DETAIL -> {
                    val id = detailId
                    if (id == null) {
                        LaunchedEffect(Unit) { scr = Scr.HOME }
                    } else {
                        ItemDetailScreen(
                            itemId = id,
                            onBack = { scr = Scr.HOME },
                            onEdit = { editId = id; editPreset = null; editFromDetail = true; scr = Scr.EDIT },
                            onOpenDeal = { v -> sheet = v.item.id to v.deal.productId },
                            onOpenProduct = { itemId, productId -> sheet = itemId to productId },
                        )
                    }
                }
                Scr.EDIT -> ItemEditorScreen(
                    existingId = editId,
                    preset = editPreset,
                    onBack = { scr = if (editFromDetail) Scr.DETAIL else Scr.HOME },
                    onSaved = { savedId ->
                        if (savedId.isEmpty()) {
                            scr = Scr.HOME
                        } else {
                            detailId = savedId
                            scr = Scr.DETAIL
                        }
                    },
                )
            }
        }

        sheet?.let { (itemId, productId) -> ProductSheet(itemId, productId) { sheet = null } }
        if (showSettings) SettingsDialog { showSettings = false }

        if (scan.manual && (scan.running || overlayHold)) {
            ScanOverlay(scan, settings.cityName) { Scanner.cancel() }
        }
    }
}
