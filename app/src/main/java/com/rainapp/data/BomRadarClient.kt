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
import java.util.concurrent.ConcurrentLinkedQueue

private const val FTP_HOST = "ftp.bom.gov.au"
private const val FTP_DIR = "/anon/gen/radar"
private const val WEB = "https://reg.bom.gov.au"
private const val FRAMES_WANTED = 14
private const val TIMEOUT_MS = 15_000
private const val CONNECT_TIMEOUT_MS = 6_000
private const val FTP_CONNECTIONS = 4
/** Enough decoded frames for the current radar plus a few from the last one looked at. */
private const val FRAMES_IN_MEMORY = 20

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

    /** Decoded frames by file name, so a refresh only decodes what is new. */
    private val decoded = object : LinkedHashMap<String, RadarImage>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, RadarImage>) = size > FRAMES_IN_MEMORY
    }

    /** Frames already on this device, oldest first, without touching the network. */
    suspend fun savedFrames(radar: Radar, rangeKm: Int): List<RadarImage> = withContext(Dispatchers.IO) {
        val code = radar.productCode(rangeKm)
        FrameName.findAll(cache.list().orEmpty().joinToString("\n"), code)
            .takeLast(FRAMES_WANTED)
            .mapNotNull { name -> runCatching { image(name) { error("Not saved") } }.getOrNull() }
    }

    /** Map layers already on this device. */
    suspend fun savedLayers(radar: Radar, rangeKm: Int): RadarLayers = withContext(Dispatchers.IO) {
        val (background, locations) = listOf("background", "locations").map { layer ->
            runCatching {
                decode(File(cache, "${radar.productCode(rangeKm)}.$layer.png").readBytes())
            }.getOrNull()
        }
        RadarLayers(background, locations)
    }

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

    private suspend fun fromFtp(code: String): List<RadarImage> = coroutineScope {
        val ftp = connect()
        try {
            val listing = ftp.listNames("$FTP_DIR/$code.T.*") ?: return@coroutineScope emptyList()
            val names = FrameName.findAll(listing.joinToString("\n"), code).takeLast(FRAMES_WANTED)

            // A first load fetches every frame, so share them between a few connections.
            val missing = ConcurrentLinkedQueue(names.filter { !File(cache, it.fileName).exists() })
            val helpers = (minOf(FTP_CONNECTIONS, missing.size) - 1).coerceAtLeast(0)
            val extra = List(helpers) {
                async(Dispatchers.IO) {
                    // Best effort: whatever a helper misses is fetched below.
                    runCatching {
                        val helper = connect()
                        try {
                            while (true) {
                                val name = missing.poll() ?: break
                                runCatching { image(name) { retrieve(helper, name) } }
                            }
                        } finally {
                            runCatching { helper.disconnect() }
                        }
                    }
                }
            }
            while (true) {
                val name = missing.poll() ?: break
                runCatching { image(name) { retrieve(ftp, name) } }
            }
            extra.awaitAll()
            names.mapNotNull { name -> runCatching { image(name) { retrieve(ftp, name) } }.getOrNull() }
        } finally {
            runCatching { ftp.disconnect() }
        }
    }

    private fun connect(): FTPClient {
        val ftp = FTPClient()
        ftp.connectTimeout = CONNECT_TIMEOUT_MS
        ftp.defaultTimeout = TIMEOUT_MS
        try {
            ftp.connect(FTP_HOST)
            ftp.soTimeout = TIMEOUT_MS
            ftp.setDataTimeout(java.time.Duration.ofMillis(TIMEOUT_MS.toLong()))
            if (!ftp.login("anonymous", "guest")) throw IOException("BoM FTP refused the login")
            ftp.enterLocalPassiveMode()
            ftp.setFileType(FTP.BINARY_FILE_TYPE)
        } catch (e: Exception) {
            runCatching { ftp.disconnect() }
            throw e
        }
        return ftp
    }

    private fun retrieve(ftp: FTPClient, name: FrameName): ByteArray {
        val out = ByteArrayOutputStream()
        if (!ftp.retrieveFile("$FTP_DIR/${name.fileName}", out)) throw IOException("Missing ${name.fileName}")
        return out.toByteArray()
    }

    private suspend fun fromWeb(code: String): List<RadarImage> = coroutineScope {
        val page = String(get("$WEB/products/$code.loop.shtml"))
        FrameName.findAll(page, code).map { name ->
            async(Dispatchers.IO) {
                runCatching { image(name) { get("$WEB/radar/${name.fileName}") } }.getOrNull()
            }
        }.awaitAll().filterNotNull()
    }

    private fun image(name: FrameName, download: () -> ByteArray): RadarImage {
        synchronized(decoded) { decoded[name.fileName] }?.let { return it }
        val bitmap = decode(cached(name.fileName, download))
        if (bitmap.width != RainGrid.SIZE || bitmap.height != RainGrid.SIZE) {
            throw IOException("Unexpected image size in ${name.fileName}")
        }
        val pixels = IntArray(RainGrid.SIZE * RainGrid.SIZE)
        bitmap.getPixels(pixels, 0, RainGrid.SIZE, 0, 0, RainGrid.SIZE, RainGrid.SIZE)
        return RadarImage(Frame(name.epochSeconds, RainGrid.fromArgb(pixels)), bitmap)
            .also { synchronized(decoded) { decoded[name.fileName] = it } }
    }

    private fun decode(bytes: ByteArray): Bitmap =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Not an image")

    private fun cached(name: String, download: () -> ByteArray): ByteArray {
        val file = File(cache, name)
        if (file.exists()) return file.readBytes()
        val bytes = download()
        decode(bytes) // never keep a truncated or error response
        cache.mkdirs() // Android can clear the cache while the app is running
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
