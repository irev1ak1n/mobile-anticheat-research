package dev.rapidfire

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.accessibility.AccessibilityEvent
import dev.rapidfire.diagnostics.SessionRecorder
import dev.rapidfire.settings.TriggerSettings

class FireService : AccessibilityService() {

    private var inputThread: HandlerThread? = null
    private var inputHandler: Handler? = null

    override fun onServiceConnected() {
        TriggerSettings.load(this)
        TriggerSettings.isLandscape = resources.configuration.isLandscape
        val thread = object : HandlerThread("rf-input", Process.THREAD_PRIORITY_URGENT_DISPLAY) {
            override fun onLooperPrepared() {
                SessionRecorder.inputThreadPriorityRaised =
                    Process.getThreadPriority(Process.myTid()) <= Process.THREAD_PRIORITY_URGENT_DISPLAY
            }
        }
        thread.start()
        val handler = Handler(thread.looper)
        inputThread = thread
        inputHandler = handler
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        tearDown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        tearDown()
        super.onDestroy()
    }

    private fun tearDown() {
        val thread = inputThread ?: return
        val handler = inputHandler
        inputThread = null
        inputHandler = null
        handler?.post { thread.quitSafely() }
    }

    private val Configuration.isLandscape get() = orientation == Configuration.ORIENTATION_LANDSCAPE
}
