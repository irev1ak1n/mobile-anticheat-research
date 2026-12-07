package dev.inputguard.injector

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val service = InjectorService.instance
        setResultData(if (service == null) "service not running" else service.execute(intent))
    }
}
