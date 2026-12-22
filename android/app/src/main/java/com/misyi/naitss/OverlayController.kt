package com.misyi.naitss

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.min

/**
 * Semua yang terlihat di atas aplikasi lain: tombol muka, kursor, kartu konfirmasi/pertanyaan,
 * dan kartu perintah. Dibuat dengan jendela overlay aksesibilitas (tanpa izin tambahan).
 */
class OverlayController(private val svc: AccessibilityService) {

    private val wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val ui = Handler(Looper.getMainLooper())
    private val d = svc.resources.displayMetrics.density
    private val voice = VoiceInput(svc)
    private val latches = CopyOnWriteArrayList<CountDownLatch>()
    private val slop = ViewConfiguration.get(svc).scaledTouchSlop

    private var face: FaceView? = null
    private var cursor: CursorLayer? = null
    private var pill: TextView? = null
    private var pillToken = 0
    private var card: View? = null

    private fun dp(v: Int) = (v * d).toInt()
    private fun screenW() = svc.resources.displayMetrics.widthPixels

    private fun overlayParams(w: Int, h: Int, flags: Int) =
        WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, flags, PixelFormat.TRANSLUCENT,
        )

    // ---------------------------------------------------------------- tombol muka

    fun showBubble() {
        ui.post { addBubble() }
    }

    private fun addBubble() {
        if (face != null) return
        val v = FaceView(svc)
        val size = dp(52)
        val lp = overlayParams(
            size, size,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = screenW() - size - dp(8)
        lp.y = dp(180)

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        var downTime = 0L
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    downTime = e.eventTime
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        lp.x = (startX + dx).toInt()
                        lp.y = (startY + dy).toInt()
                        wm.updateViewLayout(view, lp)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (e.eventTime - downTime > 600) onBubbleLongPress() else onBubbleTap()
                    } else {
                        lp.x = if (lp.x + size / 2 < screenW() / 2) dp(8) else screenW() - size - dp(8)
                        wm.updateViewLayout(view, lp)
                    }
                    true
                }
                else -> false
            }
        }
        v.contentDescription = "Naitss"
        wm.addView(v, lp)
        face = v
    }

    private fun onBubbleTap() {
        when {
            AgentRunner.running -> {
                AgentRunner.stop()
                showPill("Dihentikan.", 2000)
            }
            card != null -> dismissCard()
            else -> showTaskCard()
        }
    }

    private fun onBubbleLongPress() {
        AgentRunner.stop()
        dismissCard()
    }

    // ---------------------------------------------------------------- peristiwa dari inti

    /** Dipanggil dari thread agen. Peristiwa kursor memblokir sampai kursor tiba, agar aksi terlihat berurutan. */
    fun onEvent(json: String) {
        val o = try {
            JSONObject(json)
        } catch (e: Exception) {
            return
        }
        when (o.optString("type")) {
            "status" -> {
                val st = when (o.optString("value")) {
                    "thinking", "observing" -> FaceView.State.THINKING
                    "acting" -> FaceView.State.ACTING
                    "blocked" -> FaceView.State.BLOCKED
                    "finished" -> FaceView.State.DONE
                    else -> FaceView.State.IDLE
                }
                ui.post { face?.state = st }
            }
            "thought" -> showPill(o.optString("text"), 2500)
            "typing" -> showPill("Mengetik: " + o.optString("text"), 2000)
            "message" -> showPill(o.optString("text"), 6000)
            "cursor" -> moveCursor(o)
        }
    }

    private fun moveCursor(o: JSONObject) {
        val x = o.optDouble("x").toFloat()
        val y = o.optDouble("y").toFloat()
        val kind = o.optString("kind")
        val latch = CountDownLatch(1)
        ui.post {
            val c = ensureCursor()
            c.moveTo(x, y, 380) {
                if (kind == "swipe") {
                    c.trail(o.optDouble("to_x").toFloat(), o.optDouble("to_y").toFloat(), 350)
                } else {
                    c.pulse()
                }
                latch.countDown()
            }
        }
        latch.await(1500, TimeUnit.MILLISECONDS)
    }

    private fun ensureCursor(): CursorLayer {
        cursor?.let { return it }
        val v = CursorLayer(svc)
        val lp = overlayParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        )
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(v, lp)
        cursor = v
        return v
    }

    fun onFinished(result: String) {
        val o = try {
            JSONObject(result)
        } catch (e: Exception) {
            JSONObject()
        }
        val msg = when (o.optString("outcome")) {
            "done" -> null
            "step_limit" -> "Naitss berhenti: batas langkah tercapai."
            "cancelled" -> "Dihentikan."
            "stuck" -> "Naitss berhenti: langkah berulang tanpa hasil."
            "error" -> "Galat: " + o.optString("message")
            else -> "Selesai."
        }
        ui.post { cursor?.hideCursor() }
        msg?.let { showPill(it, 6000) }
        ui.postDelayed({ if (!AgentRunner.running) face?.state = FaceView.State.IDLE }, 2500)
    }

    // ---------------------------------------------------------------- kartu

    private fun label(text: String) = TextView(svc).apply {
        this.text = text
        setTextColor(Palette.text(svc))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    }

    private fun editText(hint: String) = EditText(svc).apply {
        this.hint = hint
        setHintTextColor(Palette.muted(svc))
        setTextColor(Palette.text(svc))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        maxLines = 4
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Palette.field(svc))
        }
    }

    private fun iconButton(res: Int, tint: Int, desc: String) = ImageButton(svc).apply {
        setImageResource(res)
        setColorFilter(tint)
        setBackgroundColor(Color.TRANSPARENT)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setPadding(dp(10), dp(10), dp(10), dp(10))
        contentDescription = desc
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
    }

    private fun textButton(label: String, fg: Int, bg: Int) = TextView(svc).apply {
        text = label
        setTextColor(fg)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.CENTER
        minHeight = dp(44)
        minWidth = dp(96)
        setPadding(dp(18), 0, dp(18), 0)
        isClickable = true
        background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(bg)
        }
    }

    private fun buildCard() = LinearLayout(svc).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(16), dp(16), dp(12))
        elevation = dp(8).toFloat()
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(Palette.surface(svc))
            setStroke(dp(1), Palette.outline(svc))
        }
    }

    private fun row() = LinearLayout(svc).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun spacer() = View(svc).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) }

    private fun below(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(top) }

    private fun addCard(v: View, focusable: Boolean) {
        var flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        if (!focusable) flags = flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val lp = overlayParams(
            min(screenW() - dp(24), dp(440)), WindowManager.LayoutParams.WRAP_CONTENT, flags,
        )
        lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        lp.y = dp(32)
        if (focusable) {
            lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        }
        wm.addView(v, lp)
        card = v
    }

    private fun dismissCard() {
        voice.stop()
        card?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
            }
        }
        card = null
    }

    private fun showTaskCard() {
        dismissCard()
        val c = buildCard()
        c.addView(label("Apa yang harus Naitss lakukan?"))
        val input = editText("Tulis atau ucapkan perintah")
        c.addView(input, below(10))
        val r = row()
        val mic = iconButton(R.drawable.ic_mic, Palette.muted(svc), "Suara")
        val send = iconButton(R.drawable.ic_send, Palette.accent(svc), "Jalankan")
        r.addView(mic)
        r.addView(spacer())
        r.addView(send)
        c.addView(r, below(6))

        var listening = false
        fun micOff() {
            listening = false
            mic.setColorFilter(Palette.muted(svc))
        }
        mic.setOnClickListener {
            if (listening) {
                voice.stop()
                micOff()
            } else {
                listening = true
                mic.setColorFilter(Palette.accent(svc))
                voice.start(
                    onPartial = { t ->
                        input.setText(t)
                        input.setSelection(t.length)
                    },
                    onResult = { t ->
                        input.setText(t)
                        input.setSelection(t.length)
                        micOff()
                    },
                    onError = { m ->
                        micOff()
                        showPill(m, 3500)
                    },
                )
            }
        }
        send.setOnClickListener {
            val t = input.text.toString().trim()
            dismissCard()
            if (t.isNotEmpty()) {
                val err = AgentRunner.start(svc, t)
                if (err != null) showPill(err, 4000)
            }
        }
        addCard(c, focusable = true)
        input.requestFocus()
    }

    /** Minta persetujuan pengguna; memblokir thread agen. Waktu habis atau dihentikan = ditolak. */
    fun confirm(reason: String): Boolean {
        val latch = CountDownLatch(1)
        val allowed = AtomicBoolean(false)
        latches.add(latch)
        ui.post {
            dismissCard()
            face?.state = FaceView.State.BLOCKED
            val c = buildCard()
            c.addView(label("Naitss ingin $reason. Izinkan?"))
            val r = row()
            val no = textButton("Tolak", Palette.text(svc), Palette.field(svc))
            val yes = textButton("Izinkan", Palette.INK, Palette.accent(svc))
            r.addView(no)
            r.addView(spacer())
            r.addView(yes)
            c.addView(r, below(14))
            no.setOnClickListener {
                dismissCard()
                latch.countDown()
            }
            yes.setOnClickListener {
                allowed.set(true)
                dismissCard()
                latch.countDown()
            }
            addCard(c, focusable = false)
        }
        latch.await(90, TimeUnit.SECONDS)
        latches.remove(latch)
        ui.post {
            dismissCard()
            face?.state = FaceView.State.THINKING
        }
        return allowed.get()
    }

    /** Tanya pengguna; null jika dibatalkan atau dihentikan. */
    fun ask(question: String): String? {
        val latch = CountDownLatch(1)
        val answer = AtomicReference<String?>(null)
        latches.add(latch)
        ui.post {
            dismissCard()
            face?.state = FaceView.State.BLOCKED
            val c = buildCard()
            c.addView(label(question))
            val input = editText("Jawaban")
            c.addView(input, below(10))
            val r = row()
            val cancel = textButton("Batal", Palette.text(svc), Palette.field(svc))
            val send = iconButton(R.drawable.ic_send, Palette.accent(svc), "Kirim")
            r.addView(cancel)
            r.addView(spacer())
            r.addView(send)
            c.addView(r, below(8))
            cancel.setOnClickListener {
                dismissCard()
                latch.countDown()
            }
            send.setOnClickListener {
                val t = input.text.toString().trim()
                if (t.isNotEmpty()) answer.set(t)
                dismissCard()
                latch.countDown()
            }
            addCard(c, focusable = true)
            input.requestFocus()
        }
        latch.await(5, TimeUnit.MINUTES)
        latches.remove(latch)
        ui.post { face?.state = FaceView.State.THINKING }
        return answer.get()
    }

    /** Dipanggil saat tugas dihentikan: bebaskan semua yang sedang menunggu pengguna. */
    fun cancelPending() {
        latches.forEach { it.countDown() }
        ui.post { dismissCard() }
    }

    // ---------------------------------------------------------------- label status

    private fun showPill(text: String, ms: Long) {
        if (text.isBlank()) return
        ui.post {
            val tv = pill ?: TextView(svc).apply {
                setTextColor(0xFFE8EAF0.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                maxWidth = (screenW() * 0.88f).toInt()
                setPadding(dp(16), dp(10), dp(16), dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(Palette.INK)
                    setStroke(dp(1), 0xFF2A2F3A.toInt())
                }
                val lp = overlayParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                )
                lp.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                lp.y = dp(16)
                wm.addView(this, lp)
                pill = this
            }
            tv.text = text.take(160)
            val token = ++pillToken
            ui.postDelayed({ if (token == pillToken) hidePill() }, ms)
        }
    }

    private fun hidePill() {
        pill?.let {
            try {
                wm.removeView(it)
            } catch (e: Exception) {
            }
        }
        pill = null
    }

    fun destroy() {
        ui.post {
            dismissCard()
            hidePill()
            for (v in listOf<View?>(face, cursor)) {
                if (v != null) {
                    try {
                        wm.removeView(v)
                    } catch (e: Exception) {
                    }
                }
            }
            face = null
            cursor = null
        }
    }
}
