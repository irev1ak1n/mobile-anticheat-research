package dev.inputguard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import dev.inputguard.core.Action
import dev.inputguard.core.GuardMode
import dev.inputguard.core.Origin
import dev.inputguard.core.Tap
import dev.inputguard.core.TimingAnalyzer
import dev.inputguard.core.TouchRecord

/**
 * Offline test screen: a protected target, the input origins seen on it and the guard settings.
 *
 * A run can be scripted with the extras `mode`, `platform`, `verify` and `label`; the log is written
 * to the app's files directory when the screen stops.
 */
class GuardActivity : Activity() {

    private val log = EventLog()
    private val counts = sortedMapOf<Origin, Int>()
    private val taps = ArrayList<Tap>()
    private var openTap: TouchRecord? = null
    private var label = "manual"

    private lateinit var guarded: GuardedLayout
    private lateinit var target: TargetView
    private lateinit var status: TextView
    private lateinit var modes: RadioGroup
    private lateinit var platformSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        target = TargetView(this, log)
        guarded = GuardedLayout(this).also {
            it.log = log
            it.listener = ::onTouch
            val margin = (24 * resources.displayMetrics.density).toInt()
            it.setPadding(margin, margin, margin, margin)
            it.addView(target)
        }
        status = TextView(this).apply { textSize = 13f }
        modes = RadioGroup(this).apply {
            listOf(R.string.mode_observe, R.string.mode_block_untrusted, R.string.mode_block_synthetic)
                .forEachIndexed { index, text ->
                    addView(RadioButton(context).apply { id = MODE_ID_BASE + index; setText(text) })
                }
            setOnCheckedChangeListener { _, id -> guarded.mode = GuardMode.entries[id - MODE_ID_BASE] }
        }
        platformSwitch = Switch(this).apply {
            setText(R.string.platform_protection)
            setOnCheckedChangeListener { _, checked -> setPlatformProtection(checked) }
        }
        val buttons = LinearLayout(this).apply {
            addView(button(R.string.reset, ::reset))
            addView(button(R.string.save, ::save))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
            addView(modes)
            addView(platformSwitch)
            addView(buttons)
            addView(status, LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.35f))
            addView(guarded, LayoutParams(LayoutParams.MATCH_PARENT, 0, 0.65f))
        }
        setContentView(root)
        configure(intent)
    }

    override fun onResume() {
        super.onResume()
        guarded.gestureServices = Environment.gestureServices(this)
        showStatus()
    }

    override fun onStop() {
        super.onStop()
        log.writeTo(this, label)
    }

    private fun configure(intent: Intent) {
        label = intent.getStringExtra("label") ?: label
        val mode = intent.getStringExtra("mode")?.let(GuardMode::valueOf) ?: GuardMode.OBSERVE
        modes.check(MODE_ID_BASE + mode.ordinal)
        platformSwitch.isChecked = intent.getBooleanExtra("platform", false)
        guarded.verifyEvents = intent.getBooleanExtra("verify", false)
    }

    private fun setPlatformProtection(enabled: Boolean) {
        target.setAccessibilityDataSensitive(
            if (enabled) View.ACCESSIBILITY_DATA_SENSITIVE_YES else View.ACCESSIBILITY_DATA_SENSITIVE_NO,
        )
    }

    private fun onTouch(record: TouchRecord, origin: Origin) {
        if (record.action == Action.DOWN) {
            counts.merge(origin, 1, Int::plus)
            openTap = record
        } else if (record.action == Action.UP) {
            openTap?.let { taps += Tap(it.eventTimeNs, record.eventTimeNs, it.x, it.y) }
            openTap = null
            status.post(::showStatus)
        }
    }

    private fun showStatus() {
        val features = TimingAnalyzer.features(taps.takeLast(TIMING_WINDOW))
        val services = guarded.gestureServices.joinToString("\n") {
            "  ${it.id} (${if (it.isAccessibilityTool) "tool" else "not a tool"})"
        }.ifEmpty { "  none" }
        status.text = buildString {
            appendLine("Gesture services enabled:")
            appendLine(services)
            appendLine("Touches by origin: ${counts.ifEmpty { "none yet" }}")
            appendLine("Target activations: ${target.activations}")
            appendLine("Timing: ${TimingAnalyzer.verdict(features)} (${features.taps} taps)")
        }
    }

    private fun reset() {
        log.clear()
        counts.clear()
        taps.clear()
        target.activations = 0
        showStatus()
    }

    private fun save() {
        val file = log.writeTo(this, label)
        Toast.makeText(this, getString(R.string.saved, file.name), Toast.LENGTH_SHORT).show()
    }

    private fun button(text: Int, onClick: () -> Unit) = Button(this).apply {
        setText(text)
        setOnClickListener { onClick() }
    }

    private companion object {
        const val MODE_ID_BASE = 100
        const val TIMING_WINDOW = 200
    }
}
