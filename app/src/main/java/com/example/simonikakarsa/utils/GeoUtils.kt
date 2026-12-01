package com.example.simonikakarsa.utils

import android.location.Location
import kotlin.math.roundToInt

data class GeoValidationResult(
    val jarakMeter: Int,
    val radiusMeter: Int,
    val isInRadius: Boolean
)

object GeoUtils {
    // Titik acuan Balai Kalurahan Hargomulyo (radius ketat 100 m)
    const val OFFICE_LAT = -7.8685125
    const val OFFICE_LNG = 110.0612656
    const val MAX_RADIUS_METER = 100

    fun validasiRadiusKantor(
        userLat: Double,
        userLng: Double,
        officeLat: Double = OFFICE_LAT,
        officeLng: Double = OFFICE_LNG,
        maxRadiusMeter: Int = MAX_RADIUS_METER
    ): GeoValidationResult {
        val result = FloatArray(1)
        Location.distanceBetween(userLat, userLng, officeLat, officeLng, result)
        val jarak = result[0].roundToInt()
        return GeoValidationResult(
            jarakMeter = jarak,
            radiusMeter = maxRadiusMeter,
            isInRadius = jarak <= maxRadiusMeter
        )
    }
}