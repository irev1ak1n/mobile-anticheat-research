package dev.rapidfire.benchmark

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import dev.rapidfire.FireService
import dev.rapidfire.MainActivity
import dev.rapidfire.diagnostics.DiagnosticsActivity
import dev.rapidfire.settings.FireMode
import dev.rapidfire.settings.TriggerSettings

/**
 * Applies settings passed as intent extras so benchmarks can be scripted:
 * `adb shell am start -n dev.rapidfire/.benchmark.BenchmarkActivity --ei pressMs 8 --ei intervalMs 17 --ez diag true`
 */
class BenchmarkActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TriggerSettings.load(this)
        intent.extras?.let(::applyExtras)
        val openDiagnostics = intent.getBooleanExtra("diag", false)
        val destination = if (openDiagnostics) DiagnosticsActivity::class.java else MainActivity::class.java
        startActivity(Intent(this, destination))
        finish()
    }

    private fun applyExtras(extras: Bundle) {
        with(TriggerSettings) {
            useSeparateTarget = extras.getBoolean("customTarget", useSeparateTarget)
            fireMode = FireMode.entries.getOrElse(extras.getInt("mode", fireMode.ordinal)) { FireMode.HOLD }
            pressMs = extras.getInt("pressMs", pressMs).coerceAtLeast(1)
            intervalMs = extras.getInt("intervalMs", intervalMs).coerceAtLeast(0)
            tapsPerGesture = extras.getInt("batch", tapsPerGesture).coerceAtLeast(AUTO_BATCH)
            radiusDp = extras.getInt("radiusDp", radiusDp)
            save()
        }
        FireService.instance?.applySettings()
    }
}
