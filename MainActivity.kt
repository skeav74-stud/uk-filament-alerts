package uk.filament.alerts

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.widget.*
import androidx.work.*
import java.util.concurrent.TimeUnit

class MainActivity : Activity() {
    private var shown = listOf<Deal>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("alerts", Context.MODE_PRIVATE)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(32, 32, 32, 0)
        }
        val target = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(prefs.getFloat("target", 7.5f).toString())
        }
        val save = Button(this).apply { text = "Save alert price (£ per kg) and refresh" }
        val status = TextView(this)
        val list = ListView(this)
        listOf(target, save, status, list).forEach { layout.addView(it) }
        setContentView(layout)

        fun refresh() {
            status.text = "Loading..."
            Thread {
                val result = runCatching { loadDeals() }
                runOnUiThread {
                    result.onSuccess { deals ->
                        shown = deals.filter { it.inStock }
                        status.text = "${shown.size} listings in stock, cheapest first"
                        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, shown.map {
                            val notes = listOfNotNull(
                                if (it.possibleError) "POSSIBLE ERROR" else null,
                                if (it.onSale) "sale" else null,
                                if (it.minOrder > 1) "min ${it.minOrder} rolls" else null,
                                if (it.stale) "old price" else null)
                            "£%.2f/kg  %s\n%s\n%s".format(it.perKg, it.shop, it.name, notes.joinToString(", "))
                        })
                    }.onFailure { status.text = "Could not load prices: ${it.message}" }
                }
            }.start()
        }

        list.setOnItemClickListener { _, _, position, _ ->
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(shown[position].url)))
        }
        save.setOnClickListener {
            target.text.toString().toFloatOrNull()?.let { prefs.edit().putFloat("target", it).apply() }
            refresh()
        }
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CheckWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build())
        refresh()
    }
}
