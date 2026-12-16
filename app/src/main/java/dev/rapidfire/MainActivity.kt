package dev.rapidfire

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import dev.rapidfire.settings.FireMode
import dev.rapidfire.settings.TriggerSettings
import dev.rapidfire.ui.ActionButton
import dev.rapidfire.ui.Fonts
import dev.rapidfire.ui.LabeledSlider
import dev.rapidfire.ui.Palette
import dev.rapidfire.ui.SegmentedControl
import dev.rapidfire.ui.StateToggle
import dev.rapidfire.ui.StatusIndicator
import dev.rapidfire.ui.Symbol
import dev.rapidfire.ui.Tab
import dev.rapidfire.ui.TabActivity
import dev.rapidfire.ui.dp
import dev.rapidfire.ui.fieldLabel
import dev.rapidfire.ui.hint
import dev.rapidfire.ui.linearParams
import dev.rapidfire.ui.sectionHeader
import dev.rapidfire.ui.styledText
import kotlin.reflect.KMutableProperty0

class MainActivity : TabActivity(Tab.CONTROL) {

    private lateinit var statusIndicator: StatusIndicator
    private lateinit var enableButton: ActionButton
    private lateinit var editButton: ActionButton
    private lateinit var triggerToggle: StateToggle
    private lateinit var activationControl: SegmentedControl
    private lateinit var targetControl: SegmentedControl
    private lateinit var profileControl: SegmentedControl
    private val sliders = mutableListOf<LabeledSlider>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addServiceBlock()
        addControlSection()
        addTimingSection()
        addAppearanceSection()
        addPositionSection()
    }

    override fun onResume() {
        super.onResume()
        FireService.onStateChanged = ::refresh
        refresh()
    }

    override fun onPause() {
        super.onPause()
        FireService.onStateChanged = null
    }

    private fun addServiceBlock() {
        statusIndicator = StatusIndicator(this, offlineColor = Palette.muted)
        val statusRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(
                styledText(getString(R.string.system_status), size = 11f, typeface = Fonts.sansBold, spacing = 0.04f, caps = true),
                linearParams(width = 0, weight = 1f),
            )
            addView(statusIndicator)
        }
        enableButton = ActionButton(this, filled = true, symbol = Symbol.ARROW).apply {
            setOnClickListener { showAccessibilityDisclosure() }
        }
        val appInfoButton = ActionButton(this, filled = false, symbol = Symbol.ARROW).apply {
            label = getString(R.string.open_app_info)
            setOnClickListener { openAppInfo() }
        }
        body.addView(statusRow, linearParams().apply { topMargin = dp(14) })
        body.addView(enableButton, linearParams().apply { topMargin = dp(10) })
        body.addView(appInfoButton, linearParams().apply { topMargin = dp(8) })
        body.addView(hint(getString(R.string.app_info_hint)))
    }

    private fun addControlSection() {
        body.addView(sectionHeader(getString(R.string.section_control), "01"))

        triggerToggle = StateToggle(this, getString(R.string.trigger_enabled), ::setTriggerEnabled)
        val toggleRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(
                styledText(getString(R.string.trigger_enabled), size = 13f, typeface = Fonts.sansBold),
                linearParams(width = 0, weight = 1f),
            )
            addView(triggerToggle)
        }
        body.addView(toggleRow, linearParams().apply { topMargin = dp(12) })

        activationControl = SegmentedControl(
            this,
            listOf(getString(R.string.mode_hold), getString(R.string.mode_toggle)),
            accent = false,
        ) { index ->
            if (index != TriggerSettings.fireMode.ordinal) {
                TriggerSettings.fireMode = FireMode.entries[index]
                applySettings()
            }
        }
        targetControl = SegmentedControl(
            this,
            listOf(getString(R.string.target_direct), getString(R.string.target_separate)),
            accent = false,
        ) { index ->
            val separate = index == 1
            if (separate != TriggerSettings.useSeparateTarget) {
                TriggerSettings.useSeparateTarget = separate
                applySettings()
            }
        }
        body.addView(fieldLabel(getString(R.string.label_activation)))
        body.addView(activationControl)
        body.addView(fieldLabel(getString(R.string.label_target)))
        body.addView(targetControl)
        body.addView(hint(getString(R.string.target_note)))
    }

    private fun addTimingSection() {
        body.addView(sectionHeader(getString(R.string.section_timing), "02"))
        profileControl = SegmentedControl(this, PRESETS.map { getString(it.label) }, accent = true) { index ->
            val preset = PRESETS[index]
            TriggerSettings.pressMs = preset.pressMs
            TriggerSettings.intervalMs = preset.intervalMs
            applySettings()
            refreshControls()
        }
        body.addView(fieldLabel(getString(R.string.label_profile)))
        body.addView(profileControl)

        addSlider(R.string.press_duration, 1..100, TriggerSettings::pressMs) { getString(R.string.value_ms, it) }
        addSlider(R.string.interval, 0..500, TriggerSettings::intervalMs) {
            if (it <= TriggerSettings.pressMs) {
                getString(R.string.value_minimum_ms, TriggerSettings.pressMs + 1)
            } else {
                getString(R.string.value_ms, it)
            }
        }
        addSlider(R.string.taps_per_gesture, 0..20, TriggerSettings::tapsPerGesture) {
            if (it == TriggerSettings.AUTO_BATCH) getString(R.string.value_auto) else it.toString()
        }
        body.addView(hint(getString(R.string.speed_note)))
    }

    private fun addAppearanceSection() {
        body.addView(sectionHeader(getString(R.string.section_appearance), "03"))
        addSlider(R.string.trigger_radius, 16..120, TriggerSettings::radiusDp) { getString(R.string.value_dp, it) }
        addSlider(R.string.opacity, 5..100, TriggerSettings::opacityPercent) { getString(R.string.value_percent, it) }
    }

    private fun addPositionSection() {
        body.addView(sectionHeader(getString(R.string.section_position), "04"))
        editButton = ActionButton(this, filled = false, symbol = Symbol.MOVE).apply {
            setOnClickListener { FireService.instance?.let { it.setEditing(!it.isEditing) } }
        }
        body.addView(editButton, linearParams().apply { topMargin = dp(12) })
        body.addView(hint(getString(R.string.position_note)))
    }

    private fun refresh() {
        val service = FireService.instance
        statusIndicator.update(service != null)
        enableButton.filled = service == null
        enableButton.label = getString(if (service != null) R.string.service_on_settings else R.string.enable_service)
        editButton.isEnabled = service != null
        editButton.label = getString(if (service?.isEditing == true) R.string.finish_editing else R.string.edit_positions)
        refreshControls()
    }

    private fun refreshControls() {
        triggerToggle.checked = TriggerSettings.enabled
        activationControl.selectedIndex = TriggerSettings.fireMode.ordinal
        targetControl.selectedIndex = if (TriggerSettings.useSeparateTarget) 1 else 0
        profileControl.selectedIndex = PRESETS.indexOfFirst {
            it.pressMs == TriggerSettings.pressMs && it.intervalMs == TriggerSettings.intervalMs
        }
        sliders.forEach { it.update() }
    }

    private fun setTriggerEnabled(enabled: Boolean) {
        if (enabled == TriggerSettings.enabled) return
        val service = FireService.instance
        if (service != null) {
            service.setEnabled(enabled)
        } else {
            TriggerSettings.enabled = enabled
            TriggerSettings.save()
        }
    }

    private fun applySettings() {
        TriggerSettings.save()
        FireService.instance?.applySettings()
    }

    private fun addSlider(label: Int, range: IntRange, setting: KMutableProperty0<Int>, format: (Int) -> String) {
        val slider = LabeledSlider(
            this,
            getString(label),
            range,
            setting,
            format,
            onChanged = ::refreshControls,
            onFinished = {
                applySettings()
                refreshControls()
            },
        )
        sliders += slider
        body.addView(slider)
    }

    private fun openAppInfo() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }

    private fun showAccessibilityDisclosure() {
        AlertDialog.Builder(this)
            .setTitle(R.string.disclosure_title)
            .setMessage(R.string.disclosure_message)
            .setPositiveButton(R.string.disclosure_accept) { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNegativeButton(R.string.disclosure_decline, null)
            .show()
    }

    private class Preset(val label: Int, val pressMs: Int, val intervalMs: Int)

    private companion object {
        val PRESETS = listOf(
            Preset(R.string.preset_max, pressMs = 1, intervalMs = 0),
            Preset(R.string.preset_120_hz, pressMs = 8, intervalMs = 17),
            Preset(R.string.preset_60_hz, pressMs = 17, intervalMs = 34),
        )
    }
}
