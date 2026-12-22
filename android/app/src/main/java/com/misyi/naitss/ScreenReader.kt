package com.misyi.naitss

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject

/** Hasil baca layar: JSON untuk model, plus peta id -> elemen asli agar aksi bisa dijalankan. */
class ScreenSnapshot(
    val json: String,
    val nodes: Map<Int, AccessibilityNodeInfo>,
    val bounds: Map<Int, Rect>,
)

object ScreenReader {
    private const val MAX_NODES = 500
    private const val MAX_DEPTH = 40

    fun read(root: AccessibilityNodeInfo): ScreenSnapshot {
        val nodes = HashMap<Int, AccessibilityNodeInfo>()
        val bounds = HashMap<Int, Rect>()
        var next = 0

        fun walk(n: AccessibilityNodeInfo, depth: Int): JSONObject? {
            if (next >= MAX_NODES || depth > MAX_DEPTH) return null
            if (!n.isVisibleToUser) return null
            val id = next++
            val r = Rect()
            n.getBoundsInScreen(r)
            nodes[id] = n
            bounds[id] = r
            val kids = JSONArray()
            for (i in 0 until n.childCount) {
                val c = n.getChild(i) ?: continue
                walk(c, depth + 1)?.let { kids.put(it) }
            }
            return JSONObject()
                .put("id", id)
                .put("class", n.className?.toString() ?: "")
                .put("text", n.text?.toString() ?: "")
                .put("desc", n.contentDescription?.toString() ?: "")
                .put("bounds", JSONArray(listOf(r.left, r.top, r.right, r.bottom)))
                .put("clickable", n.isClickable || n.isLongClickable)
                .put("editable", n.isEditable)
                .put("scrollable", n.isScrollable)
                .put("password", n.isPassword)
                .put("children", kids)
        }

        val tree = walk(root, 0) ?: JSONObject().put("id", 0).put("children", JSONArray())
        val json = JSONObject()
            .put("package", root.packageName?.toString() ?: "")
            .put("root", tree)
            .toString()
        return ScreenSnapshot(json, nodes, bounds)
    }
}
