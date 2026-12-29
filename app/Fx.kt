package com.ellery.finder

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.TextView

private fun View.d(v: Float) = v * resources.displayMetrics.density
private fun anim(from: Float, to: Float, ms: Long, f: (Float) -> Unit) = ValueAnimator.ofFloat(from, to).apply { duration = ms; addUpdateListener { f(it.animatedValue as Float) }; start() }

/** Switch whose knob stretches while it slides, then lands round. */
class StretchSwitch(c: Context, private var on: Boolean, private val accent: Int, private val changed: (Boolean) -> Unit) : View(c) {
    private var lead = if (on) 1f else 0f
    private var tail = lead
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        setOnClickListener {
            on = !on; val to = if (on) 1f else 0f
            anim(lead, to, 180) { lead = it; invalidate() }
            anim(tail, to, 340) { tail = it; invalidate() }
            changed(on)
        }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(d(52f).toInt(), d(30f).toInt())
    override fun onDraw(cv: Canvas) {
        p.color = if (on) accent else 0xFF6B6B70.toInt()
        cv.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), height / 2f, height / 2f, p)
        val s = height - d(6f); val run = width - d(6f) - s
        p.color = Color.WHITE
        cv.drawRoundRect(d(3f) + run * minOf(lead, tail), d(3f), d(3f) + run * maxOf(lead, tail) + s, d(3f) + s, s / 2, s / 2, p)
    }
}

/** Hold to confirm: fills while held, drains back if you let go early. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class HoldButton(c: Context, private val label: String, textColor: Int, base: Int, private val done: () -> Unit) : View(c) {
    private var level = 0f
    private var run: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg = base
    private val fg = textColor
    init {
        contentDescription = "$label, hold to confirm"
        setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); run?.cancel()
                    run = anim(level, 1f, (900 * (1 - level)).toLong()) { level = it; invalidate(); if (it >= 1f) { level = 0f; run?.cancel(); invalidate(); done() } } }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { run?.cancel(); run = anim(level, 0f, 300) { level = it; invalidate() } }
            }
            true
        }
    }
    override fun onMeasure(w: Int, h: Int) {
        p.textSize = d(13f)
        val want = (p.measureText(label) + d(28f)).toInt()
        setMeasuredDimension(if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) MeasureSpec.getSize(w) else want, if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else d(40f).toInt())
    }
    override fun onDraw(cv: Canvas) {
        val r = height / 2f
        p.color = bg; cv.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        cv.save(); cv.clipRect(0f, 0f, width * level, height.toFloat())
        p.color = 0xFFD93A3A.toInt(); cv.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p); cv.restore()
        p.color = if (level > 0.5f) Color.WHITE else fg; p.textSize = d(13f); p.textAlign = Paint.Align.CENTER
        cv.drawText(label, width / 2f, r - (p.ascent() + p.descent()) / 2, p)
    }
}

/** Button that becomes a progress bar, then turns back. */
@SuppressLint("ViewConstructor")
class ProgressButton(c: Context, private val label: String, private val accent: Int, private val track: Int) : View(c) {
    private var shown = label
    private var level = -1f                 // below 0 = a normal button
    private var run: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun start() { isEnabled = false; run = anim(0f, 0.9f, 2500) { level = it; invalidate() } }
    fun finish(result: String) {
        run?.cancel()
        anim(maxOf(level, 0f), 1f, 250) { level = it; invalidate() }
        postDelayed({ level = -1f; shown = result; invalidate() }, 450)
        postDelayed({ shown = label; isEnabled = true; invalidate() }, 2400)
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), d(52f).toInt())
    override fun onDraw(cv: Canvas) {
        val busy = level >= 0f
        val top = if (busy) height / 2f - d(5f) else 0f; val bottom = if (busy) height / 2f + d(5f) else height.toFloat()
        val r = (bottom - top) / 2
        p.color = if (busy) track else accent; cv.drawRoundRect(0f, top, width.toFloat(), bottom, r, r, p)
        if (busy) { p.color = accent; cv.drawRoundRect(0f, top, maxOf(width * level, r * 2), bottom, r, r, p) }
        else { p.color = Color.WHITE; p.textSize = d(15f); p.textAlign = Paint.Align.CENTER; cv.drawText(shown, width / 2f, height / 2f - (p.ascent() + p.descent()) / 2, p) }
    }
}

