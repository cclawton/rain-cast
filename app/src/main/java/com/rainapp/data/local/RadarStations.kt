package com.rainapp.data.local

import com.rainapp.domain.model.RadarStation
import kotlin.math.*

/**
 * Complete list of Australian Bureau of Meteorology radar stations.
 * Data sourced from BOM radar network documentation.
 */
object RadarStations {

    private val stations = listOf(
        // New South Wales
        RadarStation(3, "Wollongong (Appin)", -34.262, 150.874, "NSW"),
        RadarStation(4, "Namoi (Blackjack Mountain)", -31.024, 150.192, "NSW"),
        RadarStation(28, "Grafton", -29.622, 152.951, "NSW"),
        RadarStation(40, "Canberra (Captains Flat)", -35.661, 149.512, "ACT"),
        RadarStation(53, "Moree", -29.500, 149.850, "NSW"),
        RadarStation(54, "Newcastle", -32.730, 152.025, "NSW"),
        RadarStation(55, "Wagga Wagga", -35.166, 147.466, "NSW"),
        RadarStation(71, "Sydney (Terrey Hills)", -33.701, 151.210, "NSW"),
        RadarStation(97, "Yeoval", -32.750, 148.650, "NSW"),

        // Victoria
        RadarStation(2, "Melbourne", -37.855, 144.755, "VIC"),
        RadarStation(27, "Wimmera (Rainbow)", -35.994, 142.013, "VIC"),
        RadarStation(49, "Yarrawonga", -36.030, 146.023, "VIC"),
        RadarStation(68, "Bairnsdale", -37.888, 147.575, "VIC"),
        RadarStation(95, "Mildura", -34.235, 142.086, "VIC"),

        // Queensland
        RadarStation(8, "Gympie (Mt Kanigan)", -26.011, 152.577, "QLD"),
        RadarStation(19, "Cairns", -16.817, 145.683, "QLD"),
        RadarStation(22, "Mackay", -21.117, 149.217, "QLD"),
        RadarStation(23, "Gladstone", -23.855, 151.263, "QLD"),
        RadarStation(24, "Bowen", -19.886, 148.075, "QLD"),
        RadarStation(29, "Greenvale", -18.996, 145.025, "QLD"),
        RadarStation(32, "Warrego", -26.440, 147.349, "QLD"),
        RadarStation(33, "Longreach", -23.439, 144.292, "QLD"),
        RadarStation(36, "Mornington Island", -16.666, 139.167, "QLD"),
        RadarStation(50, "Brisbane (Marburg)", -27.608, 152.540, "QLD"),
        RadarStation(64, "Brisbane (Mt Stapylton)", -27.718, 153.240, "QLD"),
        RadarStation(66, "Brisbane (Marburg) Dual Pol", -27.608, 152.540, "QLD"),
        RadarStation(72, "Weipa", -12.666, 141.922, "QLD"),
        RadarStation(73, "Townsville (Hervey Range)", -19.419, 146.550, "QLD"),
        RadarStation(78, "Mount Isa", -20.711, 139.555, "QLD"),
        RadarStation(94, "Willis Island", -16.288, 149.965, "QLD"),
        RadarStation(98, "Emerald (Central Highlands)", -23.549, 148.239, "QLD"),

        // South Australia
        RadarStation(46, "Adelaide (Sellicks Hill)", -35.329, 138.500, "SA"),
        RadarStation(64, "Adelaide (Buckland Park)", -34.617, 138.469, "SA"),
        RadarStation(81, "Woomera", -31.157, 136.804, "SA"),
        RadarStation(82, "Ceduna", -32.130, 133.696, "SA"),
        RadarStation(83, "Mount Gambier", -37.748, 140.775, "SA"),

        // Western Australia
        RadarStation(5, "Carnarvon", -24.880, 113.670, "WA"),
        RadarStation(6, "Geraldton", -28.804, 114.697, "WA"),
        RadarStation(7, "Wyndham", -15.453, 128.119, "WA"),
        RadarStation(11, "Dampier", -20.650, 116.687, "WA"),
        RadarStation(12, "South Doodlakine", -31.777, 117.953, "WA"),
        RadarStation(13, "Kalgoorlie", -30.785, 121.454, "WA"),
        RadarStation(14, "Port Hedland", -20.372, 118.632, "WA"),
        RadarStation(15, "Halls Creek", -18.231, 127.663, "WA"),
        RadarStation(16, "Broome", -17.948, 122.235, "WA"),
        RadarStation(17, "Esperance", -33.830, 121.892, "WA"),
        RadarStation(25, "Albany", -34.941, 117.816, "WA"),
        RadarStation(26, "Perth (Serpentine)", -32.392, 115.867, "WA"),
        RadarStation(48, "Kununurra", -15.773, 128.656, "WA"),
        RadarStation(58, "Newdegate", -33.097, 119.009, "WA"),
        RadarStation(70, "Perth (South)", -32.392, 115.867, "WA"),

        // Northern Territory
        RadarStation(9, "Gove", -12.275, 136.823, "NT"),
        RadarStation(10, "Darwin (Berrimah)", -12.457, 130.927, "NT"),
        RadarStation(38, "Katherine (Tindal)", -14.512, 132.447, "NT"),
        RadarStation(39, "Warruwi", -11.649, 133.380, "NT"),
        RadarStation(63, "Darwin (Airport)", -12.425, 130.891, "NT"),

        // Tasmania
        RadarStation(37, "Hobart (Mount Koonya)", -43.112, 147.806, "TAS"),
        RadarStation(52, "Hobart (Airport)", -42.837, 147.503, "TAS"),
        RadarStation(76, "West Takone", -41.181, 145.579, "TAS")
    )

