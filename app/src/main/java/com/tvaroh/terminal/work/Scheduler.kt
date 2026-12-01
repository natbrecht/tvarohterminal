package com.tvaroh.terminal.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tvaroh.terminal.data.PRAGUE
import com.tvaroh.terminal.data.Prefs
import com.tvaroh.terminal.data.Repo
import com.tvaroh.terminal.data.Settings
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Scans run at the user's chosen hours (default 07:00 and 18:00). Instead of fragile exact alarms,
 * a cheap hourly WorkManager tick checks whether a scan slot has passed since the last successful
 * scan, so slots are hit within the hour, survive reboots and Doze, and missed slots catch up.
 */
object Scheduler {
    private const val TICK = "tvaroh_tick"
    private const val NOW = "tvaroh_scan_now"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensure(context: Context) {
        val req = PeriodicWorkRequestBuilder<TickWorker>(1, TimeUnit.HOURS)
            .setConstraints(network)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(TICK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Used by the widget's refresh button: runs as soon as there is network. */
    fun scanSoon(context: Context) {
        val req = OneTimeWorkRequestBuilder<ScanWorker>().setConstraints(network).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, req)
    }

    private fun isScanDay(s: Settings, day: Long) = !s.everyOtherDay || Math.floorMod(day, 2L) == s.parity.toLong()

    private fun slotMillis(day: Long, hour: Int): Long =
        LocalDate.ofEpochDay(day).atTime(hour, 0).atZone(PRAGUE).toInstant().toEpochMilli()

    private fun slots(s: Settings, aroundDay: Long): List<Long> {
        val out = ArrayList<Long>()
        for (d in aroundDay - 3..aroundDay + 3) {
            if (!isScanDay(s, d)) continue
            for (h in s.scanHours) out += slotMillis(d, h)
        }
        return out.sorted()
    }

    fun lastSlot(s: Settings, now: Long = System.currentTimeMillis()): Long? {
        val today = LocalDate.now(PRAGUE).toEpochDay()
        return slots(s, today).lastOrNull { it <= now }
    }

    fun nextSlot(s: Settings, now: Long = System.currentTimeMillis()): Long? {
        val today = LocalDate.now(PRAGUE).toEpochDay()
        return slots(s, today).firstOrNull { it > now }
    }

    fun isDue(s: Settings, now: Long = System.currentTimeMillis()): Boolean {
        val last = lastSlot(s, now) ?: return false
        if (Prefs.lastSuccess >= last) return false
        return now - Prefs.lastAttempt > 40 * 60_000L
    }
}

class TickWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Repo.init(applicationContext)
        Prefs.init(applicationContext)
        if (Repo.state.value.items.isEmpty()) return Result.success()
        if (!Scheduler.isDue(Prefs.current)) return Result.success()
        Scanner.scan(applicationContext, manual = false, notify = true)
        return Result.success()
    }
}

class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Repo.init(applicationContext)
        Prefs.init(applicationContext)
        if (Repo.state.value.items.isEmpty()) return Result.success()
        Scanner.scan(applicationContext, manual = false, notify = true)
        return Result.success()
    }
}
