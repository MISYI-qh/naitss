package com.misyi.naitss

import android.content.Context
import android.content.res.Configuration

/** Warna overlay (View biasa). Layar utama memakai tema Compose dengan palet yang sama. */
object Palette {
    fun dark(c: Context) =
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    const val INK = 0xFF0F1115.toInt()
    const val OK = 0xFF5FD39A.toInt()
    const val WARN = 0xFFFFB454.toInt()
    const val DANGER = 0xFFFF6B6B.toInt()

    fun surface(c: Context) = if (dark(c)) 0xFF171A21.toInt() else 0xFFFFFFFF.toInt()
    fun text(c: Context) = if (dark(c)) 0xFFE8EAF0.toInt() else 0xFF14161B.toInt()
    fun muted(c: Context) = if (dark(c)) 0xFF8A91A3.toInt() else 0xFF5B6270.toInt()
    fun accent(c: Context) = if (dark(c)) 0xFF7C9CFF.toInt() else 0xFF3F5EEB.toInt()
    fun outline(c: Context) = if (dark(c)) 0xFF2A2F3A.toInt() else 0xFFE1E4EA.toInt()
    fun field(c: Context) = if (dark(c)) 0xFF1E222B.toInt() else 0xFFF3F4F7.toInt()
}
