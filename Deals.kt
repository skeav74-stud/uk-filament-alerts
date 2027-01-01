package uk.filament.alerts

import android.util.Xml
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.net.HttpURLConnection
import java.net.URL

data class Deal(
    val id: String, val shop: String, val name: String, val url: String,
    val perKg: Double, val minOrder: Int, val inStock: Boolean,
    val onSale: Boolean, val possibleError: Boolean, val stale: Boolean,
    val dropFrom: Double, val offer: String,
)

data class FeedItem(val title: String, val link: String)

private fun open(address: String): HttpURLConnection {
    val c = URL(address).openConnection() as HttpURLConnection
    c.connectTimeout = 20000
    c.readTimeout = 20000
    return c
}

fun loadDeals(): List<Deal> {
    val text = open(BuildConfig.DATA_URL).inputStream.bufferedReader().use { it.readText() }
    val items = JSONObject(text).getJSONArray("items")
    return (0 until items.length()).map { n ->
        val o = items.getJSONObject(n)
        Deal(o.getString("id"), o.getString("shop"), o.getString("name"), o.getString("url"),
            o.getDouble("per_kg"), o.getInt("min_order"), o.getBoolean("in_stock"),
            o.getBoolean("on_sale"), o.getBoolean("possible_error"), o.optBoolean("stale"),
            o.optDouble("drop_from", 0.0).let { if (it.isNaN()) 0.0 else it }, o.optString("offer"))
    }
}

/** Reads the title and link of each entry in your private Keepa RSS feed. */
fun loadFeed(address: String): List<FeedItem> {
    require(address.startsWith("https://")) { "The feed address must start with https://" }
    open(address).inputStream.use { stream ->
        val xml = Xml.newPullParser()
        xml.setInput(stream, null)
        val found = mutableListOf<FeedItem>()
        var inItem = false
        var title = ""
        var link = ""
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType == XmlPullParser.START_TAG) {
                when {
                    xml.name == "item" -> { inItem = true; title = ""; link = "" }
                    inItem && xml.name == "title" -> title = xml.nextText().trim()
                    inItem && xml.name == "link" -> link = xml.nextText().trim()
                }
            } else if (xml.eventType == XmlPullParser.END_TAG && xml.name == "item") {
                inItem = false
                if (link.startsWith("https://")) found += FeedItem(title, link)
            }
        }
        return found
    }
}
