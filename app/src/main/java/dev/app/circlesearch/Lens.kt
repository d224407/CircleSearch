package dev.app.circlesearch

import android.graphics.Bitmap
import android.webkit.CookieManager
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private const val MAX_SIDE = 1300

// Uploads to the Lens web endpoint and returns the result page URL
fun lensUpload(image: Bitmap, userAgent: String, width: Int, height: Int): String {
    val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(image.width, image.height))
    val sized = Bitmap.createScaledBitmap(
        image, maxOf(1, (image.width * scale).toInt()), maxOf(1, (image.height * scale).toInt()), true
    )
    val boundary = "----lens${System.nanoTime()}"
    val body = ByteArrayOutputStream()
    body.write(
        ("--$boundary\r\nContent-Disposition: form-data; name=\"encoded_image\"; " +
            "filename=\"resized-screenshot.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n").toByteArray()
    )
    sized.compress(Bitmap.CompressFormat.JPEG, 88, body)
    body.write("\r\n--$boundary--\r\n".toByteArray())

    val url = URL(
        "https://lens.google.com/v3/upload?ep=gsbubb&hl=${Locale.getDefault().language}" +
            "&st=${System.currentTimeMillis()}&vpw=$width&vph=$height"
    )
    val cookies = CookieManager.getInstance()
    val connection = url.openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        connection.setRequestProperty("User-Agent", userAgent)
        cookies.getCookie(url.toString())?.let { connection.setRequestProperty("Cookie", it) }
        connection.outputStream.use { body.writeTo(it) }
        connection.headerFields.filterKeys { it.equals("Set-Cookie", true) }.values.flatten()
            .forEach { cookies.setCookie(url.toString(), it) }
        val location = connection.getHeaderField("Location") ?: throw LensException(connection.responseCode)
        return URL(url, location).toString()
    } finally {
        connection.disconnect()
    }
}
