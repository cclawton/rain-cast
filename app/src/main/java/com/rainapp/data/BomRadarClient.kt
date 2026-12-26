package com.rainapp.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.rainapp.nowcast.Frame
import com.rainapp.nowcast.FrameName
import com.rainapp.nowcast.Radar
import com.rainapp.nowcast.RainGrid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private const val FTP_HOST = "ftp.bom.gov.au"
private const val FTP_DIR = "/anon/gen/radar"
private const val WEB = "https://reg.bom.gov.au"
private const val FRAMES_WANTED = 14
private const val TIMEOUT_MS = 15_000

class RadarImage(val frame: Frame, val bitmap: Bitmap)

/** Map layers drawn under and over the rain; any of them may be missing. */
class RadarLayers(val background: Bitmap?, val locations: Bitmap?)

/**
 * Reads radar images from BoM.
 *
 * Anonymous FTP is used first: it is BoM's published free data service and keeps about
 * 100 minutes of frames. The website keeps only about 35 minutes, and is the fallback for
 * networks that block FTP.
 */
class BomRadarClient(context: Context) {
    private val cache = File(context.cacheDir, "radar").apply { mkdirs() }

    /** Recent frames, oldest first. */
    suspend fun frames(radar: Radar, rangeKm: Int): List<RadarImage> = withContext(Dispatchers.IO) {
        prune()
        val code = radar.productCode(rangeKm)
        val viaFtp = runCatching { fromFtp(code) }
        viaFtp.getOrNull()?.takeIf { it.isNotEmpty() } ?: fromWeb(code)
    }

    suspend fun layers(radar: Radar, rangeKm: Int): RadarLayers = coroutineScope {
        val code = radar.productCode(rangeKm)
        val (background, locations) = listOf("background", "locations").map { layer ->
            async(Dispatchers.IO) {
                runCatching {
                    val name = "$code.$layer.png"
                    decode(cached(name) { get("$WEB/products/radar_transparencies/$name") })
                }.getOrNull()
            }
        }.awaitAll()
        RadarLayers(background, locations)
    }

    private fun fromFtp(code: String): List<RadarImage> {
        val ftp = FTPClient()
        ftp.connectTimeout = TIMEOUT_MS
        ftp.defaultTimeout = TIMEOUT_MS
        try {
            ftp.connect(FTP_HOST)
            ftp.soTimeout = TIMEOUT_MS
            ftp.setDataTimeout(java.time.Duration.ofMillis(TIMEOUT_MS.toLong()))
            if (!ftp.login("anonymous", "guest")) throw IOException("BoM FTP refused the login")
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
            val listing = ftp.listNames("$FTP_DIR/$code.T.*") ?: return emptyList()
            return FrameName.findAll(listing.joinToString("\n"), code)
                .takeLast(FRAMES_WANTED)
                .mapNotNull { name ->
                    runCatching {
                        image(name, cached(name.fileName) {
                            val out = ByteArrayOutputStream()
                            if (!ftp.retrieveFile("$FTP_DIR/${name.fileName}", out)) {
                                throw IOException("Missing ${name.fileName}")
                            }
                            out.toByteArray()
                        })
                    }.getOrNull()
                }
        } finally {
            runCatching { ftp.disconnect() }
        }
    }

    private fun fromWeb(code: String): List<RadarImage> {
        val page = String(get("$WEB/products/$code.loop.shtml"))
        return FrameName.findAll(page, code).mapNotNull { name ->
            runCatching {
                image(name, cached(name.fileName) { get("$WEB/radar/${name.fileName}") })
            }.getOrNull()
        }
    }

    private fun image(name: FrameName, bytes: ByteArray): RadarImage {
        val bitmap = decode(bytes)
        if (bitmap.width != RainGrid.SIZE || bitmap.height != RainGrid.SIZE) {
            throw IOException("Unexpected image size in ${name.fileName}")
        }
        val pixels = IntArray(RainGrid.SIZE * RainGrid.SIZE)
        bitmap.getPixels(pixels, 0, RainGrid.SIZE, 0, 0, RainGrid.SIZE, RainGrid.SIZE)
        return RadarImage(Frame(name.epochSeconds, RainGrid.fromArgb(pixels)), bitmap)
    }

    private fun decode(bytes: ByteArray): Bitmap =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Not an image")

    private fun cached(name: String, download: () -> ByteArray): ByteArray {
        val file = File(cache, name)
        if (file.exists()) return file.readBytes()
        val bytes = download()
        decode(bytes) // never keep a truncated or error response
        // A cancelled refresh may still be running, so publish the file in one step.
        val partial = File.createTempFile(name, ".part", cache)
        partial.writeBytes(bytes)
        if (!partial.renameTo(file)) partial.delete()
        return bytes
    }

    private fun prune() {
        val cutoff = System.currentTimeMillis() - 3 * 60 * 60 * 1000
        cache.listFiles()?.filter { ".T." in it.name && it.lastModified() < cutoff }?.forEach { it.delete() }
    }

    private fun get(url: String): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.setRequestProperty("User-Agent", "RainCast/2.0 Android")
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode} from BoM")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }
}
