package dev.app.circlesearch

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import java.net.HttpURLConnection
import java.net.URL

private val encoded = Regex("[A-Za-z0-9+/_-]{200,}={0,2}")

// Experimental: translated screenshot rendered by Lens, from an upload result URL
fun lensTranslate(resultUrl: String, target: String, userAgent: String): Bitmap {
    val result = Uri.parse(resultUrl)
    val id = result.getQueryParameter("vsrid") ?: error("No Lens id")
    val session = result.getQueryParameter("lsessionid")
        ?: result.getQueryParameter("gsessionid") ?: error("No Lens session")
    val url = Uri.parse("https://lens.google.com/translatedimage").buildUpon()
        .appendQueryParameter("vsrid", id).appendQueryParameter("gsessionid", session)
        .appendQueryParameter("sl", "auto").appendQueryParameter("tl", target)
        .appendQueryParameter("se", "1").appendQueryParameter("ib", "1").toString()
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("User-Agent", userAgent)
        CookieManager.getInstance().getCookie(url)?.let { connection.setRequestProperty("Cookie", it) }
        if (connection.responseCode != 200) throw LensException(connection.responseCode)
        val body = connection.inputStream.use { it.readBytes() }
        return image(body, 0) ?: error("No translated image")
    } finally {
        connection.disconnect()
    }
}

// The image may be raw, or base64 nested inside JSON
private fun image(data: ByteArray, depth: Int): Bitmap? {
    BitmapFactory.decodeByteArray(data, 0, data.size)?.let { return it }
    if (depth == 2) return null
    val text = String(data).replace("\\u003d", "=").replace("\\/", "/")
    return encoded.findAll(text).sortedByDescending { it.value.length }.firstNotNullOfOrNull { match ->
        val flags = if (match.value.any { it == '-' || it == '_' }) Base64.URL_SAFE else Base64.DEFAULT
        runCatching { Base64.decode(match.value, flags) }.getOrNull()?.let { image(it, depth + 1) }
    }
}
