package dev.touchorigin

import android.content.Context
import java.io.File

/** Rows of the CSV written for one run. */
class EventLog {

    private val rows = ArrayList<String>()

    fun add(values: Map<String, Any?>) {
        rows += COLUMNS.joinToString(",") { values[it]?.toString().orEmpty() }
    }

    fun clear() = rows.clear()

    fun writeTo(context: Context, label: String): File {
        val file = File(context.filesDir, "${label.replace(Regex("[^A-Za-z0-9_-]"), "_")}.csv")
        file.writeText((listOf(COLUMNS.joinToString(",")) + rows).joinToString("\n", postfix = "\n"))
        return file
    }

    companion object {
        val COLUMNS = listOf(
            "kind", "origin", "blocked", "deliveredNs", "eventNs", "action", "pointerCount", "pointerId",
            "toolType", "deviceId", "source", "flags", "x", "y", "pressure", "size", "touchMajor",
            "xPrecision", "yPrecision", "classifyNs", "verifyNs", "verified", "verifiedDeviceId",
            "verifiedAccessibility", "touchBacked",
        )
    }
}
