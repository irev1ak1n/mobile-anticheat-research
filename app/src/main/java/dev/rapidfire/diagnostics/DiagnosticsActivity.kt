package dev.rapidfire.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import dev.rapidfire.FireService
import dev.rapidfire.R
import dev.rapidfire.ui.ActionButton
import dev.rapidfire.ui.Fonts
import dev.rapidfire.ui.Palette
import dev.rapidfire.ui.Panel
import dev.rapidfire.ui.StatusIndicator
import dev.rapidfire.ui.Tab
import dev.rapidfire.ui.TabActivity
import dev.rapidfire.ui.dp
import dev.rapidfire.ui.linearParams
import dev.rapidfire.ui.styledText

class DiagnosticsActivity : TabActivity(Tab.DIAGNOSTICS) {

    private lateinit var statusIndicator: StatusIndicator
    private lateinit var monitorValue: TextView
    private lateinit var touchPad: TouchPadView
    private lateinit var pressEvents: TextView
    private lateinit var tapInterval: TextView
    private lateinit var eventCount: TextView
    private lateinit var duration: TextView
    private lateinit var reportView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addTitle()
        addStatusPanel()
        addTestPad()
        addMeasurements()
        addButtons()
        addReport()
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

    private fun addTitle() {
        val row = LinearLayout(this).apply {
            gravity = Gravity.BOTTOM
            addView(
                styledText(getString(R.string.tab_diagnostics), size = 30f, typeface = Fonts.display, caps = true),
                linearParams(width = 0, weight = 1f),
            )
            addView(styledText("02 / 03", size = 11f, color = Palette.muted, typeface = Fonts.mono))
        }
        body.addView(row, linearParams().apply { topMargin = dp(16) })
    }

    private fun addStatusPanel() {
        statusIndicator = StatusIndicator(this, offlineColor = Palette.red)
        monitorValue = valueText(size = 12f)
        val panel = Panel(this, getString(R.string.system_status), statusIndicator)
        panel.addRow(getString(R.string.input_monitor), monitorValue)
        body.addView(panel)
    }

    private fun addTestPad() {
        touchPad = TouchPadView(this)
        val panel = Panel(this, getString(R.string.test_pad))
        panel.addView(touchPad, linearParams(height = dp(150)).apply { setMargins(dp(14), dp(14), dp(14), dp(14)) })
        body.addView(panel)
    }

    private fun addMeasurements() {
        pressEvents = valueText(size = 16f)
        tapInterval = valueText(size = 16f)
        eventCount = valueText(size = 16f)
        duration = valueText(size = 16f)
        val panel = Panel(this, getString(R.string.session_measurements))
        panel.addRow(getString(R.string.press_events), pressEvents)
        panel.addRow(getString(R.string.interval), tapInterval)
        panel.addRow(getString(R.string.event_count), eventCount)
        panel.addRow(getString(R.string.duration), duration)
        body.addView(panel)
    }

    private fun addButtons() {
        val reset = ActionButton(this, filled = true).apply {
            label = getString(R.string.reset)
            centerLabel()
            setOnClickListener { resetSession() }
        }
        val export = ActionButton(this, filled = false).apply {
            label = getString(R.string.export_report)
            centerLabel()
            setOnClickListener { copyReport() }
        }
        val row = LinearLayout(this).apply {
            addView(reset, linearParams(width = 0, weight = 1f))
            addView(export, linearParams(width = 0, weight = 1f).apply { marginStart = dp(10) })
        }
        body.addView(row, linearParams().apply { topMargin = dp(12) })
    }

    private fun addReport() {
        reportView = styledText(size = 11f, color = Palette.soft, typeface = Fonts.mono).apply {
            setLineSpacing(0f, 1.2f)
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val panel = Panel(this, getString(R.string.session_report))
        panel.addView(reportView)
        body.addView(panel)
    }

    private fun valueText(size: Float) = styledText(size = size, typeface = Fonts.monoBold, spacing = 0.05f)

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
        val service = FireService.instance
        statusIndicator.update(service != null)
        monitorValue.text = getString(if (service != null) R.string.monitor_ready else R.string.monitor_service_off).uppercase()

        pressEvents.text = SessionRecorder.receivedTaps.toString()
        tapInterval.text = SessionSummary.meanIntervalMs()?.let { getString(R.string.value_interval_ms, it) }
            ?: getString(R.string.no_interval)
        eventCount.text = SessionSummary.eventCount().toString()
        duration.text = SessionSummary.formatDuration(SessionSummary.durationNs(System.nanoTime()))

        val report = DiagnosticsReport.create()
        reportView.text = if (service == null) getString(R.string.diagnostics_service_off, report) else report
        touchPad.invalidate()
    }

    private companion object {
        /** Taps already scheduled at release can still arrive shortly afterwards. */
        const val LATE_TAPS_DELAY_MS = 300L
    }
}
