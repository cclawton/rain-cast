package com.rainapp.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.rainapp.MainActivity
import com.rainapp.R
import com.rainapp.RainApp
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class RainAlertService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = createForegroundNotification()
        startForeground(FOREGROUND_NOTIFICATION_ID, notification)

        // Service will be stopped after work is done
        return START_NOT_STICKY
    }

    private fun createForegroundNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, RainApp.CHANNEL_UPDATES)
            .setSmallIcon(R.drawable.ic_rain)
            .setContentTitle("Updating radar data")
            .setContentText("Checking for rain in your area...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    companion object {
        private const val FOREGROUND_NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, RainAlertService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, RainAlertService::class.java)
            context.stopService(intent)
        }
    }
}

/**
 * Helper object for sending rain alert notifications.
 */
object RainAlertNotification {

    private const val NOTIFICATION_ID = 2001

    fun show(
        context: Context,
        minutesUntilRain: Int,
        intensity: Int
    ) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            },
            PendingIntent.FLAG_IMMUTABLE
        )

        val intensityText = when {
            intensity <= 3 -> "Light rain"
            intensity <= 7 -> "Moderate rain"
            intensity <= 11 -> "Heavy rain"
            else -> "Intense rain"
        }

        val notification = NotificationCompat.Builder(context, RainApp.CHANNEL_RAIN_ALERTS)
            .setSmallIcon(R.drawable.ic_rain)
            .setContentTitle("Rain Alert")
            .setContentText("$intensityText expected in $minutesUntilRain minutes")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVibrate(longArrayOf(0, 250, 250, 250))
            .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
    }
}
