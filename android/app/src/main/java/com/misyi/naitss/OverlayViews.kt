package com.misyi.naitss

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator
import kotlin.math.PI
import kotlin.math.sin

/** Tombol "muka" Naitss: dua mata yang berubah menurut status. Digambar sendiri, tanpa emoji. */
class FaceView(ctx: Context) : View(ctx) {
    enum class State { IDLE, THINKING, ACTING, BLOCKED, DONE }

    var state: State = State.IDLE
        set(v) {
            field = v
            invalidate()
        }

    private val d = resources.displayMetrics.density
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.INK }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var phase = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = minOf(w, h) / 2f
        val color = when (state) {
            State.BLOCKED -> Palette.WARN
            State.DONE -> Palette.OK
            else -> Palette.accent(context)
        }
        canvas.drawCircle(w / 2, h / 2, r - 2 * d, bg)

        val pulse = when (state) {
            State.THINKING, State.ACTING -> 0.5f + 0.5f * sin(phase * 2f * PI.toFloat())
            else -> 0f
        }
        ring.color = color
        ring.strokeWidth = 2f * d
        ring.alpha = (130 + 125 * pulse).toInt()
        canvas.drawCircle(w / 2, h / 2, r - 3 * d, ring)

        val blink = if (state == State.IDLE && phase > 0.93f) 0.15f else 1f
        val eyeW = r * 0.17f
        val eyeH = r * (if (state == State.THINKING) 0.28f else 0.42f) * blink
        val look = if (state == State.ACTING) sin(phase * 2f * PI.toFloat()) * r * 0.08f else 0f
        val dx = r * 0.30f
        eye.color = color
        for (side in intArrayOf(-1, 1)) {
            val cx = w / 2 + side * dx + look
            rect.set(cx - eyeW / 2, h / 2 - eyeH / 2, cx + eyeW / 2, h / 2 + eyeH / 2)
            canvas.drawRoundRect(rect, eyeW / 2, eyeW / 2, eye)
        }
    }
}

/** Lapisan layar penuh yang tidak menangkap sentuhan: menggambar kursor agen dan jejak gesernya. */
class CursorLayer(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * d
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * d
        strokeCap = Paint.Cap.ROUND
    }

    private var cx = 0f
    private var cy = 0f
    private var shown = false
    private var pulse = -1f
    private var trailX = Float.NaN
    private var trailY = Float.NaN
    private var moving: ValueAnimator? = null

    private fun color() = Palette.accent(context)

    /** Geser kursor ke (x, y); [done] dipanggil saat tiba. */
    fun moveTo(x: Float, y: Float, durationMs: Long, done: () -> Unit) {
        moving?.cancel()
        trailX = Float.NaN
        val sx: Float
        val sy: Float
        if (!shown) {
            shown = true
            sx = x - 90 * d
            sy = y + 120 * d
        } else {
            sx = cx
            sy = cy
        }
        moving = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                cx = sx + (x - sx) * t
                cy = sy + (y - sy) * t
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = done()
            })
            start()
        }
    }

    /** Efek ketukan. */
    fun pulse() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420
            addUpdateListener {
                pulse = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    pulse = -1f
                    invalidate()
                }
            })
            start()
        }
    }

    /** Jejak geser dari posisi sekarang ke (x, y). */
    fun trail(x: Float, y: Float, durationMs: Long) {
        val sx = cx
        val sy = cy
        trailX = sx
        trailY = sy
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            addUpdateListener {
                val t = it.animatedValue as Float
                cx = sx + (x - sx) * t
                cy = sy + (y - sy) * t
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    trailX = Float.NaN
                    invalidate()
                }
            })
            start()
        }
    }

    fun hideCursor() {
        moving?.cancel()
        shown = false
        trailX = Float.NaN
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!shown) return
        val c = color()
        if (!trailX.isNaN()) {
            trailPaint.color = c
            trailPaint.alpha = 120
            canvas.drawLine(trailX, trailY, cx, cy, trailPaint)
        }
        glow.color = c
        glow.alpha = 50
        canvas.drawCircle(cx, cy, 22 * d, glow)
        ring.color = c
        canvas.drawCircle(cx, cy, 13 * d, ring)
        dot.color = c
        canvas.drawCircle(cx, cy, 4.5f * d, dot)
        if (pulse >= 0f) {
            ring.alpha = (200 * (1f - pulse)).toInt()
            canvas.drawCircle(cx, cy, (13 + 26 * pulse) * d, ring)
            ring.alpha = 255
        }
    }
}
