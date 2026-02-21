package com.rainapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.rainapp.MainActivity
import com.rainapp.R
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.repository.RadarFetchProgress
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.model.RadarRange
import com.rainapp.domain.usecase.RainPredictionEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

@AndroidEntryPoint
class RainWidget : AppWidgetProvider() {

    @Inject
    lateinit var radarRepository: RadarRepository

    @Inject
    lateinit var locationProvider: LocationProvider

    @Inject
    lateinit var predictionEngine: RainPredictionEngine

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)

        if (intent.action == AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, RainWidget::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)

            for (appWidgetId in appWidgetIds) {
                updateWidget(context, appWidgetManager, appWidgetId)
            }
        }
    }

    private fun updateWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_rain)

        // Set click to open app
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_title, pendingIntent)

        // Show loading state initially
        views.setTextViewText(R.id.widget_status, "Loading...")
        views.setTextViewText(R.id.widget_updated, "")
        appWidgetManager.updateAppWidget(appWidgetId, views)

        // Fetch data in background
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val location = locationProvider.getCurrentLocation()
                    ?: locationProvider.getLastLocation()

                if (location == null) {
                    withContext(Dispatchers.Main) {
                        views.setTextViewText(R.id.widget_status, "Location unavailable")
                        appWidgetManager.updateAppWidget(appWidgetId, views)
                    }
                    return@launch
                }

                val station = radarRepository.getNearestStation(location.latitude, location.longitude)

                radarRepository.fetchRadarSequence(station, RadarRange.KM_128, 6)
                    .collect { progress ->
                        when (progress) {
                            is RadarFetchProgress.Success -> {
                                val forecast = predictionEngine.generateForecast(
                                    progress.sequence, location
                                )

                                val statusText = when {
                                    forecast.isCurrentlyRaining -> "Currently raining"
                                    forecast.minutesUntilRain != null ->
                                        "Rain in ${forecast.minutesUntilRain} min"
                                    else -> "No rain expected"
                                }

                                val intensityText = if (forecast.currentIntensity > 0) {
                                    "Intensity: ${forecast.currentIntensity}/15"
                                } else ""

                                val updateTime = LocalDateTime.now()
                                    .format(DateTimeFormatter.ofPattern("HH:mm"))

                                withContext(Dispatchers.Main) {
                                    views.setTextViewText(R.id.widget_status, statusText)
                                    if (intensityText.isNotEmpty()) {
                                        views.setTextViewText(R.id.widget_intensity, intensityText)
                                        views.setViewVisibility(R.id.widget_intensity, android.view.View.VISIBLE)
                                    } else {
                                        views.setViewVisibility(R.id.widget_intensity, android.view.View.GONE)
                                    }
                                    views.setTextViewText(R.id.widget_updated, "Updated $updateTime")
                                    appWidgetManager.updateAppWidget(appWidgetId, views)
                                }
                            }
                            is RadarFetchProgress.Error -> {
                                withContext(Dispatchers.Main) {
                                    views.setTextViewText(R.id.widget_status, "Unable to load")
                                    appWidgetManager.updateAppWidget(appWidgetId, views)
                                }
                            }
                            else -> { }
                        }
                    }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    views.setTextViewText(R.id.widget_status, "Error loading data")
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                }
            }
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            val intent = Intent(context, RainWidget::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            }
            context.sendBroadcast(intent)
        }
    }
}
