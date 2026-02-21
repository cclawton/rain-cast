package com.rainapp.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Receiver to reschedule background work after device boot.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Reschedule the periodic rain check work
            RainCheckWorker.schedule(context)
        }
    }
}
