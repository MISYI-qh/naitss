package com.misyi.naitss

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Mata dan tangan Naitss: membaca layar dan menjalankan gestur seperti pengguna. */
class NaitssAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: NaitssAccessibilityService? = null
    }

    @Volatile
    private var last: ScreenSnapshot? = null
    lateinit var overlay: OverlayController
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        overlay = OverlayController(this)
        overlay.showBubble()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        AgentRunner.stop()
        if (::overlay.isInitialized) overlay.destroy()
        instance = null
        return super.onUnbind(intent)
    }

    /** JSON layar saat ini, atau null jika belum terbaca. */
    fun snapshot(): String? {
        val root = rootInActiveWindow ?: return null
        val s = ScreenReader.read(root)
        last = s
        return s.json
    }

    fun tap(x: Int, y: Int): Boolean {
        val p = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        return gesture(p, 60)
    }

    fun tapNode(id: Int): Boolean {
        val snap = last ?: return false
        val r = snap.bounds[id] ?: return false
        if (gesture(Path().apply { moveTo(r.exactCenterX(), r.exactCenterY()) }, 60)) return true
        return snap.nodes[id]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Long): Boolean {
        val p = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
        }
        return gesture(p, ms)
    }

    /** Ganti isi kolom teks. Tanpa id, memakai kolom yang sedang fokus. */
    fun typeText(id: Int?, text: String): Boolean {
        val target = (if (id != null) last?.nodes?.get(id) else null)
            ?: findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: return false
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun global(action: Int): Boolean = performGlobalAction(action)

    fun openApp(pkg: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }

    private fun gesture(path: Path, durationMs: Long): Boolean {
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs.coerceAtLeast(1)))
            .build()
        val latch = CountDownLatch(1)
        var ok = false
        val cb = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                ok = true
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                latch.countDown()
            }
        }
        if (!dispatchGesture(g, cb, Handler(Looper.getMainLooper()))) return false
        latch.await(durationMs + 2000, TimeUnit.MILLISECONDS)
        return ok
    }
}
