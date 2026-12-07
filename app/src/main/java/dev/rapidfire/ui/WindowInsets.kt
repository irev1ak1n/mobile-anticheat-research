package dev.rapidfire.ui

import android.view.View
import android.view.WindowInsets

fun View.applySystemBarPadding() {
    setOnApplyWindowInsetsListener { view, windowInsets ->
        val insets = windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
        windowInsets
    }
}
