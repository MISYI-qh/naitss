package id.misyi.naitss.agent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class NaitssAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile var instance: NaitssAccessibilityService? = null
    }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun currentPackage(): String? = rootInActiveWindow?.packageName?.toString()

    fun dumpScreen(): String {
        val root = rootInActiveWindow ?: return "Layar tidak terbaca"
        val sb = StringBuilder("app=${root.packageName}\n")
        var n = 0
        fun walk(nd: AccessibilityNodeInfo?) {
            if (nd == null || n > 150) return
            val t = nd.text?.toString() ?: nd.contentDescription?.toString()
            if (!t.isNullOrBlank() || nd.isClickable || nd.isEditable) {
                val r = Rect()
                nd.getBoundsInScreen(r)
                sb.append("- ").append(t?.take(80) ?: "(tanpa teks)")
                if (nd.isClickable) sb.append(" [klik]")
                if (nd.isEditable) sb.append(" [input]")
                sb.append(" @").append(r.centerX()).append(",").append(r.centerY()).append("\n")
                n++
            }
            for (i in 0 until nd.childCount) walk(nd.getChild(i))
        }
        walk(root)
        return sb.toString()
    }

    fun tapText(t: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = root.findAccessibilityNodeInfosByText(t)
        for (n in nodes) {
            var c: AccessibilityNodeInfo? = n
            while (c != null && !c.isClickable) c = c.parent
            if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        }
        val first = nodes.firstOrNull() ?: return false
        val r = Rect()
        first.getBoundsInScreen(r)
        return tapXY(r.centerX().toFloat(), r.centerY().toFloat())
    }

    fun tapXY(x: Float, y: Float): Boolean {
        val p = Path().apply { moveTo(x, y) }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build(),
            null, null,
        )
    }

    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        var node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (node == null) {
            fun find(nd: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
                if (nd == null) return null
                if (nd.isEditable) return nd
                for (i in 0 until nd.childCount) find(nd.getChild(i))?.let { return it }
                return null
            }
            node = find(root)
        }
        if (node == null) return false
        val b = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)
    }

    fun scroll(down: Boolean): Boolean {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val a = m.heightPixels * 0.7f
        val b = m.heightPixels * 0.3f
        val p = Path().apply { if (down) { moveTo(x, a); lineTo(x, b) } else { moveTo(x, b); lineTo(x, a) } }
        return dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(p, 0, 350)).build(),
            null, null,
        )
    }

    fun global(action: Int): Boolean = performGlobalAction(action)
}
