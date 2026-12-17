package io.gridpulse.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource

/**
 * Finds the phone's area once, while the app is open, using coarse location only. The result is stored as a
 * geohash cell, so the app never needs background location permission and never sends exact coordinates.
 */
object LocationCell {

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun refresh(context: Context, onResult: (String?) -> Unit) {
        if (!hasPermission(context)) {
            onResult(null)
            return
        }
        val client = LocationServices.getFusedLocationProviderClient(context)
        try {
            client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
                .addOnSuccessListener { location ->
                    if (location == null) {
                        onResult(null)
                    } else {
                        val cell = Geohash.encode(location.latitude, location.longitude)
                        Prefs(context).cell = cell
                        onResult(cell)
                    }
                }
                .addOnFailureListener { onResult(null) }
        } catch (e: SecurityException) {
            onResult(null)
        }
    }
}
