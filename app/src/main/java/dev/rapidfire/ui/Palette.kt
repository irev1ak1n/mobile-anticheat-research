package dev.rapidfire.ui

import android.graphics.Typeface

object Palette {
    val background = 0xFF0B0B0C.toInt()
    val panel = 0xFF1A1A1C.toInt()
    val line = 0xFF2C2C2E.toInt()
    val lineStrong = 0xFF4A4A4D.toInt()
    val track = 0xFF2A2A2C.toInt()
    val tick = 0xFF555558.toInt()
    val text = 0xFFF2F2F2.toInt()
    val soft = 0xFFB4B4B8.toInt()
    val muted = 0xFF8D8D92.toInt()
    val light = 0xFFECECEC.toInt()
    val onLight = 0xFF111111.toInt()
    val red = 0xFFE2392C.toInt()
    val ok = 0xFF46C46A.toInt()
}

object Fonts {
    val display: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val sans: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val sansBold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    val mono: Typeface = Typeface.MONOSPACE
    val monoBold: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
}
