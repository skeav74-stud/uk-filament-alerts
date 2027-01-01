package uk.filament.alerts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import androidx.work.Worker
import androidx.work.WorkerParameters

private class Alert(val rank: Int, val title: String, val text: String, val url: String)

class CheckWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("alerts", Context.MODE_PRIVATE)
        val alerts = mutableListOf<Alert>()
        val shopsOk = runCatching { shopAlerts(prefs, alerts) }.isSuccess
        val feed = prefs.getString("feed", "")!!
        if (feed.isNotEmpty()) runCatching { keepaAlerts(prefs, feed, alerts) }
        val sorted = alerts.sortedBy { it.rank }
        sorted.take(8).forEach { notify(it) }
        if (sorted.size > 8) notify(Alert(9, "${sorted.size - 8} more deals", "Open the app to see them", ""))
        return if (shopsOk) Result.success() else Result.retry()
    }

    private fun shopAlerts(prefs: SharedPreferences, alerts: MutableList<Alert>) {
        val deals = loadDeals()
        val target = prefs.getFloat("target", 7.5f)
        val maxRolls = prefs.getInt("rolls", 10)
        val firstRun = !prefs.contains("seen")
        val seen = prefs.getStringSet("seen", emptySet())!!
        val wasOut = prefs.getStringSet("out", emptySet())!!
        // Keep old marks for shops that failed this time, so they are not announced twice.
        val staleIds = deals.filter { it.stale }.map { it.id }.toSet()
        val marks = seen.filter { it.substringAfter(':') in staleIds }.toMutableSet()

        for (d in deals.filter { !it.stale && it.inStock && it.minOrder <= maxRolls }) {
            val found = mutableListOf<Triple<Int, String, String>>()
            if (d.possibleError) found += Triple(0, "error", "Possible pricing error")
            if (d.dropFrom > 0) found += Triple(1, "drop", "Big price drop")
            if (d.offer.isNotEmpty()) found += Triple(2, "offer", d.offer)
            if (d.id in wasOut && d.perKg <= target * 1.5) found += Triple(3, "stock", "Back in stock")
            if (d.perKg <= target) found += Triple(4, "target", "Below your price")
            if (d.onSale) found += Triple(5, "sale", "New sale")
            var best: Triple<Int, String, String>? = null
            for (f in found) {
                val mark = "${f.second}:${d.id}"
                marks += mark
                if (mark !in seen && best == null) best = f
            }
            val minimum = if (d.minOrder == 0) " (check minimum order)"
                else if (d.minOrder > 1) " (min ${d.minOrder} rolls)" else ""
            if (!firstRun && best != null) alerts += Alert(best.first,
                "%s: £%.2f/kg at %s".format(best.third, d.perKg, d.shop), d.name + minimum, d.url)
        }
        prefs.edit()
            .putStringSet("seen", marks)
            .putStringSet("out", deals.filter { !it.inStock }.map { it.id }.toSet())
            .apply()
    }

    private fun keepaAlerts(prefs: SharedPreferences, feed: String, alerts: MutableList<Alert>) {
        val items = loadFeed(feed)
        val firstRun = !prefs.contains("keepa")
        val seen = prefs.getStringSet("keepa", emptySet())!!
        val now = items.map { "${it.title}|${it.link}" }.toSet()
        if (!firstRun) items.filter { "${it.title}|${it.link}" !in seen }
            .forEach { alerts += Alert(1, "Keepa alert (Amazon)", it.title, it.link) }
        prefs.edit().putStringSet("keepa", now).apply()
    }

    private fun notify(a: Alert) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("deals", "Filament deals", NotificationManager.IMPORTANCE_HIGH))
        val intent = if (a.url.isEmpty()) Intent(applicationContext, MainActivity::class.java)
            else Intent(Intent.ACTION_VIEW, Uri.parse(a.url))
        val id = (a.url + a.title).hashCode()
        val open = PendingIntent.getActivity(applicationContext, id, intent, PendingIntent.FLAG_IMMUTABLE)
        manager.notify(id, Notification.Builder(applicationContext, "deals")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(a.title)
            .setContentText(a.text)
            .setStyle(Notification.BigTextStyle().bigText(a.text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }
}