    /**
     * Find the nearest radar station to the given coordinates.
     *
     * @param latitude User's latitude
     * @param longitude User's longitude
     * @return The nearest radar station
     */
    fun findNearest(latitude: Double, longitude: Double): RadarStation {
        return stations.minByOrNull { station ->
            haversineDistance(latitude, longitude, station.latitude, station.longitude)
        } ?: stations.first()
    }

    /**
     * Find all radar stations within a given radius.
     *
     * @param latitude Center latitude
     * @param longitude Center longitude
     * @param radiusKm Radius in kilometers
     * @return List of stations within the radius, sorted by distance
     */
    fun findWithinRadius(latitude: Double, longitude: Double, radiusKm: Double): List<RadarStation> {
        return stations
            .map { station ->
                station to haversineDistance(latitude, longitude, station.latitude, station.longitude)
            }
            .filter { (_, distance) -> distance <= radiusKm }
            .sortedBy { (_, distance) -> distance }
            .map { (station, _) -> station }
    }

    /**
     * Get a radar station by its ID.
     *
     * @param id The BOM radar ID
     * @return The radar station, or null if not found
     */
    fun getById(id: Int): RadarStation? = stations.find { it.id == id }

    /**
     * Get all radar stations in a specific state.
     *
     * @param state The state code (e.g., "NSW", "VIC")
     * @return List of stations in that state
     */
    fun getByState(state: String): List<RadarStation> = stations.filter { it.state == state }

    /**
     * Get all available radar stations.
     */
    fun getAll(): List<RadarStation> = stations

    /**
     * Find a station by its BOM ID.
     */
    fun findById(id: Int): RadarStation? = stations.firstOrNull { it.id == id }

    /**
     * Calculate the distance between two points using the Haversine formula.
     *
     * @return Distance in kilometers
     */
    private fun haversineDistance(
        lat1: Double, lon1: Double,
        lat2: Double, lon2: Double
    ): Double {
        val earthRadiusKm = 6371.0

        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)

        val a = sin(dLat / 2).pow(2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2).pow(2)

        val c = 2 * atan2(sqrt(a), sqrt(1 - a))

        return earthRadiusKm * c
    }

    /**
     * Calculate distance from a location to a radar station.
     */
    fun distanceTo(latitude: Double, longitude: Double, station: RadarStation): Double {
        return haversineDistance(latitude, longitude, station.latitude, station.longitude)
    }
}
