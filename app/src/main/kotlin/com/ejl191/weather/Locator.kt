package com.ejl191.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.ejl191.weather.core.Place
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Finds the phone with Android's own services, so it also works without Google Play. */
class Locator(private val context: Context) {
    fun allowed() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_COARSE_LOCATION,
    ) == PackageManager.PERMISSION_GRANTED

    suspend fun find(): Place? {
        if (!allowed()) return null
        val manager = context.getSystemService(LocationManager::class.java)
        val fix = withTimeoutOrNull(12_000) { fresh(manager) } ?: lastKnown(manager) ?: return null
        val address = withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            runCatching {
                Geocoder(context, Locale.getDefault()).getFromLocation(fix.latitude, fix.longitude, 1)?.firstOrNull()
            }.getOrNull()
        }
        return Place(
            name = address?.locality ?: address?.subAdminArea ?: "Current location",
            region = address?.adminArea.orEmpty(),
            latitude = fix.latitude,
            longitude = fix.longitude,
        )
    }

    private suspend fun fresh(manager: LocationManager): Location? {
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
        return suspendCancellableCoroutine { cont ->
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            try {
                LocationManagerCompat.getCurrentLocation(
                    manager, provider, signal, ContextCompat.getMainExecutor(context),
                ) { if (cont.isActive) cont.resume(it) }
            } catch (_: SecurityException) {
                cont.resume(null)
            }
        }
    }

    private fun lastKnown(manager: LocationManager): Location? = manager.getProviders(true)
        .mapNotNull { p -> try { manager.getLastKnownLocation(p) } catch (_: SecurityException) { null } }
        .maxByOrNull { it.time }
}
