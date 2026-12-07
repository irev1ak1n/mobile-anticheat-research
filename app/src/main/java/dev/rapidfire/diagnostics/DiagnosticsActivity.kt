package dev.rapidfire.diagnostics

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import dev.rapidfire.FireService
import dev.rapidfire.R
import dev.rapidfire.ui.applySystemBarPadding

class DiagnosticsActivity : Activity() {

    private lateinit var reportView: TextView
    private lateinit var touchPad: TouchPadView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        reportView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 11.5f
            val padding = (8 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        touchPad = TouchPadView(this)

        val scrollView = ScrollView(this).apply { addView(reportView) }
        val buttons = LinearLayout(this).apply {
            addView(createButton(R.string.reset, ::resetSession))
            addView(createButton(R.string.copy_report, ::copyReport))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            applySystemBarPadding()
            addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.45f))
            addView(buttons)
            addView(touchPad, LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.55f))
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        FireService.onSessionEnded = {
            refresh()
            touchPad.postDelayed(::refresh, LATE_TAPS_DELAY_MS)
        }
        refresh()
    }

    override fun onPause() {
        super.onPause()
        FireService.onSessionEnded = null
    }

    private fun createButton(label: Int, onClick: () -> Unit) = Button(this).apply {
        setText(label)
        setOnClickListener { onClick() }
    }

    private fun resetSession() {
        SessionRecorder.reset()
        refresh()
    }

    private fun copyReport() {
        val clip = ClipData.newPlainText(getString(R.string.diagnostics_label), DiagnosticsReport.create())
        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    private fun refresh() {
        val report = DiagnosticsReport.create()
        reportView.text =
            if (FireService.instance == null) getString(R.string.diagnostics_service_off, report) else report
        touchPad.invalidate()
    }

    private companion object {
        /** Taps already scheduled at release can still arrive shortly afterwards. */
        const val LATE_TAPS_DELAY_MS = 300L
    }
}
