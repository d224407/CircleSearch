package dev.app.circlesearch

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class AssistActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        debugLog("Assist intent, service=${CaptureService.instance != null}")
        CaptureService.instance?.capture(400) ?: startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
