package dev.touchorigin.coverage

import android.app.NativeActivity
import android.os.Bundle
import android.view.View
import java.io.File

/**
 * Receiver P8: a NativeActivity, which hands the window's input queue to native code
 * (`src/main/cpp/probe.c`), with the whole window marked accessibility data sensitive.
 */
class NativeProbeActivity : NativeActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        val decor = window.decorView
        if (hasFocus) decor.post {
            // Whether the protection was really in force is part of the result.
            File(filesDir, "protected.txt").writeText("${decor.isAccessibilityDataSensitive}\n")
            File(filesDir, "target.txt").writeText("100 ${decor.height / 3} ${decor.width - 100} ${decor.height - 300}\n")
        }
    }
}
