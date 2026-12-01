package com.tvaroh.terminal.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Single source of truth. Everything lives in two small JSON files in the app's private storage:
 * the main state, and a cache of kupi.cz price-history graphs (kept apart because it is larger
 * and changes less often). Worker, widget and UI all run in the app process and share this object.
 */
object Repo {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
        coerceInputValues = true
    }

    private val mutex = Mutex()
    private val histMutex = Mutex()
    private var stateFile: File? = null
    private var histFile: File? = null

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state

    private val _kupiHistory = MutableStateFlow<Map<String, KupiHistory>>(emptyMap())
    val kupiHistory: StateFlow<Map<String, KupiHistory>> = _kupiHistory

    val scan = MutableStateFlow(ScanProgress())

    private val histSerializer = MapSerializer(String.serializer(), KupiHistory.serializer())

    @Synchronized
    fun init(context: Context) {
        if (stateFile != null) return
        val dir = context.applicationContext.filesDir
        stateFile = File(dir, "state.json")
        histFile = File(dir, "kupi_history.json")
        _state.value = runCatching {
            stateFile!!.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(AppState.serializer(), it) }
        }.getOrNull() ?: AppState()
        _kupiHistory.value = runCatching {
            histFile!!.takeIf { it.exists() }?.readText()?.let { json.decodeFromString(histSerializer, it) }
        }.getOrNull() ?: emptyMap()
    }

    suspend fun update(block: (AppState) -> AppState): AppState = mutex.withLock {
        val next = block(_state.value)
        _state.value = next
        withContext(Dispatchers.IO) { writeAtomic(stateFile, json.encodeToString(AppState.serializer(), next)) }
        next
    }

    suspend fun putHistory(entries: Map<String, KupiHistory>) = histMutex.withLock {
        if (entries.isEmpty()) return@withLock
        val next = _kupiHistory.value + entries
        _kupiHistory.value = next
        withContext(Dispatchers.IO) { writeAtomic(histFile, json.encodeToString(histSerializer, next)) }
    }

    suspend fun clearHistoryCache() = histMutex.withLock {
        _kupiHistory.value = emptyMap()
        withContext(Dispatchers.IO) { histFile?.delete() }
    }

    private fun writeAtomic(target: File?, text: String) {
        target ?: return
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    // ---------- item helpers ----------

    fun newId(): String = UUID.randomUUID().toString().take(12)

    suspend fun upsertItem(item: WatchItem) = update { s ->
        val exists = s.items.any { it.id == item.id }
        val items = if (exists) s.items.map { if (it.id == item.id) item else it } else s.items + item
        s.copy(items = items)
    }

    suspend fun deleteItem(id: String) = update { s ->
        s.copy(
            items = s.items.filterNot { it.id == id },
            deals = s.deals - id,
            matched = s.matched - id,
            seen = s.seen - id,
            history = s.history - id,
        )
    }

    suspend fun setItemNotify(id: String, notify: Boolean) = update { s ->
        s.copy(items = s.items.map { if (it.id == id) it.copy(notify = notify) else it })
    }

    suspend fun toggleProductExcluded(itemId: String, productId: String) = update { s ->
        s.copy(items = s.items.map { item ->
            if (item.id != itemId) item else {
                val ex = item.excludedProducts
                item.copy(excludedProducts = if (productId in ex) ex - productId else ex + productId)
            }
        })
    }

    suspend fun setShopEnabled(shop: String, enabled: Boolean) = update { s ->
        s.copy(shops = s.shops + (shop to enabled))
    }

    suspend fun setAllShops(enabled: Boolean) = update { s ->
        s.copy(shops = s.shops.mapValues { enabled })
    }

    suspend fun resetSeen() = update { s ->
        s.copy(seen = emptyMap(), startNotified = emptyList(), endNotified = emptyList())
    }
}
