package dev.app.circlesearch

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView

// Everything here is inert in release builds
private const val TAG = "CircleSearch"

fun debugLog(message: String, error: Throwable? = null) {
    if (BuildConfig.DEBUG) Log.d(TAG, message, error)
}

// chrome://inspect access and page script errors in logcat
fun WebView.enableDebugging() {
    if (!BuildConfig.DEBUG) return
    WebView.setWebContentsDebuggingEnabled(true)
    webChromeClient = object : WebChromeClient() {
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            debugLog("JS ${message.lineNumber()}: ${message.message()}")
            return true
        }
    }
}

fun saveDownload(context: Context, name: String, mime: String, text: String) = runCatching {
    val entry = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mime)
    }
    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, entry)!!
    context.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) }
}.onFailure { debugLog("Save failed: $name", it) }.isSuccess

// The app's own entries, including an earlier crash
fun readLog(): String =
    ProcessBuilder("logcat", "-d", "-t", "4000").start().inputStream.bufferedReader().use { it.readText() }

// Samples a grid of pixels to spot blank images
fun describe(bitmap: Bitmap): String {
    if (!BuildConfig.DEBUG) return ""
    val colors = HashSet<Int>()
    for (x in 1..15) for (y in 1..15) colors.add(bitmap.getPixel(bitmap.width * x / 16, bitmap.height * y / 16))
    val content = if (colors.size == 1) "uniform #%08X".format(colors.first()) else "${colors.size} colors"
    return "${bitmap.width}x${bitmap.height}, $content"
}
