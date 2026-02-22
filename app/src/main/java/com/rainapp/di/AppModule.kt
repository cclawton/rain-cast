package com.rainapp.di

import android.content.Context
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.remote.RainViewerApi
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.usecase.RainPredictionEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRainViewerApi(httpClient: OkHttpClient): RainViewerApi {
        return RainViewerApi(httpClient)
    }

    @Provides
    @Singleton
    fun provideRadarRepository(
        @ApplicationContext context: Context,
        rainViewerApi: RainViewerApi
    ): RadarRepository {
        return RadarRepository(context, rainViewerApi)
    }

    @Provides
    @Singleton
    fun provideLocationProvider(
        @ApplicationContext context: Context
    ): LocationProvider {
        return LocationProvider(context)
    }

    @Provides
    @Singleton
    fun provideUserPreferences(
        @ApplicationContext context: Context
    ): UserPreferences {
        return UserPreferences(context)
    }

    @Provides
    @Singleton
    fun provideRainPredictionEngine(): RainPredictionEngine {
        return RainPredictionEngine()
    }
}
