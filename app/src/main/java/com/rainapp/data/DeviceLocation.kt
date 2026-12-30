package com.rainapp.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Uses the platform location service, so it works without Google Play services. */
class DeviceLocation(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    fun hasPermission() = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    ).any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

    /** The most recent fix the device already holds, if it is no older than [maxAgeMs]. */
    @SuppressLint("MissingPermission")
    fun lastKnown(maxAgeMs: Long): Location? {
        if (!hasPermission()) return null
        return manager.getProviders(true)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
            ?.takeIf { System.currentTimeMillis() - it.time < maxAgeMs }
    }

    @SuppressLint("MissingPermission")
    suspend fun current(): Location? {
        if (!hasPermission()) return null
        val providers = manager.getProviders(true)
        val preferred = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { it in providers }
        lastKnown(2 * 60_000)?.let { return it }
        for (provider in preferred) {
            val fresh = withTimeoutOrNull(10_000) { request(provider) }
            if (fresh != null) return fresh
        }
        return lastKnown(Long.MAX_VALUE)
    }

    @SuppressLint("MissingPermission")
    private suspend fun request(provider: String): Location? = suspendCancellableCoroutine { result ->
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val cancel = CancellationSignal()
                result.invokeOnCancellation { cancel.cancel() }
                manager.getCurrentLocation(provider, cancel, context.mainExecutor) { result.resume(it) }
            } else {
                val listener = object : android.location.LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (result.isActive) result.resume(location)
                    }

                    @Deprecated("Required before API 30")
                    override fun onStatusChanged(p: String?, status: Int, extras: android.os.Bundle?) = Unit
                    override fun onProviderEnabled(p: String) = Unit
                    override fun onProviderDisabled(p: String) = Unit
                }
                result.invokeOnCancellation { manager.removeUpdates(listener) }
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            }
        } catch (e: Exception) {
            // Precise providers refuse coarse-only permission; the caller tries the next one.
            result.resume(null)
        }
    }
}
