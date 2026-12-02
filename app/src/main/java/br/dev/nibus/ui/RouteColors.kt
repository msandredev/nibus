package br.dev.nibus.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

fun parseHexColor(value: String?): Color? {
    if (value.isNullOrBlank()) return null
    val clean = value.removePrefix("#").trim()
    val argb = when (clean.length) {
        6 -> "FF$clean"
        8 -> clean
        else -> return null
    }
    return try {
        Color(argb.toLong(16))
    } catch (_: Exception) {
        null
    }
}

fun routeBadgeBackground(color: String?): Color =
    parseHexColor(color) ?: Lime

fun routeBadgeContent(background: Color, textColor: String?): Color =
    parseHexColor(textColor)
        ?: if (background.luminance() > 0.45f) Ink else Color.White
