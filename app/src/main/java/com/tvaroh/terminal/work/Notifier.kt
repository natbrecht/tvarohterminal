package com.tvaroh.terminal.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tvaroh.terminal.MainActivity
import com.tvaroh.terminal.R
import com.tvaroh.terminal.data.DealView
import com.tvaroh.terminal.data.Fmt

object Notifier {
    const val CH_DEALS = "deals"
    const val CH_HEADSUP = "headsup"
    const val CH_REMIND = "reminders"
    private const val GROUP = "tvaroh_deals"
    private const val GOLD = 0xFFFFD700.toInt()

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_DEALS, "New deals", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A followed item is on sale (and under your caps)"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_HEADSUP, "Upcoming deals", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Deals announced in leaflets before they start"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_REMIND, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A deal starts today or ends tomorrow"
            }
        )
    }

    private fun openItem(context: Context, itemId: String, req: Int): PendingIntent {
        val i = Intent(context, MainActivity::class.java)
            .setData(Uri.parse("tvaroh://item/$itemId"))
            .putExtra(MainActivity.EXTRA_ITEM, itemId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun line(v: DealView, withValidity: Boolean = true): String {
        val d = v.deal
        val parts = ArrayList<String>()
        parts += "${d.shop} ${Fmt.kc(d.price)}" + (d.discountPct?.let { " (−$it %)" } ?: "")
        d.perKg?.let { parts += Fmt.perKg(it, v.massUnit) }
        v.kcPerProtein?.let { parts += Fmt.kcPerProteinShort(it) }
        if (d.clubOnly) parts += "club"
        if (withValidity) parts += Fmt.validity(d)
        return parts.joinToString(" · ")
    }

    private fun notifyOne(
        context: Context,
        id: Int,
        channel: String,
        title: String,
        lines: List<String>,
        itemId: String,
    ) {
        if (lines.isEmpty()) return
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val style = NotificationCompat.InboxStyle()
        lines.take(6).forEach { style.addLine(it) }
        if (lines.size > 6) style.setSummaryText("+${lines.size - 6} more")
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_tvaroh)
            .setColor(GOLD)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(style)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setContentIntent(openItem(context, itemId, id))
            .build()
        try {
            nm.notify(id, n)
        } catch (_: SecurityException) {
        }
    }

    fun post(context: Context, alerts: List<ItemAlerts>) {
        var posted = 0
        for (a in alerts) {
            val base = a.item.id.hashCode() and 0x0FFFFFFF
            if (a.fresh.isNotEmpty()) {
                val t = if (a.fresh.size == 1) "${a.item.title} · on sale" else "${a.item.title} · ${a.fresh.size} new deals"
                notifyOne(context, base * 4, CH_DEALS, t, a.fresh.map { line(it) }, a.item.id); posted++
            }
            if (a.headsUp.isNotEmpty()) {
                val first = a.headsUp.first().deal.validFrom
                val whenTxt = first?.let { "from " + Fmt.day(it) } ?: "soon"
                val t = "Heads-up: ${a.item.title} $whenTxt"
                notifyOne(context, base * 4 + 1, CH_HEADSUP, t, a.headsUp.map { line(it) }, a.item.id); posted++
            }
            if (a.starting.isNotEmpty()) {
                notifyOne(context, base * 4 + 2, CH_REMIND, "Starts today: ${a.item.title}", a.starting.map { line(it, false) }, a.item.id); posted++
            }
            if (a.ending.isNotEmpty()) {
                notifyOne(context, base * 4 + 3, CH_REMIND, "Ends tomorrow: ${a.item.title}", a.ending.map { line(it, false) }, a.item.id); posted++
            }
        }
        if (posted > 1) {
            val nm = NotificationManagerCompat.from(context)
            if (!nm.areNotificationsEnabled()) return
            val summary = NotificationCompat.Builder(context, CH_DEALS)
                .setSmallIcon(R.drawable.ic_stat_tvaroh)
                .setColor(GOLD)
                .setContentTitle("Tvaroh Terminal")
                .setContentText("$posted updates on your watchlist")
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .build()
            try {
                nm.notify(1, summary)
            } catch (_: SecurityException) {
            }
        }
    }
}
