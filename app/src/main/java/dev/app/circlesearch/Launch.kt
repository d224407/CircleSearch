package dev.app.circlesearch

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.runtime.*

// Launch timeline in seconds with keys in a 216x480 design space
object Launch {
    const val START = 0.58f
    const val END = 1.72f
    const val SCRIM = 0.33f

    private val left = floatArrayOf(
        0.95f, 89f, 0.984f, 75f, 1.04f, 57f, 1.07f, 48.6f, 1.12f, 40f, 1.17f, 33.7f,
        1.27f, 22.5f, 1.37f, 17.5f, 1.47f, 14.9f, 1.56f, 14.05f, 1.72f, 14.2f
    )
    private val top = floatArrayOf(
        0.95f, 455f, 0.984f, 448f, 1.04f, 437f, 1.07f, 431.5f, 1.12f, 425f, 1.17f, 422f,
        1.27f, 415.1f, 1.37f, 412.4f, 1.47f, 411.4f, 1.65f, 411.42f
    )
    private val alpha = floatArrayOf(
        0.809f, 0f, 0.87f, 0.61f, 0.95f, 0.82f, 1.045f, 0.73f, 1.17f, 0.55f, 1.28f, 0.34f,
        1.43f, 0.12f, 1.61f, 0f
    )
    private val wave = floatArrayOf(
        0.81f, 510f, 0.87f, 449f, 0.9f, 417f, 0.97f, 294f, 1.07f, 151f, 1.17f, 50f,
        1.27f, 4f, 1.61f, -115f
    )
    private val radius = floatArrayOf(
        0.81f, 55f, 0.87f, 119f, 0.95f, 192f, 1.08f, 228f, 1.21f, 246f, 1.61f, 258f
    )
    private val gradient = RadialGradient(
        0f, 0f, 1f,
        intArrayOf(0xff0080ff.toInt(), 0xb5007eff.toInt(), 0x42007cff, 0x00007aff),
        floatArrayOf(0f, .38f, .75f, 1f), Shader.TileMode.CLAMP
    )
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gradient }

    private fun ratio(x: Float, a: Float, b: Float) = ((x - a) / (b - a)).coerceIn(0f, 1f)

    private fun key(t: Float, keys: FloatArray): Float {
        if (t <= keys[0]) return keys[1]
        for (i in 2 until keys.size step 2) {
            if (t <= keys[i]) return keys[i - 1] + (keys[i + 1] - keys[i - 1]) * ratio(t, keys[i - 2], keys[i])
        }
        return keys.last()
    }

    fun dim(t: Float) = SCRIM * ratio(t, .59f, .84f)

    // Search bar geometry
    fun barInset(t: Float) = key(t, left)
    fun barDrop(t: Float) = key(t, top) - 411.42f
    fun barVisible(t: Float) = t >= .95f

    fun drawWave(canvas: Canvas, t: Float, width: Int, height: Int) {
        if (t < .81f || t > 1.61f) return
        val unit = width / 216f
        val r = key(t, radius) * unit
        canvas.save()
        canvas.translate(width / 2f, height - (480f - key(t, wave)) * unit)
        canvas.scale(r * 1.17f, r)
        paint.color = Color.WHITE
        paint.alpha = (255 * key(t, alpha)).toInt()
        canvas.drawCircle(0f, 0f, 1f, paint)
        canvas.restore()
    }

    @Composable
    fun time(): State<Float> = produceState(START) {
        val origin = withFrameNanos { it }
        while (value < END) withFrameNanos { value = minOf(END, START + (it - origin) / 1e9f) }
    }
}
