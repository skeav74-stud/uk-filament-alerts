package uk.filament.alerts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.Worker
import androidx.work.WorkerParameters

class CheckWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val deals = try { loadDeals() } catch (e: Exception) { return Result.retry() }
        val prefs = applicationContext.getSharedPreferences("alerts", Context.MODE_PRIVATE)
        val target = prefs.getFloat("target", 7.5f)
        val firstRun = !prefs.contains("seen")
        val seen = prefs.getStringSet("seen", emptySet())!!
        val stockBefore = prefs.getStringSet("out", emptySet())!!
        val now = mutableSetOf<String>()

        val alerts = mutableListOf<Pair<String, Deal>>()
        for (d in deals.filter { !it.stale }) {
            val reasons = mutableListOf<Pair<String, String>>()
            if (d.inStock && d.possibleError) reasons += "error" to "Possible pricing error"
            if (d.inStock && d.perKg <= target) reasons += "target" to "Below your price"
            if (d.inStock && d.onSale) reasons += "sale" to "New sale"
            if (d.inStock && d.id in stockBefore) alerts += "Back in stock" to d
            for ((key, label) in reasons) {
                val mark = "$key:${d.id}"
                now += mark
                if (mark !in seen) alerts += label to d
            }
        }
        prefs.edit()
            .putStringSet("seen", now)
            .putStringSet("out", deals.filter { !it.inStock }.map { it.id }.toSet())
            .apply()
        // The first check only records what is already there, to avoid a flood.
        if (!firstRun) alerts.distinctBy { it.second.id }.take(8).forEach { notify(it.first, it.second) }
        return Result.success()
    }

    private fun notify(label: String, d: Deal) {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("deals", "Filament deals", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(applicationContext, d.id.hashCode(),
            Intent(Intent.ACTION_VIEW, Uri.parse(d.url)), PendingIntent.FLAG_IMMUTABLE)
        manager.notify(d.id.hashCode(), Notification.Builder(applicationContext, "deals")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("$label: £%.2f/kg at %s".format(d.perKg, d.shop))
            .setContentText(d.name)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }
}
