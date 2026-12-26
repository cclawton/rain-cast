package com.rainapp.nowcast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

private val radar = Radar(71, "Test", -33.7, 151.2)
private const val T0 = 1_000_000_200L

/** A frame holding discs of rain, each given as x, y, radius, level. */
private fun frame(minute: Int, vararg discs: IntArray): Frame {
    val levels = ByteArray(512 * 512)
    for ((cx, cy, r, level) in discs) {
        for (y in cy - r..cy + r) for (x in cx - r..cx + r) {
            if (x in 0..511 && y in 0..511 && hypot((x - cx).toDouble(), (y - cy).toDouble()) <= r) {
                levels[y * 512 + x] = level.toByte()
            }
        }
    }
    return Frame(T0 + minute * 60L, RainGrid(levels))
}

/** A cluster drifting 3 px a minute east (90 km/h at 128 km), ending 90 px west of the radar. */
private fun approaching() = (-30..0 step 5).map { m ->
    val x = 166 + 3 * m
    frame(m, intArrayOf(x, 256, 14, 6), intArrayOf(x - 30, 230, 9, 4), intArrayOf(x - 10, 290, 7, 9))
}

private fun forecast(frames: List<Frame>, rangeKm: Int = 128) = Forecaster.forecast(
    frames, radar, rangeKm, radar.latitude, radar.longitude, frames.last().epochSeconds,
)

class ForecasterTest {
    @Test
    fun `recovers the speed and direction of drifting rain`() {
        val motion = forecast(approaching()).motion!!
        assertEquals(3.0, motion.vx, 0.25)
        assertEquals(0.0, motion.vy, 0.25)
        assertEquals(270.0, motion.fromDegrees(), 5.0)
        assertEquals(90.0, motion.speedKmH(128), 8.0)
    }

    @Test
    fun `times the arrival of rain heading for the user`() {
        val result = forecast(approaching())
        assertFalse(result.rainingNow)
        // The leading edge is 76 px away at 3 px a minute.
        assertEquals(25.0, result.startsInMinutes!!.toDouble(), 5.0)
        assertTrue(result.totalMm > 0)
        assertTrue(result.headline(), "rain in about" in result.headline())
    }

    @Test
    fun `radar delay counts as travel time`() {
        val frames = approaching()
        val late = Forecaster.forecast(
            frames, radar, 128, radar.latitude, radar.longitude, frames.last().epochSeconds + 600,
        )
        assertEquals(forecast(frames).startsInMinutes!! - 10.0, late.startsInMinutes!!.toDouble(), 5.0)
    }

    @Test
    fun `rain moving away is not forecast`() {
        val frames = (-30..0 step 5).map { frame(it, intArrayOf(360 + 3 * it, 256, 14, 6)) }
        val result = forecast(frames)
        assertNull(result.startsInMinutes)
        assertTrue(result.headline().startsWith("No rain expected"))
    }

    @Test
    fun `dry radar gives a dry forecast with no motion`() {
        val result = forecast((-30..0 step 5).map { frame(it) })
        assertNull(result.motion)
        assertEquals(0.0, result.totalMm, 0.0)
        assertEquals(Confidence.LOW, result.confidence)
    }

    @Test
    fun `reports when current rain will clear`() {
        val frames = (-30..0 step 5).map { frame(it, intArrayOf(256 + 2 * it, 256, 30, 5), intArrayOf(250 + 2 * it, 200, 12, 8)) }
        val result = forecast(frames)
        assertTrue(result.rainingNow)
        assertNotNull(result.stopsInMinutes)
    }

    @Test
    fun `flags rain that is growing quickly`() {
        val frames = (-30..0 step 5).map { frame(it, intArrayOf(280, 270, 40 + it, 6)) }
        assertTrue(forecast(frames).developing)
    }

    @Test
    fun `does not claim to know about rain from beyond the image`() {
        val frames = (-30..0 step 5).map { frame(it, intArrayOf(256 + 5 * it, 256, 20, 6), intArrayOf(200 + 5 * it, 300, 15, 6)) }
        assertTrue(forecast(frames, 64).steps.any { !it.covered })
    }

    @Test
    fun `decodes legend colours and ignores captions and other colours`() {
        val argb = IntArray(512 * 512)
        argb[100 * 512 + 100] = 0xFFF5F5FF.toInt()
        argb[100 * 512 + 101] = 0xFFFF0000.toInt()
        argb[100 * 512 + 102] = 0xFFC0C0C0.toInt()
        argb[5 * 512 + 100] = 0xFFFF0000.toInt()
        val grid = RainGrid.fromArgb(argb)
        assertEquals(1, grid.level(100, 100))
        assertEquals(12, grid.level(101, 100))
        assertEquals(0, grid.level(102, 100))
        assertEquals(0, grid.level(100, 5))
    }

    @Test
    fun `places are positioned relative to the radar`() {
        val (x, y) = radar.toPixel(radar.latitude + 64 / 111.2, radar.longitude, 128)
        assertEquals(256.0, x, 0.5)
        assertEquals(128.0, y, 0.5)
    }

    @Test
    fun `uses the BoM radar numbering`() {
        fun nearest(lat: Double, lon: Double) = radarsNear(lat, lon).first().id
        assertEquals(66, nearest(-27.47, 153.03)) // Brisbane
        assertEquals(64, nearest(-34.93, 138.60)) // Adelaide
        assertEquals(4, nearest(-32.93, 151.78)) // Newcastle
        assertEquals("IDR1063", radarsNear(-19.26, 146.82).first().productCode(128))
    }

    @Test
    fun `reads frame names from listings and pages`() {
        val text = """theImageNames[0] = "/radar/IDR713.T.202612260019.png";
            IDR713.T.202612260014.png IDR714.T.202612260014.png"""
        val names = FrameName.findAll(text, "IDR713")
        assertEquals(2, names.size)
        assertEquals("IDR713.T.202612260014.png", names.first().fileName)
        assertEquals(300, names[1].epochSeconds - names[0].epochSeconds)
    }
}