/** Tabs with a pill that glides: the front edge moves first, the back catches up. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class GlideTabs(c: Context, private val names: List<String>, private var sel: Int, private val accent: Int, private val track: Int, private val ink: Int, private val pick: (Int) -> Unit) : View(c) {
    private var left = sel.toFloat()
    private var right = sel + 1f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                val i = (e.x / (width / names.size.toFloat())).toInt().coerceIn(0, names.size - 1)
                if (i != sel) {
                    val forward = i > sel; sel = i
                    anim(left, i.toFloat(), if (forward) 380 else 200) { left = it; invalidate() }
                    anim(right, i + 1f, if (forward) 200 else 380) { right = it; invalidate() }
                    pick(i)
                }
            }
            true
        }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), d(44f).toInt())
    override fun onDraw(cv: Canvas) {
        val r = height / 2f; val seg = width / names.size.toFloat()
        p.color = track; cv.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        p.color = accent; cv.drawRoundRect(left * seg + d(3f), d(3f), right * seg - d(3f), height - d(3f), r, r, p)
        p.textSize = d(13f); p.textAlign = Paint.Align.CENTER
        names.forEachIndexed { i, n -> p.color = if (i == sel) Color.WHITE else ink; cv.drawText(n, seg * i + seg / 2, r - (p.ascent() + p.descent()) / 2, p) }
    }
}

/** A drinking glass: the liquid rises to the share of customers who paid, sloshes, and settles. */
class LiquidGlass(c: Context, private val color: Int) : View(c) {
    private var level = 0f
    private var slosh = 0f
    private var phase = 0f
    private var run: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun set(v: Float) {
        if (v == level) return
        val from = level
        run?.cancel()
        run = anim(0f, 1f, 1600) { t -> level = from + (v - from) * minOf(1f, t * 2); slosh = (1 - t) * (1 - t); phase = t * 18f; invalidate() }.apply { interpolator = LinearInterpolator() }
        contentDescription = "${(v * 100).toInt()} percent paid"
    }
    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val glass = Path().apply { moveTo(w * 0.08f, h * 0.06f); lineTo(w * 0.92f, h * 0.06f); lineTo(w * 0.80f, h * 0.84f); quadTo(w * 0.78f, h * 0.94f, w * 0.68f, h * 0.94f)
            lineTo(w * 0.32f, h * 0.94f); quadTo(w * 0.22f, h * 0.94f, w * 0.20f, h * 0.84f); close() }
        cv.save(); cv.clipPath(glass)
        val y = h * (0.94f - 0.80f * level)
        val wave = Path().apply { moveTo(0f, y); var x = 0f; while (x <= w) { lineTo(x, y + kotlin.math.sin(x / w * 6.3f + phase) * h * 0.12f * slosh); x += 2f }; lineTo(w, h); lineTo(0f, h); close() }
        p.style = Paint.Style.FILL; p.color = color; if (level > 0f) cv.drawPath(wave, p)
        cv.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = d(1.8f); p.color = color; cv.drawPath(glass, p)
    }
}

/** Shimmering placeholder rows shown while a list loads. */
class Skeleton(c: Context, private val base: Int) : View(c) {
    private var x = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val run = ValueAnimator.ofFloat(-1f, 2f).apply { duration = 1100; repeatCount = ValueAnimator.INFINITE; addUpdateListener { x = it.animatedValue as Float; invalidate() } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); run.start() }
    override fun onDetachedFromWindow() { run.cancel(); super.onDetachedFromWindow() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), d(260f).toInt())
    override fun onDraw(cv: Canvas) {
        p.shader = LinearGradient(width * x, 0f, width * (x + 0.6f), 0f, intArrayOf(base, 0x55FFFFFF, base), null, Shader.TileMode.CLAMP)
        for (i in 0..4) cv.drawRoundRect(0f, i * d(52f), width.toFloat(), i * d(52f) + d(46f), d(16f), d(16f), p)
    }
}

/** Leans towards the finger; the label leans further than the button. */
@SuppressLint("ClickableViewAccessibility")
fun magnet(v: TextView) = v.setOnTouchListener { x, e ->
    when (e.action) {
        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
            val at = IntArray(2); x.getLocationOnScreen(at)
            val dx = (e.rawX - (at[0] - x.translationX) - x.width / 2f).coerceIn(-x.width / 2f, x.width / 2f)
            val dy = (e.rawY - (at[1] - x.translationY) - x.height / 2f).coerceIn(-x.height / 2f, x.height / 2f)
            x.animate().translationX(dx * 0.08f).translationY(dy * 0.15f).setInterpolator(LinearInterpolator()).setDuration(60).start()
            x.scrollTo((-dx * 0.08f).toInt(), (-dy * 0.12f).toInt())
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { x.animate().translationX(0f).translationY(0f).setInterpolator(OvershootInterpolator(2f)).setDuration(200).start(); x.scrollTo(0, 0) }
    }
    false
}

/** Grows a menu out of the button that opened it. */
fun growFrom(menu: View, button: View) {
    menu.visibility = View.VISIBLE; menu.alpha = 0f
    menu.post {
        menu.pivotX = button.left + button.width / 2f - menu.left; menu.pivotY = 0f
        menu.scaleX = 0.2f; menu.scaleY = 0.2f
        menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(OvershootInterpolator(1.4f)).start()
    }
}

/** Color wheel: the angle picks the color, the distance from the middle picks how strong it is. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class ColorWheel(c: Context, start: Int, private val picked: (Int) -> Unit) : View(c) {
    private val hsv = FloatArray(3).also { Color.colorToHSV(start, it) }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val radius get() = minOf(width, height) / 2f - d(14f)
    init {
        contentDescription = "Color wheel"
        setOnTouchListener { _, e ->
            parent.requestDisallowInterceptTouchEvent(true)      // dragging here must not scroll the page
            val dx = e.x - width / 2f; val dy = e.y - height / 2f
            hsv[0] = (Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat() + 360f) % 360f
            hsv[1] = (kotlin.math.hypot(dx, dy) / radius).coerceIn(0f, 1f)
            hsv[2] = 0.92f
            invalidate()
            if (e.action == MotionEvent.ACTION_UP) picked(Color.HSVToColor(hsv))
            true
        }
    }
    override fun onDraw(cv: Canvas) {
        val x = width / 2f; val y = height / 2f
        p.style = Paint.Style.FILL; p.color = Color.BLACK
        p.shader = SweepGradient(x, y, intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED), null)
        cv.drawCircle(x, y, radius, p)
        p.shader = RadialGradient(x, y, maxOf(1f, radius), Color.WHITE, 0x00FFFFFF, Shader.TileMode.CLAMP)
        cv.drawCircle(x, y, radius, p)
        p.shader = null
        val a = Math.toRadians(hsv[0].toDouble())
        val kx = x + (kotlin.math.cos(a) * hsv[1] * radius).toFloat(); val ky = y + (kotlin.math.sin(a) * hsv[1] * radius).toFloat()
        p.color = Color.HSVToColor(hsv); cv.drawCircle(kx, ky, d(12f), p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d(3f); p.color = Color.WHITE; cv.drawCircle(kx, ky, d(12f), p)
    }
}
