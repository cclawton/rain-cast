package com.rainapp.domain.model

/**
 * Represents a BOM radar station with its location and available product codes.
 *
 * @param id The BOM radar ID number (e.g., 71 for Sydney Terrey Hills)
 * @param name Human-readable name of the radar location
 * @param latitude Station latitude in decimal degrees
 * @param longitude Station longitude in decimal degrees
 * @param state Australian state/territory
 * @param type Radar type (e.g., "Doppler", "Standard")
 */
data class RadarStation(
    val id: Int,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val state: String,
    val type: String = "Doppler"
) {
    /**
     * Returns the IDR product code for a given range.
     * BOM uses: 1 = 512km, 2 = 256km, 3 = 128km, 4 = 64km
     */
    fun getProductCode(range: RadarRange): String {
        val rangeDigit = when (range) {
            RadarRange.KM_512 -> 1
            RadarRange.KM_256 -> 2
            RadarRange.KM_128 -> 3
            RadarRange.KM_64 -> 4
        }
        return "IDR%02d%d".format(id, rangeDigit)
    }

    /**
     * Returns the background image product code for a given range.
     */
    fun getBackgroundCode(range: RadarRange): String {
        return "${getProductCode(range)}.background.png"
    }

    /**
     * Returns the locations overlay product code for a given range.
     */
    fun getLocationsCode(range: RadarRange): String {
        return "${getProductCode(range)}.locations.png"
    }

    /**
     * Returns the topography overlay product code for a given range.
     */
    fun getTopographyCode(range: RadarRange): String {
        return "${getProductCode(range)}.topography.png"
    }
}

enum class RadarRange(val kilometers: Int, val description: String) {
    KM_64(64, "64 km"),
    KM_128(128, "128 km"),
    KM_256(256, "256 km"),
    KM_512(512, "512 km")
}
