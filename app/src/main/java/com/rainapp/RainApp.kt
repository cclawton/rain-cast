package com.rainapp

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class RainApp : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        // Pre-emptively download radar tiles for last-used station
        com.rainapp.service.RadarSyncWorker.runOnce(this)
        com.rainapp.service.RadarSyncWorker.schedule(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val rainAlertChannel = NotificationChannel(
                CHANNEL_RAIN_ALERTS,
                getString(R.string.rain_alert_channel),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.rain_alert_channel_description)
                enableVibration(true)
                enableLights(true)
            }

            val updateChannel = NotificationChannel(
                CHANNEL_UPDATES,
                "Background Updates",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notifications for background radar updates"
                setShowBadge(false)
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(rainAlertChannel)
            notificationManager.createNotificationChannel(updateChannel)
        }
    }

    companion object {
        const val CHANNEL_RAIN_ALERTS = "rain_alerts"
        const val CHANNEL_UPDATES = "updates"
    }
}
