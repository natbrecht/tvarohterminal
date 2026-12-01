package com.tvaroh.terminal.ui

import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.NotificationManagerCompat
import com.tvaroh.terminal.data.City
import com.tvaroh.terminal.data.ClubMode
import com.tvaroh.terminal.data.Fmt
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.todayEpochDay
import com.tvaroh.terminal.kupi.KupiClient
import com.tvaroh.terminal.work.Scanner
import com.tvaroh.terminal.work.Scheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val start = remember { Prefs.current }
    val state by Repo.state.collectAsState()

    var city by remember { mutableStateOf(City(start.cityId, start.cityLocId, start.cityName, start.cityDetail)) }
    var cityQuery by remember { mutableStateOf("") }
    var cityResults by remember { mutableStateOf<List<City>>(emptyList()) }
    var citySearching by remember { mutableStateOf(false) }
    var hours by remember { mutableStateOf(start.scanHours.toSet()) }
    var everyOther by remember { mutableStateOf(start.everyOtherDay) }
    var notifyNew by remember { mutableStateOf(start.notifyNew) }
    var notifyUpcoming by remember { mutableStateOf(start.notifyUpcoming) }
    var remindStart by remember { mutableStateOf(start.remindStart) }
    var remindEnd by remember { mutableStateOf(start.remindEnd) }
    var minDiscount by remember { mutableStateOf(start.minDiscount) }
    var club by remember { mutableStateOf(start.clubMode) }
    var hideSelected by remember { mutableStateOf(start.hideSelectedStores) }
    var historyDays by remember { mutableStateOf(start.historyDays) }
    val shops = remember { mutableStateMapOf<String, Boolean>().apply { putAll(Repo.state.value.shops) } }
    var confirmReset by remember { mutableStateOf(false) }
    val notificationsOn = remember { NotificationManagerCompat.from(context).areNotificationsEnabled() }

    LaunchedEffect(cityQuery) {
        val q = cityQuery.trim()
        if (q.length < 2) { cityResults = emptyList(); return@LaunchedEffect }
        delay(400)
        citySearching = true
        cityResults = try { KupiClient.cities(q) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        citySearching = false
    }
    LaunchedEffect(confirmReset) { if (confirmReset) { delay(4000); confirmReset = false } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CardSurface)
                .border(1.dp, GoldDark.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                .padding(20.dp)
                .heightIn(max = 700.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---------- location ----------
            SectionTitle("Location")
            Hint("kupi.cz shows leaflets and branches for this municipality.")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1B1507))
                    .border(1.dp, GoldDeep.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(city.name, color = GoldLight, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    if (city.detail.isNotBlank()) Text(city.detail, color = TextMuted, fontSize = 11.sp)
                }
                if (city.name != "Brno") Chip("Brno") { city = City("582786", "360", "Brno", "Statutární město") }
            }
            Field(null, cityQuery, "Search town or city…") { cityQuery = it }
            if (citySearching) Spinner(18.dp)
            cityResults.take(6).forEach { c ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF060502))
                        .border(1.dp, GoldDark.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                        .clickable { city = c; cityQuery = ""; cityResults = emptyList() }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(c.name, color = TextCream, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("  ${c.detail}", color = TextDim, fontSize = 12.sp, maxLines = 1)
                }
            }

            // ---------- schedule ----------
            SectionTitle("Scan schedule", Modifier.padding(top = 6.dp))
            Hint("Tap hours to scan at (Prague time). New leaflets usually appear Mon–Thu.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                (5..23).forEach { h ->
                    val on = h in hours
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (on) Color(0xFF261E0A) else BgObsidian)
                            .border(1.dp, if (on) GoldMain else GoldDark.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                            .clickable {
                                hours = if (on) (hours - h).ifEmpty { hours } else hours + h
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("%02d".format(h), color = if (on) GoldLight else TextMuted, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center)
                    }
                }
            }
            ToggleRow("Only every other day", everyOther, sub = "Halves the scans; deals may be up to 2 days old") { everyOther = it }
            Hint("Scans at " + hours.sorted().joinToString(", ") { "%02d:00".format(it) } + if (everyOther) ", every 2nd day" else ", daily")

            // ---------- notifications ----------
            SectionTitle("Alerts", Modifier.padding(top = 6.dp))
            if (!notificationsOn) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ActiveSurface)
                        .border(1.dp, GoldMain, RoundedCornerShape(10.dp))
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        .padding(12.dp)
                ) { Text("Notifications are blocked for this app — tap to allow", color = GoldLight, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            }
            ToggleRow("New deals", notifyNew, sub = "A followed item goes on sale (within your caps)") { notifyNew = it }
            ToggleRow("Upcoming heads-up", notifyUpcoming, sub = "Deals announced in leaflets before they start") { notifyUpcoming = it }
            ToggleRow("Starts-today reminder", remindStart, sub = "Morning ping when an announced deal begins") { remindStart = it }
            ToggleRow("Ends-tomorrow reminder", remindEnd, sub = "Last call before a deal you'd want expires") { remindEnd = it }
            Hint("Minimum discount to alert")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 15, 25, 35, 45).forEach { p -> Chip(if (p == 0) "Any" else "−$p %", active = minDiscount == p) { minDiscount = p } }
            }

            // ---------- deals ----------
            SectionTitle("Deals", Modifier.padding(top = 6.dp))
            Hint("Club-card prices (Clubcard, Lidl Plus, Kaufland Card…)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ClubMode.entries.forEach { m -> Chip(m.label, active = club == m) { club = m } }
            }
            ToggleRow("Hide \"selected stores only\" deals", hideSelected) { hideSelected = it }
            Hint("History window (record lows & charts)")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(30, 60, 90, 180).forEach { d -> Chip("$d days", active = historyDays == d) { historyDays = d } }
            }

            // ---------- shops ----------
            SectionTitle("Shops", Modifier.padding(top = 6.dp))
            if (shops.isEmpty()) {
                Hint("Shops appear here after the first scan.")
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("All on") { shops.keys.toList().forEach { shops[it] = true } }
                    Chip("All off") { shops.keys.toList().forEach { shops[it] = false } }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shops.keys.sortedBy { it.lowercase() }.forEach { shop ->
                        ToggleRow(shop, shops[shop] != false) { shops[shop] = it }
                    }
                }
            }

            // ---------- data ----------
            SectionTitle("Data", Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                GhostButton(if (confirmReset) "Re-alert all?" else "Reset alert memory", Modifier.weight(1f), danger = confirmReset) {
                    if (!confirmReset) confirmReset = true else {
                        confirmReset = false
                        scope.launch { Repo.resetSeen() }
                    }
                }
                GhostButton("Clear graph cache", Modifier.weight(1f)) { scope.launch { Repo.clearHistoryCache() } }
            }
            GhostButton("Add home-screen widget", Modifier.fillMaxWidth()) {
                val awm = android.appwidget.AppWidgetManager.getInstance(context)
                val provider = android.content.ComponentName(context, com.tvaroh.terminal.widget.DealsWidgetReceiver::class.java)
                if (!awm.isRequestPinAppWidgetSupported || !awm.requestPinAppWidget(provider, null, null)) {
                    android.widget.Toast.makeText(context, "Long-press your home screen → Widgets → Tvaroh Terminal", android.widget.Toast.LENGTH_LONG).show()
                }
            }
            Hint("Last scan: ${Fmt.time(state.lastScan)}" + (state.lastError?.let { "\n$it" } ?: ""))

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Cancel", color = TextMuted, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onDismiss).padding(12.dp))
                Text(
                    "Save", color = GoldMain, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable {
                            val cityChanged = city.aresId != start.cityId || city.locId != start.cityLocId
                            Prefs.update {
                                it.copy(
                                    cityId = city.aresId, cityLocId = city.locId, cityName = city.name, cityDetail = city.detail,
                                    scanHours = hours.sorted(),
                                    everyOtherDay = everyOther,
                                    parity = if (everyOther && !start.everyOtherDay) Math.floorMod(todayEpochDay(), 2L).toInt() else it.parity,
                                    notifyNew = notifyNew, notifyUpcoming = notifyUpcoming,
                                    remindStart = remindStart, remindEnd = remindEnd,
                                    minDiscount = minDiscount, clubMode = club, hideSelectedStores = hideSelected,
                                    historyDays = historyDays,
                                )
                            }
                            val shopSnapshot = shops.toMap()
                            Scanner.scope.launch {
                                Repo.update { s -> s.copy(shops = s.shops + shopSnapshot) }
                                if (cityChanged) {
                                    // New city = different leaflets; record them silently instead of alerting on everything.
                                    Scanner.scan(context, manual = false, notify = false)
                                } else {
                                    runCatching { com.tvaroh.terminal.widget.DealsWidget.refreshAll(context) }
                                }
                            }
                            Scheduler.ensure(context)
                            onDismiss()
                        }
                        .padding(12.dp)
                )
            }
        }
    }
}
