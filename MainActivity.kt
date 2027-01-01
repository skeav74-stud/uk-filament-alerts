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
        fun field(label: String, value: String, type: Int): EditText {
            val box = EditText(this).apply {
                hint = label
                inputType = type
                setSingleLine()
                setText(value)
            }
            layout.addView(TextView(this).apply { text = label })
            layout.addView(box)
            return box
        }
        val target = field("Alert me below £ per kg", prefs.getFloat("target", 7.5f).toString(),
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val rolls = field("Most rolls I will buy at once", prefs.getInt("rolls", 10).toString(),
            InputType.TYPE_CLASS_NUMBER)
        val search = field("Search (colour, type or shop)", "", InputType.TYPE_CLASS_TEXT)
        val feed = field("Private Keepa RSS address (optional)", prefs.getString("feed", "")!!,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val save = Button(this).apply { text = "Save and refresh" }
        val status = TextView(this)
        val list = ListView(this)
        listOf(save, status, list).forEach { layout.addView(it) }
        setContentView(layout)

        fun refresh() {
            status.text = "Loading..."
            val maxRolls = prefs.getInt("rolls", 10)
            val words = search.text.toString().lowercase().split(" ").filter { it.isNotEmpty() }
            Thread {
                val result = runCatching { loadDeals() }
                runOnUiThread {
                    result.onSuccess { deals ->
                        shown = deals.filter { d ->
                            d.inStock && d.minOrder <= maxRolls &&
                                words.all { "${d.shop} ${d.name}".lowercase().contains(it) }
                        }
                        status.text = "${shown.size} listings in stock, cheapest first"
                        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, shown.map {
                            val notes = listOfNotNull(
                                if (it.possibleError) "POSSIBLE ERROR" else null,
                                if (it.dropFrom > 0) "was £%.2f/kg".format(it.dropFrom) else null,
                                it.offer.ifEmpty { null },
                                if (it.onSale) "sale" else null,
                                if (it.minOrder == 0) "check minimum order" else null,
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
            val edit = prefs.edit()
            target.text.toString().toFloatOrNull()?.let { edit.putFloat("target", it) }
            rolls.text.toString().toIntOrNull()?.let { edit.putInt("rolls", it) }
            edit.putString("feed", feed.text.toString().trim()).apply()
            // Record the Keepa feed straight away so later entries count as new.
            WorkManager.getInstance(this).enqueue(OneTimeWorkRequestBuilder<CheckWorker>().build())
            refresh()
        }
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork("check", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<CheckWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build())
        refresh()
    }
}
