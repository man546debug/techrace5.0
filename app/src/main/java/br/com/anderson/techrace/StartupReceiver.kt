package br.com.anderson.techrace

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Start only after unlock/boot or an app update, and only with the user's saved opt-in. */
class StartupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        if(intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val settings=StartupSettings(context)
        if(!settings.withAndroid) return
        val started=MonitoringControl.start(context)
        if(started && !settings.minimized && (Build.VERSION.SDK_INT<29 || Settings.canDrawOverlays(context))) {
            try { context.startActivity(Intent(context,MainActivity::class.java).apply {
                action=MonitoringControl.SHOW_PANEL
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }) } catch (_: Exception) { /* The notification remains the supported way to open the panel. */ }
        }
    }
}
