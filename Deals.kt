package uk.filament.alerts

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Deal(
    val id: String, val shop: String, val name: String, val url: String,
    val perKg: Double, val minOrder: Int, val inStock: Boolean,
    val onSale: Boolean, val possibleError: Boolean, val stale: Boolean,
)

fun loadDeals(): List<Deal> {
    val c = URL(BuildConfig.DATA_URL).openConnection() as HttpURLConnection
    c.connectTimeout = 20000
    c.readTimeout = 20000
    val items = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getJSONArray("items")
    return (0 until items.length()).map { n ->
        val o = items.getJSONObject(n)
        Deal(o.getString("id"), o.getString("shop"), o.getString("name"), o.getString("url"),
            o.getDouble("per_kg"), o.getInt("min_order"), o.getBoolean("in_stock"),
            o.getBoolean("on_sale"), o.getBoolean("possible_error"), o.optBoolean("stale"))
    }
}
