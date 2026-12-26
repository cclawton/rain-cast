package com.rainapp.nowcast

/**
 * One radar frame decoded to BoM intensity levels: 0 is dry, 1..15 follow the legend colours.
 */
class RainGrid(val levels: ByteArray) {
    init {
        require(levels.size == SIZE * SIZE)
    }

    fun level(x: Int, y: Int): Int = levels[y * SIZE + x].toInt()
    fun rate(x: Int, y: Int): Float = RATE_MM_H[level(x, y)]

    companion object {
        const val SIZE = 512

        // The caption bars are burnt into the image, so nothing is known under them.
        const val TOP = 16
        const val BOTTOM = 494

        fun covers(x: Int, y: Int) = x in 0 until SIZE && y in TOP until BOTTOM

        /** Colours of the BoM rain rate legend, lightest first. */
        val PALETTE = intArrayOf(
            0xF5F5FF, 0xB4B4FF, 0x7878FF, 0x1414FF, 0x00D8C3,
            0x009690, 0x006666, 0xFFFF00, 0xFFC800, 0xFF9600,
            0xFF6400, 0xFF0000, 0xC80000, 0x780000, 0x280000,
        )

        /**
         * Representative mm/h for each level. BoM publishes these only as a rough guide
         * (level boundaries 0.2, 0.5, 1.5, 2.5, 4, 6, 10, 15, 20, 35, 50, 80, 120, 200, 360).
         */
        val RATE_MM_H = floatArrayOf(
            0f, 0.3f, 0.9f, 2f, 3.2f, 5f, 8f, 12f, 17f, 27f, 42f, 63f, 100f, 155f, 270f, 360f,
        )

        /** [argb] is SIZE*SIZE pixels. Anything that is not an exact legend colour is dry. */
        fun fromArgb(argb: IntArray): RainGrid {
            val levels = ByteArray(SIZE * SIZE)
            var lastColour = 0
            var lastLevel = 0
            for (y in TOP until BOTTOM) {
                for (x in 0 until SIZE) {
                    val c = argb[y * SIZE + x]
                    if (c ushr 24 < 128) continue
                    if (c != lastColour) {
                        lastColour = c
                        lastLevel = PALETTE.indexOf(c and 0xFFFFFF) + 1
                    }
                    levels[y * SIZE + x] = lastLevel.toByte()
                }
            }
            return RainGrid(levels)
        }
    }
}

class Frame(val epochSeconds: Long, val grid: RainGrid)
