package dev.app.circlesearch

import android.graphics.RectF
import android.net.Uri
import android.webkit.CookieManager
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

// Boxes are normalized to 0..1
class LensMetadata(val objects: List<RectF>, val words: List<Pair<String, RectF>>)

// Objects and words of an uploaded image, from its result page URL
fun lensMetadata(resultUrl: String, userAgent: String): LensMetadata {
    val result = Uri.parse(resultUrl)
    val id = result.getQueryParameter("vsrid") ?: error("No Lens id")
    val session = result.getQueryParameter("lsessionid")
        ?: result.getQueryParameter("gsessionid") ?: error("No Lens session")
    val url = Uri.parse("https://lens.google.com/qfmetadata").buildUpon()
        .appendQueryParameter("vsrid", id).appendQueryParameter("gsessionid", session).toString()
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("User-Agent", userAgent)
        CookieManager.getInstance().getCookie(url)?.let { connection.setRequestProperty("Cookie", it) }
        return parse(connection.inputStream.bufferedReader().use { it.readText() })
    } finally {
        connection.disconnect()
    }
}

private fun box(value: Any?): RectF? {
    val a = (value as? JSONArray)?.optJSONArray(0) ?: return null
    if (a.length() < 4 || (0..3).any { a.opt(it) !is Number }) return null
    val (x, y, w, h) = (0..3).map { a.getDouble(it).toFloat() }
    return RectF(x - w / 2, y - h / 2, x + w / 2, y + h / 2)
}

private fun parse(body: String): LensMetadata {
    val objects = mutableListOf<RectF>()
    val words = mutableListOf<Pair<String, RectF>>()
    fun walk(node: JSONArray) {
        val first = node.opt(0)
        val second = node.opt(1)
        if (first is String && (first.startsWith("DetectedObject-") || first.startsWith("SalientRegion"))) {
            if (!first.endsWith("WholeImage")) box(second)?.let { objects.add(it) }
            return
        }
        val wordBox = box(node.opt(3))
        if (first is JSONArray && second is String && node.opt(2) is String && wordBox != null) {
            words.add(second to wordBox)
            return
        }
        for (i in 0 until node.length()) node.optJSONArray(i)?.let { walk(it) }
    }
    walk(JSONArray(body.substring(body.indexOf('['))))
    return LensMetadata(objects, words)
}
