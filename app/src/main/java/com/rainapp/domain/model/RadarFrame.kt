package com.rainapp.domain.model

import android.graphics.Bitmap
import java.time.Instant

/**
 * Represents a single radar image frame with its timestamp.
 *
 * @param productCode The BOM product code (e.g., "IDR713")
 * @param timestamp When the radar image was captured
 * @param imagePath Local file path to the cached image
 * @param bitmap The decoded bitmap (may be null if not loaded)
 */
data class RadarFrame(
    val productCode: String,
    val timestamp: Instant,
    val imagePath: String,
    val bitmap: Bitmap? = null
) {
    val fileName: String get() = "${productCode}.T.${formatTimestamp()}.png"

    private fun formatTimestamp(): String {
        // BOM uses format like "202312071234" (YYYYMMDDHHmm)
        val instant = timestamp
        return java.time.ZonedDateTime.ofInstant(instant, java.time.ZoneId.of("UTC"))
            .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmm"))
    }
}

/**
 * Collection of radar frames for animation and analysis.
 */
data class RadarSequence(
    val station: RadarStation,
    val range: RadarRange,
    val frames: List<RadarFrame>,
    val backgroundImage: Bitmap? = null,
    val locationsOverlay: Bitmap? = null,
    val topographyOverlay: Bitmap? = null
) {
    val latestFrame: RadarFrame? get() = frames.maxByOrNull { it.timestamp }
    val oldestFrame: RadarFrame? get() = frames.minByOrNull { it.timestamp }

    val frameCount: Int get() = frames.size

    val durationMinutes: Long get() {
        val oldest = oldestFrame?.timestamp ?: return 0
        val latest = latestFrame?.timestamp ?: return 0
        return java.time.Duration.between(oldest, latest).toMinutes()
    }
}

/**
 * Pixel data extracted from a radar frame for analysis.
 */
data class RadarPixelData(
    val frame: RadarFrame,
    val width: Int,
    val height: Int,
    val intensityGrid: Array<IntArray>  // 2D array of intensity values (0-15)
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as RadarPixelData

        if (frame != other.frame) return false
        if (width != other.width) return false
        if (height != other.height) return false
        if (!intensityGrid.contentDeepEquals(other.intensityGrid)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = frame.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + intensityGrid.contentDeepHashCode()
        return result
    }
}
