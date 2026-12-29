package dev.app.circlesearch

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.view.*
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import java.io.File
import kotlin.math.abs

class CaptureService : AccessibilityService() {
    companion object {
        var instance: CaptureService? = null
    }

    private val overlays = mutableListOf<View>()
    private var busy = false
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> rebuild() }

    override fun onServiceConnected() {
        instance = this
        prefs.registerOnSharedPreferenceChangeListener(listener)
        rebuild()
    }

    private fun rebuild() {
        overlays.forEach { wm.removeView(it) }
        overlays.clear()
        if (prefs.getBoolean("button", true)) addButton()
        if (prefs.getBoolean("edge", false)) addEdge()
    }

    private fun params(w: Int, h: Int, g: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
    ).apply { gravity = g }

    private fun add(view: View, params: WindowManager.LayoutParams) {
        wm.addView(view, params)
        overlays.add(view)
    }

    private fun addEdge() {
        val metrics = resources.displayMetrics
        val view = View(this).apply {
            contentDescription = "Hold to search screen"
            setOnLongClickListener { capture(); true }
        }
        add(view, params(metrics.widthPixels / 2, (20 * metrics.density).toInt(), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    private fun addButton() {
        val size = (prefs.getInt("size", 56) * resources.displayMetrics.density).toInt()
        val params = params(size, size, Gravity.TOP or Gravity.START).apply {
            x = prefs.getInt("x", 0)
            y = prefs.getInt("y", size * 6)
        }
        val alphaValue = prefs.getInt("opacity", 90) / 100f
        val view = object : FrameLayout(this) {
            // The wrapper owns every touch so it can drag the button
            override fun onInterceptTouchEvent(ev: MotionEvent) = true
        }.apply {
            alpha = alphaValue
            contentDescription = "Search screen"
            setOnClickListener { capture() }
            val owner = OverlayOwner()
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            addView(ComposeView(context).apply { setContent { AppTheme { SearchButton() } } })
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        view.setOnTouchListener { v, e ->
            val dx = e.rawX - downX
            val dy = e.rawY - downY
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> if (moved || abs(dx) > slop || abs(dy) > slop) {
                    moved = true
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    wm.updateViewLayout(v, params)
                }
                // Position is not observed by rebuild to avoid re-adding mid-gesture
                MotionEvent.ACTION_UP -> if (!moved) v.performClick() else {
                    prefs.unregisterOnSharedPreferenceChangeListener(listener)
                    prefs.edit().putInt("x", params.x).putInt("y", params.y).commit()
                    prefs.registerOnSharedPreferenceChangeListener(listener)
                }
            }
            true
        }
        add(view, params)
    }

    fun capture(delay: Long = 150) {
        debugLog("Capture requested, busy=$busy")
        if (busy) return
        busy = true
        overlays.forEach { it.visibility = View.INVISIBLE }
        shoot(delay)
    }

    private fun shoot(delay: Long) {
        android.os.Handler(mainLooper).postDelayed({
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    debugLog("Screenshot taken")
                    result.hardwareBuffer.use { buffer ->
                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            ?.copy(Bitmap.Config.ARGB_8888, false)?.let { open(it) }
                    }
                    done()
                }

                override fun onFailure(errorCode: Int) {
                    debugLog("Screenshot failed: $errorCode")
                    done()
                }
            })
        }, delay)
    }

    private fun done() {
        busy = false
        overlays.forEach { it.visibility = View.VISIBLE }
    }

    private fun open(bitmap: Bitmap) {
        File(cacheDir, "screen.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        startActivity(Intent(this, SearchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        instance = null
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        overlays.forEach { wm.removeView(it) }
        overlays.clear()
        super.onDestroy()
    }
}
