package dev.rapidfire

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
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

    val isEditing: Boolean get() = overlay?.isEditing == true

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = withOverlay { stopFiring("screen off") }
    }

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
            engine.onSessionEnd = { mainHandler.post { onSessionEnded?.invoke() } }
            overlay = TriggerOverlay(this, engine).also { it.refresh() }
            instance = this
            notifyStateChanged()
        }
        registerReceiver(
            screenOffReceiver,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            null,
            handler,
            Context.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val isLandscape = newConfig.isLandscape
        withOverlay {
            if (isLandscape != TriggerSettings.isLandscape) {
                stopFiring("rotation")
                TriggerSettings.isLandscape = isLandscape
            }
            refresh()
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

    fun applySettings() = withOverlay { refresh() }

    fun setEnabled(enabled: Boolean) = withOverlay { setEnabled(enabled) }

    fun setEditing(editing: Boolean) = withOverlay { setEditing(editing) }

    private fun withOverlay(action: TriggerOverlay.() -> Unit) {
        inputHandler?.post { overlay?.action() }
    }

    private fun tearDown() {
        val thread = inputThread ?: return
        val handler = inputHandler
        inputThread = null
        inputHandler = null
        instance = null
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: IllegalArgumentException) {
        }
        handler?.post {
            overlay?.remove()
            overlay = null
            thread.quitSafely()
        }
        notifyStateChanged()
    }

    private val Configuration.isLandscape get() = orientation == Configuration.ORIENTATION_LANDSCAPE

    companion object {
        private val mainHandler = Handler(Looper.getMainLooper())

        @Volatile
        var instance: FireService? = null
            private set

        /** Both listeners are invoked on the main thread. */
        @Volatile var onStateChanged: (() -> Unit)? = null
        @Volatile var onSessionEnded: (() -> Unit)? = null

        fun notifyStateChanged() {
            mainHandler.post { onStateChanged?.invoke() }
        }
    }
}
