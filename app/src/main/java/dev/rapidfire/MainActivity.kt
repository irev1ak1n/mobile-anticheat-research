package dev.rapidfire

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import dev.rapidfire.diagnostics.DiagnosticsActivity
import dev.rapidfire.settings.FireMode
import dev.rapidfire.settings.TriggerSettings
import dev.rapidfire.ui.applySystemBarPadding
import kotlin.reflect.KMutableProperty0

class MainActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var enabledSwitch: Switch
    private lateinit var editButton: Button
    private val controlUpdaters = mutableListOf<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TriggerSettings.load(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = dp(16)
            setPadding(padding, padding, padding, padding)
        }
        val scrollView = ScrollView(this).apply {
            clipToPadding = false
            applySystemBarPadding()
            addView(content)
        }
        setContentView(scrollView)

        addServiceSection()
        addBehaviourSection()
        addAppearanceSection()
        addSpeedSection()
        addPositionSection()
        addDiagnosticsSection()
        addLimitsSection()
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

    private fun addServiceSection() {
        statusText = createText(textSize = 15f)
        enabledSwitch = Switch(this).apply {
            setText(R.string.trigger_enabled)
            textSize = 17f
            setOnCheckedChangeListener { _, isChecked -> setTriggerEnabled(isChecked) }
        }
        val spacer = View(this).apply { layoutParams = ViewGroup.LayoutParams(1, dp(8)) }

        content.addView(createText(R.string.app_name, textSize = 26f))
        content.addView(statusText)
        content.addView(createButton(R.string.turn_on_service, ::showAccessibilityDisclosure))
        content.addView(createButton(R.string.open_app_info, ::openAppInfo))
        content.addView(spacer)
        content.addView(enabledSwitch)
    }

    private fun addBehaviourSection() {
        addHeader(R.string.section_behaviour)
        addRadioGroup(
            listOf(R.string.mode_hold, R.string.mode_toggle),
            selectedIndex = { TriggerSettings.fireMode.ordinal },
            onSelected = { TriggerSettings.fireMode = FireMode.entries[it] },
        )
        addHeader(R.string.section_tap_point)
        addRadioGroup(
            listOf(R.string.tap_point_under_trigger, R.string.tap_point_separate),
            selectedIndex = { if (TriggerSettings.useSeparateTarget) 1 else 0 },
            onSelected = { TriggerSettings.useSeparateTarget = it == 1 },
        )
    }

    private fun addAppearanceSection() {
        addHeader(R.string.section_appearance)
        addSlider(R.string.trigger_radius, 16..120, TriggerSettings::radiusDp) { getString(R.string.value_dp, it) }
        addSlider(R.string.opacity, 5..100, TriggerSettings::opacityPercent) { getString(R.string.value_percent, it) }
    }

    private fun addSpeedSection() {
        val presets = LinearLayout(this).apply {
            addView(createButton(R.string.preset_max) { applyPreset(pressMs = 1, intervalMs = 0) })
            addView(createButton(R.string.preset_120_hz) { applyPreset(pressMs = 8, intervalMs = 17) })
            addView(createButton(R.string.preset_60_hz) { applyPreset(pressMs = 17, intervalMs = 34) })
        }
        addHeader(R.string.section_speed)
        content.addView(presets)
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
        addNote(R.string.speed_note)
    }

    private fun addPositionSection() {
        editButton = createButton(R.string.edit_positions) {
            FireService.instance?.let { it.setEditing(!it.isEditing) }
        }
        addHeader(R.string.section_position)
        content.addView(editButton)
        addNote(R.string.position_note)
    }

    private fun addDiagnosticsSection() {
        addHeader(R.string.section_diagnostics)
        content.addView(
            createButton(R.string.open_diagnostics) { startActivity(Intent(this, DiagnosticsActivity::class.java)) },
        )
    }

    private fun addLimitsSection() {
        addHeader(R.string.section_limits)
        addNote(R.string.limits_note)
    }

    private fun refresh() {
        val service = FireService.instance
        statusText.setText(if (service != null) R.string.service_running else R.string.service_off)
        enabledSwitch.isChecked = TriggerSettings.enabled
        editButton.isEnabled = service != null
        editButton.setText(if (service?.isEditing == true) R.string.finish_editing else R.string.edit_positions)
        controlUpdaters.forEach { it() }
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

    private fun applyPreset(pressMs: Int, intervalMs: Int) {
        TriggerSettings.pressMs = pressMs
        TriggerSettings.intervalMs = intervalMs
        applySettings()
        refresh()
    }

    private fun applySettings() {
        TriggerSettings.save()
        FireService.instance?.applySettings()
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

    private fun addHeader(text: Int) {
        content.addView(createText(text, textSize = 18f).apply { setPadding(0, dp(20), 0, dp(4)) })
    }

    private fun addNote(text: Int) {
        content.addView(createText(text, textSize = 13f).apply { alpha = 0.75f })
    }

    private fun addRadioGroup(options: List<Int>, selectedIndex: () -> Int, onSelected: (Int) -> Unit) {
        val group = RadioGroup(this)
        val buttonIds = options.map { option ->
            val button = RadioButton(this).apply {
                id = View.generateViewId()
                setText(option)
            }
            group.addView(button)
            button.id
        }
        group.setOnCheckedChangeListener { _, checkedId ->
            val index = buttonIds.indexOf(checkedId)
            if (index >= 0 && index != selectedIndex()) {
                onSelected(index)
                applySettings()
            }
        }
        controlUpdaters += { group.check(buttonIds[selectedIndex()]) }
        content.addView(group)
    }

    private fun addSlider(label: Int, range: IntRange, setting: KMutableProperty0<Int>, format: (Int) -> String) {
        val labelView = createText(textSize = 15f)
        val seekBar = SeekBar(this).apply { max = range.last - range.first }
        fun updateLabel() {
            labelView.text = getString(R.string.slider_label, getString(label), format(setting.get()))
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                setting.set(progress + range.first)
                updateLabel()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                applySettings()
                refresh()
            }
        })
        controlUpdaters += {
            seekBar.progress = setting.get() - range.first
            updateLabel()
        }
        content.addView(labelView)
        content.addView(seekBar)
    }

    private fun createText(text: Int? = null, textSize: Float) = TextView(this).apply {
        text?.let { setText(it) }
        this.textSize = textSize
    }

    private fun createButton(label: Int, onClick: () -> Unit) = Button(this).apply {
        setText(label)
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}
