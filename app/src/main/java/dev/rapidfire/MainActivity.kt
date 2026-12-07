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
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import dev.rapidfire.settings.TriggerSettings
import dev.rapidfire.ui.applySystemBarPadding

class MainActivity : Activity() {

    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var enabledSwitch: Switch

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

    private fun refresh() {
        val service = FireService.instance
        statusText.setText(if (service != null) R.string.service_running else R.string.service_off)
        enabledSwitch.isChecked = TriggerSettings.enabled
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
