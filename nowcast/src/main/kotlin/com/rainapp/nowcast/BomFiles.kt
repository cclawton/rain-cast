package com.rainapp.nowcast

import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** A radar frame file such as IDR713.T.202612260014.png; the stamp is UTC. */
data class FrameName(val fileName: String, val epochSeconds: Long) {
    companion object {
        private val PATTERN = Regex("""(IDR\d{3,4})\.T\.(\d{12})\.png""")
        private val STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmm")

        /** All frame names of [productCode] found in [text], oldest first. */
        fun findAll(text: String, productCode: String): List<FrameName> =
            PATTERN.findAll(text)
                .filter { it.groupValues[1] == productCode }
                .map {
                    val time = LocalDateTime.parse(it.groupValues[2], STAMP)
                    FrameName(it.value, time.toEpochSecond(ZoneOffset.UTC))
                }
                .distinct()
                .sortedBy { it.epochSeconds }
                .toList()
    }
}
