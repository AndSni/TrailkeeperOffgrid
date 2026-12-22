package com.asnidev.trailkeeperoffgrid.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng

/**
 * Start camera for a map that has no project data to fit.
 *
 * If a location permission is granted, returns the newest last-known
 * location at zoom 12. Otherwise returns a world view. Makes no network
 * request and uses no Google Play services.
 */
fun defaultCameraPosition(context: Context): CameraPosition {
    lastKnownLocation(context)?.let {
        return CameraPosition.Builder()
            .target(LatLng(it.latitude, it.longitude))
            .zoom(12.0)
            .build()
    }
    return CameraPosition.Builder()
        .target(LatLng(0.0, 0.0))
        .zoom(1.0)
        .build()
}

@SuppressLint("MissingPermission")
private fun lastKnownLocation(context: Context): Location? {
    val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
    if (!granted) return null
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    return try {
        manager.getProviders(true)
            .mapNotNull { manager.getLastKnownLocation(it) }
            .maxByOrNull { it.time }
    } catch (e: SecurityException) {
        null
    }
}
