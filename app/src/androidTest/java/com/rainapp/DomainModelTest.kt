package com.rainapp

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rainapp.domain.model.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class DomainModelTest {

    // -- RainPrediction Tests --

    @Test
    fun rainPrediction_isRaining_trueWhenIntensityAboveZero() {
        val prediction = RainPrediction(Instant.now(), 0, 5, 2.0, 0.8)
        assert(prediction.isRaining) { "Expected isRaining=true for intensity 5" }
    }

    @Test
    fun rainPrediction_isRaining_falseWhenIntensityZero() {
        val prediction = RainPrediction(Instant.now(), 0, 0, 0.0, 0.9)
        assert(!prediction.isRaining) { "Expected isRaining=false for intensity 0" }
    }

    @Test
    fun rainPrediction_intensityDescription_noRain() {
        val p = RainPrediction(Instant.now(), 0, 0, 0.0, 0.9)
        assert(p.intensityDescription == "No rain") { "Got: ${p.intensityDescription}" }
    }

    @Test
    fun rainPrediction_intensityDescription_lightRain() {
        val p = RainPrediction(Instant.now(), 0, 2, 0.5, 0.9)
        assert(p.intensityDescription == "Light rain") { "Got: ${p.intensityDescription}" }
    }

    @Test
    fun rainPrediction_intensityDescription_moderateRain() {
        val p = RainPrediction(Instant.now(), 0, 5, 3.0, 0.8)
        assert(p.intensityDescription == "Moderate rain") { "Got: ${p.intensityDescription}" }
    }

    @Test
    fun rainPrediction_intensityDescription_heavyRain() {
        val p = RainPrediction(Instant.now(), 0, 10, 20.0, 0.7)
        assert(p.intensityDescription == "Heavy rain") { "Got: ${p.intensityDescription}" }
    }

    @Test
    fun rainPrediction_intensityDescription_intenseRain() {
        val p = RainPrediction(Instant.now(), 0, 15, 100.0, 0.6)
        assert(p.intensityDescription == "Intense rain") { "Got: ${p.intensityDescription}" }
    }

    // -- RainForecast Tests --

    private fun createForecast(predictions: List<RainPrediction>): RainForecast {
        return RainForecast(
            location = LocationPoint(-33.8688, 151.2093),
            radarStation = RadarStation(71, "Sydney", -33.7, 151.2, "NSW"),
            generatedAt = Instant.now(),
            predictions = predictions,
            rainMovement = null
        )
    }

    @Test
    fun rainForecast_isCurrentlyRaining_true() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 5, 2.0, 0.8)
        )
        val forecast = createForecast(predictions)
        assert(forecast.isCurrentlyRaining) { "Expected currently raining" }
    }

    @Test
    fun rainForecast_isCurrentlyRaining_false() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 0, 0.0, 0.9)
        )
        val forecast = createForecast(predictions)
        assert(!forecast.isCurrentlyRaining) { "Expected not currently raining" }
    }

    @Test
    fun rainForecast_minutesUntilRain_returnsCorrectValue() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 0, 0.0, 0.9),
            RainPrediction(Instant.now(), 5, 0, 0.0, 0.8),
            RainPrediction(Instant.now(), 10, 0, 0.0, 0.7),
            RainPrediction(Instant.now(), 15, 3, 1.0, 0.6)
        )
        val forecast = createForecast(predictions)
        assert(forecast.minutesUntilRain == 15) {
            "Expected 15 but got ${forecast.minutesUntilRain}"
        }
    }

    @Test
    fun rainForecast_minutesUntilRain_returnsNull_whenNoRain() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 0, 0.0, 0.9),
            RainPrediction(Instant.now(), 30, 0, 0.0, 0.8),
            RainPrediction(Instant.now(), 60, 0, 0.0, 0.7)
        )
        val forecast = createForecast(predictions)
        assert(forecast.minutesUntilRain == null) { "Expected null minutes until rain" }
    }

    @Test
    fun rainForecast_minutesUntilRain_returnsZero_whenCurrentlyRaining() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 5, 2.0, 0.8)
        )
        val forecast = createForecast(predictions)
        assert(forecast.minutesUntilRain == 0) { "Expected 0 for currently raining" }
    }

    @Test
    fun rainForecast_minutesUntilRainStops_returnsValue_whenRaining() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 5, 2.0, 0.8),
            RainPrediction(Instant.now(), 5, 3, 1.0, 0.7),
            RainPrediction(Instant.now(), 10, 0, 0.0, 0.6)
        )
        val forecast = createForecast(predictions)
        assert(forecast.minutesUntilRainStops == 10) {
            "Expected 10 but got ${forecast.minutesUntilRainStops}"
        }
    }

    @Test
    fun rainForecast_minutesUntilRainStops_returnsNull_whenNotRaining() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 0, 0.0, 0.9)
        )
        val forecast = createForecast(predictions)
        assert(forecast.minutesUntilRainStops == null) { "Expected null" }
    }

    @Test
    fun rainForecast_maxIntensityNext30Min() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 2, 0.5, 0.9),
            RainPrediction(Instant.now(), 10, 8, 10.0, 0.8),
            RainPrediction(Instant.now(), 20, 5, 3.0, 0.7),
            RainPrediction(Instant.now(), 30, 3, 1.0, 0.6),
            RainPrediction(Instant.now(), 40, 12, 50.0, 0.5),
            RainPrediction(Instant.now(), 60, 1, 0.2, 0.4)
        )
        val forecast = createForecast(predictions)
        assert(forecast.maxIntensityNext30Min == 8) {
            "Expected 8 but got ${forecast.maxIntensityNext30Min}"
        }
    }

    @Test
    fun rainForecast_maxIntensityNext60Min() {
        val predictions = listOf(
            RainPrediction(Instant.now(), 0, 2, 0.5, 0.9),
            RainPrediction(Instant.now(), 10, 8, 10.0, 0.8),
            RainPrediction(Instant.now(), 40, 12, 50.0, 0.5),
            RainPrediction(Instant.now(), 60, 1, 0.2, 0.4)
        )
        val forecast = createForecast(predictions)
        assert(forecast.maxIntensityNext60Min == 12) {
            "Expected 12 but got ${forecast.maxIntensityNext60Min}"
        }
    }

    // -- RainMovement Tests --

    @Test
    fun rainMovement_directionDescription_north() {
        val m = RainMovement(0.0, 10.0, 0.8)
        assert(m.directionDescription == "North") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_northeast() {
        val m = RainMovement(45.0, 10.0, 0.8)
        assert(m.directionDescription == "Northeast") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_east() {
        val m = RainMovement(90.0, 10.0, 0.8)
        assert(m.directionDescription == "East") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_southeast() {
        val m = RainMovement(135.0, 10.0, 0.8)
        assert(m.directionDescription == "Southeast") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_south() {
        val m = RainMovement(180.0, 10.0, 0.8)
        assert(m.directionDescription == "South") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_southwest() {
        val m = RainMovement(225.0, 10.0, 0.8)
        assert(m.directionDescription == "Southwest") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_west() {
        val m = RainMovement(270.0, 10.0, 0.8)
        assert(m.directionDescription == "West") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_northwest() {
        val m = RainMovement(315.0, 10.0, 0.8)
        assert(m.directionDescription == "Northwest") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_handlesNegativeDegrees() {
        val m = RainMovement(-90.0, 10.0, 0.8)
        assert(m.directionDescription == "West") { "Got: ${m.directionDescription}" }
    }

    @Test
    fun rainMovement_directionDescription_handles360() {
        val m = RainMovement(360.0, 10.0, 0.8)
        assert(m.directionDescription == "North") { "Got: ${m.directionDescription}" }
    }

    // -- RadarStation Tests --

    @Test
    fun radarStation_getProductCode_km128() {
        val station = RadarStation(71, "Sydney (Terrey Hills)", -33.7, 151.2, "NSW")
        assert(station.getProductCode(RadarRange.KM_128) == "IDR713") {
            "Got: ${station.getProductCode(RadarRange.KM_128)}"
        }
    }

    @Test
    fun radarStation_getProductCode_km64() {
        val station = RadarStation(71, "Sydney (Terrey Hills)", -33.7, 151.2, "NSW")
        assert(station.getProductCode(RadarRange.KM_64) == "IDR714") {
            "Got: ${station.getProductCode(RadarRange.KM_64)}"
        }
    }

    @Test
    fun radarStation_getProductCode_km256() {
        val station = RadarStation(71, "Sydney (Terrey Hills)", -33.7, 151.2, "NSW")
        assert(station.getProductCode(RadarRange.KM_256) == "IDR712") {
            "Got: ${station.getProductCode(RadarRange.KM_256)}"
        }
    }

    @Test
    fun radarStation_getProductCode_km512() {
        val station = RadarStation(71, "Sydney (Terrey Hills)", -33.7, 151.2, "NSW")
        assert(station.getProductCode(RadarRange.KM_512) == "IDR711") {
            "Got: ${station.getProductCode(RadarRange.KM_512)}"
        }
    }

    @Test
    fun radarStation_getBackgroundCode() {
        val station = RadarStation(71, "Sydney", -33.7, 151.2, "NSW")
        val code = station.getBackgroundCode(RadarRange.KM_128)
        assert(code == "IDR713.background.png") { "Got: $code" }
    }

    @Test
    fun radarStation_getLocationsCode() {
        val station = RadarStation(71, "Sydney", -33.7, 151.2, "NSW")
        val code = station.getLocationsCode(RadarRange.KM_128)
        assert(code == "IDR713.locations.png") { "Got: $code" }
    }

    @Test
    fun radarStation_getTopographyCode() {
        val station = RadarStation(71, "Sydney", -33.7, 151.2, "NSW")
        val code = station.getTopographyCode(RadarRange.KM_128)
        assert(code == "IDR713.topography.png") { "Got: $code" }
    }

    // -- RadarRange Tests --

    @Test
    fun radarRange_km64_values() {
        assert(RadarRange.KM_64.kilometers == 64)
        assert(RadarRange.KM_64.description == "64 km")
    }

    @Test
    fun radarRange_km128_values() {
        assert(RadarRange.KM_128.kilometers == 128)
        assert(RadarRange.KM_128.description == "128 km")
    }

    @Test
    fun radarRange_km256_values() {
        assert(RadarRange.KM_256.kilometers == 256)
        assert(RadarRange.KM_256.description == "256 km")
    }

    @Test
    fun radarRange_km512_values() {
        assert(RadarRange.KM_512.kilometers == 512)
        assert(RadarRange.KM_512.description == "512 km")
    }

    @Test
    fun radarRange_entries_hasFourValues() {
        assert(RadarRange.entries.size == 4) {
            "Expected 4 radar ranges, got ${RadarRange.entries.size}"
        }
    }

    // -- LocationPoint Tests --

    @Test
    fun locationPoint_creation() {
        val point = LocationPoint(-33.8688, 151.2093)
        assert(point.latitude == -33.8688) { "Wrong latitude" }
        assert(point.longitude == 151.2093) { "Wrong longitude" }
    }
}
