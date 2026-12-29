package dev.app.circlesearch

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy

class DebugApp : Application(), Application.ActivityLifecycleCallbacks {
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        debugLog("Start ${BuildConfig.VERSION_NAME}, SDK ${Build.VERSION.SDK_INT}, ${Build.MODEL}")
        // Keep the stack trace even if logcat rotates
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            debugLog("Crash on ${thread.name}", error)
            saveDownload(this, "cts-crash.txt", "text/plain", error.stackTraceToString())
            previous?.uncaughtException(thread, error)
        }
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityCreated(activity: Activity, state: Bundle?) = log(activity, "created, restored=${state != null}")
    override fun onActivityStarted(activity: Activity) = log(activity, "started")
    override fun onActivityPaused(activity: Activity) = log(activity, "paused")
    override fun onActivityStopped(activity: Activity) = log(activity, "stopped")
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = log(activity, "destroyed, finishing=${activity.isFinishing}")

    override fun onActivityResumed(activity: Activity) {
        log(activity, "resumed")
        handler.postDelayed({ inspect(activity) }, 2000)
    }

    private fun log(activity: Activity, message: String) = debugLog("${activity.javaClass.simpleName} $message")

    // Tells a blank window from one that draws content
    private fun inspect(activity: Activity) {
        if (activity.isDestroyed) return
        val view = activity.window.peekDecorView() ?: return log(activity, "has no view")
        log(activity, "view ${view.width}x${view.height}, attached=${view.isAttachedToWindow}, focus=${view.hasWindowFocus()}")
        if (view.width == 0 || view.height == 0) return
        val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        runCatching {
            PixelCopy.request(activity.window, shot, { result ->
                log(activity, if (result == PixelCopy.SUCCESS) "window ${describe(shot)}" else "PixelCopy failed $result")
            }, handler)
        }.onFailure { debugLog("PixelCopy unavailable", it) }
    }
}
