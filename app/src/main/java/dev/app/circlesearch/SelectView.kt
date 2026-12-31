package dev.app.circlesearch

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

class Word(val text: String, val box: Rect, val line: Int)

class SelectView(
    context: Context,
    private val bitmap: Bitmap,
    private val primary: Int,
    private val tertiary: Int,
    labelColor: Int,
    onLabelColor: Int,
    private val onRegion: (Rect) -> Unit,
    private val onText: (String) -> Unit
) : View(context) {
    var words: List<Word> = emptyList()
        set(value) {
            field = value
            anchor = -1
            invalidate()
        }
    var objects: List<Rect> = emptyList()
        set(value) {
            field = value
            invalidate()
        }
    var labels: List<Label> = emptyList()
        set(value) {
            field = value
            invalidate()
        }
    var translated: Bitmap? = null
        set(value) {
            field = value
            invalidate()
        }
    var selection: Rect? = null
        set(value) {
            field = value
            invalidate()
        }
    var time = Launch.START
        set(value) {
            field = value
            invalidate()
        }
    private val labelBack = Paint().apply {
        color = labelColor
    }
    private val labelText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = onLabelColor
    }
    private val path = Path()
    private val corner = Path()
    private val toView = Matrix()
    private val toBitmap = Matrix()
    private var downX = 0f
    private var downY = 0f
    private var anchor = -1
    private var focus = -1
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4 * resources.displayMetrics.density
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
        pathEffect = CornerPathEffect(24f)
        setShadowLayer(18f, 0f, 0f, primary)
    }
    private val outline = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = Color.WHITE
    }
    private val mark = Paint().apply { color = primary and 0x00FFFFFF or 0x66000000 }
    private val hint = Paint().apply { color = 0x40FFFFFF }

    private val longPress = Runnable {
        anchor = wordAt(downX, downY)
        focus = anchor
        if (anchor >= 0) {
            path.reset()
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        toView.setRectToRect(
            RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()),
            RectF(0f, 0f, w.toFloat(), h.toFloat()), Matrix.ScaleToFit.CENTER
        )
        toView.invert(toBitmap)
    }

    override fun onDraw(canvas: Canvas) {
        val area = RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat()).apply { toView.mapRect(this) }
        canvas.drawBitmap(translated ?: bitmap, null, area, null)
        canvas.drawColor((255 * Launch.dim(time)).toInt() shl 24)
        Launch.drawWave(canvas, time, width, height)
        // Gradient follows the view width
        if (stroke.shader == null) stroke.shader = LinearGradient(
            0f, 0f, width.toFloat(), 0f,
            intArrayOf(primary, tertiary, primary), null, Shader.TileMode.CLAMP
        )
        objects.forEach { canvas.drawRoundRect(RectF(it).apply { toView.mapRect(this) }, 32f, 32f, outline) }
        labels.forEach {
            val box = RectF(it.box).apply { toView.mapRect(this) }
            labelText.textSize = box.height() * 0.8f
            // Shrink long translations to the original line width
            val width = labelText.measureText(it.text)
            if (width > box.width()) labelText.textSize *= box.width() / width
            canvas.drawRoundRect(box, box.height() / 4, box.height() / 4, labelBack)
            canvas.drawText(it.text, box.left, box.centerY() - (labelText.ascent() + labelText.descent()) / 2, labelText)
        }
        if (labels.isEmpty() && translated == null) words.forEach { canvas.drawRoundRect(RectF(it.box).apply { toView.mapRect(this) }, 8f, 8f, hint) }
        selected().forEach { canvas.drawRoundRect(RectF(it.box).apply { toView.mapRect(this) }, 8f, 8f, mark) }
        canvas.drawPath(path, stroke)
        selection?.let { drawCorners(canvas, RectF(it).apply { toView.mapRect(this) }) }
    }

    // Dims the outside of the selection and marks its four corners
    private fun drawCorners(canvas: Canvas, box: RectF) {
        canvas.save()
        canvas.clipOutRect(box)
        canvas.drawColor(0x33000000)
        canvas.restore()
        val density = resources.displayMetrics.density
        val length = minOf(28 * density, box.width() / 3, box.height() / 3)
        val radius = minOf(16 * density, length)
        for ((x, dx) in listOf(box.left to 1f, box.right to -1f)) {
            for ((y, dy) in listOf(box.top to 1f, box.bottom to -1f)) {
                corner.reset()
                corner.moveTo(x, y + dy * length)
                corner.lineTo(x, y + dy * radius)
                corner.quadTo(x, y, x + dx * radius, y)
                corner.lineTo(x + dx * length, y)
                canvas.drawPath(corner, stroke)
            }
        }
    }

    private fun selected() =
        if (anchor < 0) emptyList() else words.subList(minOf(anchor, focus), maxOf(anchor, focus) + 1)

    private fun wordAt(x: Float, y: Float): Int {
        val p = floatArrayOf(x, y).also { toBitmap.mapPoints(it) }
        return words.indexOfFirst { it.box.contains(p[0].toInt(), p[1].toInt()) }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y
                anchor = -1
                selection = null
                path.reset(); path.moveTo(e.x, e.y)
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (anchor >= 0) {
                wordAt(e.x, e.y).let { if (it >= 0) focus = it }
            } else {
                if (hypot(e.x - downX, e.y - downY) > slop) removeCallbacks(longPress)
                path.lineTo(e.x, e.y)
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                finishGesture(e)
            }
            MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        invalidate()
        return true
    }

    private fun finishGesture(e: MotionEvent) {
        val tap = hypot(e.x - downX, e.y - downY) <= slop
        if (anchor < 0 && tap) {
            anchor = wordAt(e.x, e.y)
            focus = anchor
        }
        if (anchor >= 0) {
            path.reset()
            // Words keep OCR order; a new line becomes a line break
            val text = StringBuilder()
            var line = -1
            selected().forEach {
                if (text.isNotEmpty()) text.append(if (it.line == line) " " else "\n")
                text.append(it.text)
                line = it.line
            }
            onText(text.toString())
            return
        }
        val bounds = RectF().also { path.computeBounds(it, true) }
        toBitmap.mapRect(bounds)
        val rect = Rect().also { bounds.roundOut(it) }
        if (tap) {
            // Prefer the smallest detected object under the finger
            val hit = objects.filter { it.contains(rect.left, rect.top) }.minByOrNull { it.width() * it.height() }
            if (hit != null) rect.set(hit) else rect.inset(-120, -120)
        }
        path.reset()
        // A straight stroke has no area and would crash the crop
        if (rect.intersect(0, 0, bitmap.width, bitmap.height) && rect.width() >= 8 && rect.height() >= 8) {
            selection = rect
            onRegion(rect)
        }
    }
}
