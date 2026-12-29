package dev.app.circlesearch

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import java.io.File

class AssistService : VoiceInteractionService()

class AssistSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = AssistSession(this)
}

class AssistSession(context: Context) : VoiceInteractionSession(context) {
    override fun onCreate() {
        super.onCreate()
        setUiEnabled(false)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        debugLog("Assist shown, flags=$showFlags")
        // Screenshot access is off in system settings
        if (showFlags and SHOW_WITH_SCREENSHOT == 0) fallback()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        debugLog("Assist screenshot: ${screenshot?.width}x${screenshot?.height}")
        val bitmap = screenshot?.copy(Bitmap.Config.ARGB_8888, false) ?: return fallback()
        File(context.cacheDir, "screen.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        startAssistantActivity(
            Intent(context, SearchActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        )
        hide()
    }

    private fun fallback() {
        CaptureService.instance?.capture(400) ?: startAssistantActivity(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        hide()
    }
}

// Required for the app to qualify as an assistant; speech input is not supported
class AssistRecognizer : RecognitionService() {
    override fun onStartListening(intent: Intent?, listener: Callback) {
        runCatching { listener.error(SpeechRecognizer.ERROR_CLIENT) }
    }

    override fun onCancel(listener: Callback) = Unit
    override fun onStopListening(listener: Callback) = Unit
}
