package com.example.backend

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Starts [MovinServerService] on device boot (or app update) when the user has enabled
 * "Auto-start on Boot" in Settings and completed initial server setup.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = MovinPreferences(appContext).getSnapshot()
                if (prefs.autoStartOnBoot && prefs.isInitialized) {
                    MovinLogStore(appContext).append(
                        "bridge",
                        "INFO",
                        "Auto-start on Boot triggered ($action) — launching MovinServerService.",
                    )
                    MovinServerService.start(appContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
