package dev.touchorigin.injector

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.view.WindowManager

class CommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val service = InjectorService.instance
        setResultData(
            when (intent.getStringExtra("cmd")) {
                // An ordinary overlay needs no accessibility service, so it also works with none enabled.
                "appoverlay" -> appOverlay(context).show(intent.getIntExtra("y", 0), intent.getIntExtra("height", 300))
                "hideapp" -> appOverlay(context).hide()
                else -> service?.execute(intent) ?: "service not running"
            },
        )
    }

    private fun appOverlay(context: Context) = appOverlay
        ?: OverlayProbe(context.applicationContext, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            .also { appOverlay = it }

    private companion object {
        var appOverlay: OverlayProbe? = null
    }
}
