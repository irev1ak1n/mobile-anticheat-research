package dev.rapidfire

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.res.Configuration
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.accessibility.AccessibilityEvent
import dev.rapidfire.diagnostics.SessionRecorder
import dev.rapidfire.engine.TapEngine
import dev.rapidfire.overlay.TriggerOverlay
import dev.rapidfire.settings.TriggerSettings

/**
 * Hosts the overlay and the tap engine on a dedicated high-priority thread, so work on the main
 * thread cannot delay a release.
 *
 * The system stores the enabled service by class name: renaming or moving this class disables it
 * for existing users.
 */
class FireService : AccessibilityService() {

    private var inputThread: HandlerThread? = null
    private var inputHandler: Handler? = null
    @Volatile private var overlay: TriggerOverlay? = null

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
        handler.post {
            val engine = TapEngine(this, handler)
            overlay = TriggerOverlay(this, engine).also { it.refresh() }
        }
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
        handler?.post {
            overlay?.remove()
            overlay = null
            thread.quitSafely()
        }
    }

    private val Configuration.isLandscape get() = orientation == Configuration.ORIENTATION_LANDSCAPE
}
