package dev.touchorigin

import android.content.Context
import android.os.Build
import dev.touchorigin.core.TimingAnalyzer
import dev.touchorigin.core.TimingFeatures
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** What was true during a run, stored next to its event log. */
object RunSummary {
    private val TEST_PACKAGES = listOf("dev.touchorigin", "dev.rapidfire")

    fun write(context: Context, label: String, guarded: GuardedLayout, timing: TimingFeatures, activations: Int) {
        val services = guarded.gestureServices.map {
            // Names of unrelated services would reveal which other apps the person uses.
            val id = if (TEST_PACKAGES.any(it.id::startsWith)) it.id else "other"
            JSONObject().put("id", id).put("tool", it.isAccessibilityTool)
        }
        val summary = JSONObject()
            .put("label", label)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("release", Build.VERSION.RELEASE)
            .put("model", Build.MODEL)
            .put("build", Build.DISPLAY)
            .put("refreshRate", context.display.refreshRate.toDouble())
            .put("mode", guarded.mode.name)
            .put("gestureServices", JSONArray(services))
            .put("activations", activations)
            .put("timingTaps", timing.taps)
            .put("intervalModeShare", timing.intervalModeShare)
            .put("pressModeShare", timing.pressModeShare)
            .put("positionModeShare", timing.positionModeShare)
            .put("timingVerdict", TimingAnalyzer.verdict(timing).name)
        File(context.filesDir, "${label.replace(Regex("[^A-Za-z0-9_-]"), "_")}.json").writeText(summary.toString(2))
    }
}
