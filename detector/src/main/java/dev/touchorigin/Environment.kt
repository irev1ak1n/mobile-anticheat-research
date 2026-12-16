package dev.touchorigin

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.view.accessibility.AccessibilityManager
import dev.touchorigin.core.GestureService

object Environment {
    /** Needs no permission. Being enabled shows that a service can inject, not that it does. */
    fun gestureServices(context: Context): List<GestureService> =
        context.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .filter { it.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0 }
            .map { GestureService(it.id, it.isAccessibilityTool) }
}
