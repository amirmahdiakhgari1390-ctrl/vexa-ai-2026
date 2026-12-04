package com.vexa.ai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/** بعد از روشن شدن گوشی، سرویس Vexa را دوباره بالا می‌آورد */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            val prefs = context.getSharedPreferences("vexa_prefs", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("always_on", true)) return
            val svc = Intent(context, VexaService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svc)
            } else {
                context.startService(svc)
            }
        }
    }
}
