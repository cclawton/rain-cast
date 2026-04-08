package com.rainapp.di

import android.content.Context
import com.rainapp.data.local.LocationProvider
import com.rainapp.data.local.UserPreferences
import com.rainapp.data.remote.BomRadarApi
import com.rainapp.data.repository.RadarRepository
import com.rainapp.domain.usecase.RainPredictionEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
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

        // Larger connection pool and dispatcher for parallel frame probing
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 32
        }

        return OkHttpClient.Builder()
            .addInterceptor(logging)
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(32, 2, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideBomRadarApi(httpClient: OkHttpClient): BomRadarApi {
        return BomRadarApi(httpClient)
    }

    @Provides
    @Singleton
    fun provideRadarRepository(
        @ApplicationContext context: Context,
        bomRadarApi: BomRadarApi
    ): RadarRepository {
        return RadarRepository(context, bomRadarApi)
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
