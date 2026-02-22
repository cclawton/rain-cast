package com.rainapp.service

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.*
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.repository.RadarFetchProgress
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.model.RadarRange
import com.rainapp.domain.usecase.RainPredictionEngine
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import java.util.concurrent.TimeUnit

/**
 * WorkManager worker that periodically checks for rain and sends alerts.
 */
@HiltWorker
class RainCheckWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParams: WorkerParameters,
    private val radarRepository: RadarRepository,
    private val locationProvider: LocationProvider,
    private val predictionEngine: RainPredictionEngine,
    private val userPreferences: UserPreferences
) : CoroutineWorker(context, workerParams) {

    override suspend fun doWork(): Result {
        val settings = userPreferences.settings.first()

        // Check if notifications are enabled
        if (!settings.notificationsEnabled) {
            return Result.success()
        }

        // Get current location
        val location = locationProvider.getCurrentLocation()
            ?: locationProvider.getLastLocation()
            ?: return Result.retry()

        // Find nearest radar
        val station = radarRepository.getNearestStation(location.latitude, location.longitude)

        // Fetch radar data
        var forecast: com.rainapp.domain.model.RainForecast? = null

        radarRepository.fetchRadarSequence(
            station, RadarRange.KM_128, 6,
            latitude = location.latitude, longitude = location.longitude
        )
            .collect { progress ->
                if (progress is RadarFetchProgress.Success) {
                    forecast = predictionEngine.generateForecast(progress.sequence, location)
                }
            }

        // Check if rain is expected within the alert lead time
        forecast?.let { f ->
            val alertLeadTime = settings.alertLeadTimeMinutes
            val minutesUntilRain = f.minutesUntilRain

            if (minutesUntilRain != null && minutesUntilRain in 1..alertLeadTime) {
                val maxIntensity = f.predictions
                    .filter { it.minutesFromNow <= alertLeadTime }
                    .maxOfOrNull { it.intensity } ?: 0

                if (maxIntensity > 0) {
                    RainAlertNotification.show(
                        context = context,
                        minutesUntilRain = minutesUntilRain,
                        intensity = maxIntensity
                    )
                }
            }
        }

        // Update widget
        RainWidgetUpdater.update(context, forecast)

        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "rain_check_work"

        /**
         * Schedule periodic rain checks.
         */
        fun schedule(context: Context, intervalMinutes: Int = 10) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = PeriodicWorkRequestBuilder<RainCheckWorker>(
                intervalMinutes.toLong(), TimeUnit.MINUTES
            )
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    WorkRequest.MIN_BACKOFF_MILLIS,
                    TimeUnit.MILLISECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                workRequest
            )
        }

        /**
         * Cancel scheduled rain checks.
         */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        /**
         * Run an immediate one-time check.
         */
        fun runOnce(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val workRequest = OneTimeWorkRequestBuilder<RainCheckWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueue(workRequest)
        }
    }
}

/**
 * Helper to update the home screen widget.
 */
object RainWidgetUpdater {
    fun update(context: Context, forecast: com.rainapp.domain.model.RainForecast?) {
        // Widget update will be handled by the widget provider
        val intent = android.content.Intent(context, com.rainapp.widget.RainWidget::class.java).apply {
            action = android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE
        }
        context.sendBroadcast(intent)
    }
}
