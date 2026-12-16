package org.example.touchprobe

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Bundle
import android.provider.Settings
import android.view.InputDevice
import android.view.MotionEvent
import android.view.VerifiedMotionEvent
import android.view.View
import android.view.accessibility.AccessibilityManager
import java.io.File

class ProbeActivity : Activity() {
    private val rows = ArrayList<String>(40000)
    private lateinit var label: String

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        label = intent.getStringExtra("label") ?: "run"
        setContentView(Pad(this))
    }

    override fun onResume() { super.onResume(); File(filesDir, "env.txt").writeText(environment()) }

    override fun onPause() {
        super.onPause()
        File(filesDir, "$label.csv").writeText(HEADER + "\n" + rows.joinToString("\n") + "\n")
    }

    private fun environment() = buildString {
        val am = getSystemService(AccessibilityManager::class.java)
        appendLine("package=$packageName")
        appendLine("isEnabled=${am.isEnabled} touchExploration=${am.isTouchExplorationEnabled}")
        fun dump(n: String, l: List<AccessibilityServiceInfo>) {
            appendLine("$n: ${l.size}")
            l.forEach { appendLine("  ${it.id} capabilities=${it.capabilities} canPerformGestures=${it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0} isAccessibilityTool=${it.isAccessibilityTool}") }
        }
        dump("enabledServices", am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK))
        dump("installedServices", am.installedAccessibilityServiceList)
        appendLine("secure.enabled_accessibility_services=" + runCatching { Settings.Secure.getString(contentResolver, "enabled_accessibility_services") })
        appendLine("getPackageInfo(dev.rapidfire)=" + runCatching { packageManager.getPackageInfo("dev.rapidfire", 0).versionName })
        appendLine("queryIntentServices=" + packageManager.queryIntentServices(Intent("android.accessibilityservice.AccessibilityService"), 0).map { it.serviceInfo.packageName })
        InputDevice.getDeviceIds().forEach { i -> InputDevice.getDevice(i)?.let { d -> appendLine("inputDevice $i name=${d.name} virtual=${d.isVirtual} sources=0x${d.sources.toString(16)}") } }
        appendLine("InputDevice.getDevice(-1)=${InputDevice.getDevice(-1)?.name} getDevice(0)=${InputDevice.getDevice(0)?.name}")
        appendLine("refreshRate=${display?.refreshRate}")
    }

    private inner class Pad(c: Context) : View(c) {
        private val im = c.getSystemService(InputManager::class.java)
        init { setBackgroundColor(0xFF102030.toInt()); if (intent.getBooleanExtra("sensitive", false)) setAccessibilityDataSensitive(ACCESSIBILITY_DATA_SENSITIVE_YES) }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val now = System.nanoTime()
            val i = e.actionIndex
            val a = e.actionMasked
            val v = if (intent.getBooleanExtra("verify", false) && (a == 0 || a == 1)) runCatching { im.verifyInputEvent(e) }.getOrNull() as? VerifiedMotionEvent else null
            rows += listOf(now, e.eventTimeNanos, e.downTime, MotionEvent.actionToString(a), e.pointerCount, e.getPointerId(i), e.getToolType(i),
                e.getX(i), e.getY(i), e.getPressure(i), e.getSize(i), e.getTouchMajor(i), e.getTouchMinor(i), e.getToolMajor(i), e.getOrientation(i),
                e.deviceId, "0x" + e.source.toString(16), "0x" + e.flags.toString(16), e.edgeFlags, e.metaState, e.buttonState, e.classification,
                e.historySize, e.xPrecision, e.yPrecision,
                v != null, v?.deviceId ?: "", v?.getFlag(MotionEvent.FLAG_WINDOW_IS_OBSCURED) ?: "", v?.getFlag(0x800) ?: "").joinToString(",")
            return true
        }
    }

    companion object {
        const val HEADER = "deliveredNs,eventNs,downMs,action,pointerCount,pointerId,toolType,x,y,pressure,size,touchMajor,touchMinor,toolMajor,orientation,deviceId,source,flags,edgeFlags,metaState,buttonState,classification,history,xPrecision,yPrecision,verified,vDeviceId,vObscured,vFlag800"
    }
}
