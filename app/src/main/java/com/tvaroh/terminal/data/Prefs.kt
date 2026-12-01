package com.tvaroh.terminal.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ClubMode(val id: String, val label: String) {
    SHOW("show", "Show & mark"),
    HIDE("hide", "Hide");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: SHOW
    }
}

enum class DealSort(val id: String, val label: String) {
    PER_KG("kg", "Kč/kg"),
    PRICE("price", "Price"),
    PER_PROTEIN("prot", "Kč/g protein"),
    KCAL_PROTEIN("kcalp", "kcal/g protein"),
    DISCOUNT("disc", "Discount"),
    ENDING("end", "Ending");

    fun next(): DealSort = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: PER_KG
    }
}

/** Immutable snapshot of settings so Compose can observe changes. */
data class Settings(
    val cityName: String = "Brno",
    val cityDetail: String = "Statutární město",
    val cityId: String = "582786",
    val cityLocId: String = "360",
    val scanHours: List<Int> = listOf(7, 18),
    val everyOtherDay: Boolean = false,
    val parity: Int = 0,
    val notifyNew: Boolean = true,
    val notifyUpcoming: Boolean = true,
    val remindStart: Boolean = true,
    val remindEnd: Boolean = false,
    val minDiscount: Int = 0,
    val clubMode: ClubMode = ClubMode.SHOW,
    val hideSelectedStores: Boolean = false,
    val historyDays: Int = 90,
    val sort: DealSort = DealSort.PER_KG,
    val notifPermissionAsked: Boolean = false,
)

object Prefs {
    private const val FILE = "tvaroh"
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings
    private lateinit var appContext: Context

    // Not part of Settings because they change on every scan tick.
    var lastAttempt: Long
        get() = sp().getLong("last_attempt", 0L)
        set(v) = sp().edit().putLong("last_attempt", v).apply()

    var lastSuccess: Long
        get() = sp().getLong("last_success", 0L)
        set(v) = sp().edit().putLong("last_success", v).apply()

    fun init(context: Context) {
        appContext = context.applicationContext
        _settings.value = read()
    }

    val current: Settings get() = _settings.value

    private fun sp() = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun read(): Settings {
        val p = sp()
        val d = Settings()
        val hours = p.getString("scan_hours", null)
            ?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.filter { it in 0..23 }?.sorted()
            ?.takeIf { it.isNotEmpty() } ?: d.scanHours
        return Settings(
            cityName = p.getString("city_name", d.cityName) ?: d.cityName,
            cityDetail = p.getString("city_detail", d.cityDetail) ?: d.cityDetail,
            cityId = p.getString("city_id", d.cityId) ?: d.cityId,
            cityLocId = p.getString("city_loc", d.cityLocId) ?: d.cityLocId,
            scanHours = hours,
            everyOtherDay = p.getBoolean("every_other_day", d.everyOtherDay),
            parity = p.getInt("parity", d.parity),
            notifyNew = p.getBoolean("notify_new", d.notifyNew),
            notifyUpcoming = p.getBoolean("notify_upcoming", d.notifyUpcoming),
            remindStart = p.getBoolean("remind_start", d.remindStart),
            remindEnd = p.getBoolean("remind_end", d.remindEnd),
            minDiscount = p.getInt("min_discount", d.minDiscount),
            clubMode = ClubMode.fromId(p.getString("club_mode", null)),
            hideSelectedStores = p.getBoolean("hide_selected", d.hideSelectedStores),
            historyDays = p.getInt("history_days", d.historyDays),
            sort = DealSort.fromId(p.getString("sort", null)),
            notifPermissionAsked = p.getBoolean("notif_asked", false),
        )
    }

    fun update(block: (Settings) -> Settings) {
        val n = block(_settings.value)
        sp().edit()
            .putString("city_name", n.cityName)
            .putString("city_detail", n.cityDetail)
            .putString("city_id", n.cityId)
            .putString("city_loc", n.cityLocId)
            .putString("scan_hours", n.scanHours.sorted().joinToString(","))
            .putBoolean("every_other_day", n.everyOtherDay)
            .putInt("parity", n.parity)
            .putBoolean("notify_new", n.notifyNew)
            .putBoolean("notify_upcoming", n.notifyUpcoming)
            .putBoolean("remind_start", n.remindStart)
            .putBoolean("remind_end", n.remindEnd)
            .putInt("min_discount", n.minDiscount)
            .putString("club_mode", n.clubMode.id)
            .putBoolean("hide_selected", n.hideSelectedStores)
            .putInt("history_days", n.historyDays)
            .putString("sort", n.sort.id)
            .putBoolean("notif_asked", n.notifPermissionAsked)
            .apply()
        _settings.value = n
    }
}
