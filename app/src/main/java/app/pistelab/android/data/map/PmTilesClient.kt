package app.pistelab.android.data.map

import app.pistelab.android.domain.model.PisteLabConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.LinkedHashMap
import java.util.zip.GZIPInputStream
import okhttp3.OkHttpClient
import okhttp3.Request

enum class PmTilesCompression(val code: Int) {
    UNKNOWN(0),
    NONE(1),
    GZIP(2),
    BROTLI(3),
    ZSTD(4);

    companion object {
        fun fromCode(code: Int): PmTilesCompression =
            entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

enum class PmTilesTileType(val code: Int) {
    UNKNOWN(0),
    MVT(1),
    PNG(2),
    JPEG(3),
    WEBP(4),
    AVIF(5),
    MLT(6);

    companion object {
        fun fromCode(code: Int): PmTilesTileType =
            entries.firstOrNull { it.code == code } ?: UNKNOWN
    }
}

data class PmTilesHeader(
    val specVersion: Int,
    val rootDirectoryOffset: Long,
    val rootDirectoryLength: Long,
    val metadataOffset: Long,
    val metadataLength: Long,
    val leafDirectoriesOffset: Long,
    val leafDirectoriesLength: Long,
    val tileDataOffset: Long,
    val tileDataLength: Long,
    val addressedTilesCount: Long,
    val tileEntriesCount: Long,
    val tileContentsCount: Long,
    val clustered: Boolean,
    val internalCompression: PmTilesCompression,
    val tileCompression: PmTilesCompression,
    val tileType: PmTilesTileType,
    val minZoom: Int,
    val maxZoom: Int,
    val minLon: Double,
    val minLat: Double,
    val maxLon: Double,
    val maxLat: Double,
    val centerZoom: Int,
    val centerLon: Double,
    val centerLat: Double
)

data class PmTilesDirectoryEntry(
    val tileId: Long,
    val offset: Long,
    val length: Int,
    val runLength: Int
)

/**
 * Pure Hilbert-curve pyramid tile indexing per the official Protomaps PMTiles v3 specification.
 */
object PmTilesHilbert {

    // Cumulative number of tiles in zoom levels 0..(z-1): (4^z - 1) / 3
    private val ZOOM_BASE_OFFSETS: LongArray = LongArray(27).also { arr ->
        var acc = 0L
        var levelCount = 1L
        for (z in 0..26) {
            arr[z] = acc
            acc += levelCount
            levelCount *= 4L
        }
    }

    fun zxyToTileId(z: Int, x: Int, y: Int): Long {
        require(z in 0..26) { "Zoom level $z out of PMTiles v3 bounds (0..26)" }
        val maxCoord = 1 shl z
        require(x in 0 until maxCoord && y in 0 until maxCoord) {
            "Tile ($z/$x/$y) out of range for zoom $z"
        }
        if (z == 0) return 0L

        var tx = x.toLong()
        var ty = y.toLong()
        var d = 0L
        var s = (1L shl (z - 1))
        while (s > 0L) {
            val rx = if ((tx and s) > 0L) 1L else 0L
            val ry = if ((ty and s) > 0L) 1L else 0L
            d += s * s * ((3L * rx) xor ry)
            if (ry == 0L) {
                if (rx == 1L) {
                    tx = (maxCoord.toLong() - 1L) - tx
                    ty = (maxCoord.toLong() - 1L) - ty
                }
                val tmp = tx
                tx = ty
                ty = tmp
            }
            s = s ushr 1
        }
        return ZOOM_BASE_OFFSETS[z] + d
    }
}

/**
 * Parses the fixed 127-byte PMTiles v3 header and column-oriented varint/delta directories.
 */
object PmTilesBinaryParser {

    const val HEADER_SIZE_BYTES = 127
    const val INITIAL_ROOT_FETCH_BYTES = 16_384
    private val MAGIC_BYTES = "PMTiles".toByteArray(Charsets.US_ASCII)

    fun parseHeader(bytes: ByteArray): PmTilesHeader {
        if (bytes.size < HEADER_SIZE_BYTES) {
            throw IOException("PMTiles header truncated (${bytes.size} < $HEADER_SIZE_BYTES bytes)")
        }
        for (i in MAGIC_BYTES.indices) {
            if (bytes[i] != MAGIC_BYTES[i]) {
                throw IOException("Invalid PMTiles magic header")
            }
        }
        val version = bytes[7].toInt() and 0xFF
        if (version != 3) {
            throw IOException("Unsupported PMTiles version: $version (expected 3)")
        }

        val buf = ByteBuffer.wrap(bytes, 0, HEADER_SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        return PmTilesHeader(
            specVersion = version,
            rootDirectoryOffset = buf.getLong(8),
            rootDirectoryLength = buf.getLong(16),
            metadataOffset = buf.getLong(24),
            metadataLength = buf.getLong(32),
            leafDirectoriesOffset = buf.getLong(40),
            leafDirectoriesLength = buf.getLong(48),
            tileDataOffset = buf.getLong(56),
            tileDataLength = buf.getLong(64),
            addressedTilesCount = buf.getLong(72),
            tileEntriesCount = buf.getLong(80),
            tileContentsCount = buf.getLong(88),
            clustered = (bytes[96].toInt() and 0xFF) == 1,
            internalCompression = PmTilesCompression.fromCode(bytes[97].toInt() and 0xFF),
            tileCompression = PmTilesCompression.fromCode(bytes[98].toInt() and 0xFF),
            tileType = PmTilesTileType.fromCode(bytes[99].toInt() and 0xFF),
            minZoom = bytes[100].toInt() and 0xFF,
            maxZoom = bytes[101].toInt() and 0xFF,
            minLon = buf.getInt(102) / 10_000_000.0,
            minLat = buf.getInt(106) / 10_000_000.0,
            maxLon = buf.getInt(110) / 10_000_000.0,
            maxLat = buf.getInt(114) / 10_000_000.0,
            centerZoom = bytes[118].toInt() and 0xFF,
            centerLon = buf.getInt(119) / 10_000_000.0,
            centerLat = buf.getInt(123) / 10_000_000.0
        )
    }

    fun decodeDirectory(
        rawBytes: ByteArray,
        compression: PmTilesCompression
    ): List<PmTilesDirectoryEntry> {
        val uncompressed = decompressBytes(rawBytes, compression)
        val cursor = VarintCursor(uncompressed)
        val numEntriesLong = cursor.readVarint()
        if (numEntriesLong <= 0L) return emptyList()
        if (numEntriesLong > 2_000_000L) {
            throw IOException("Unreasonable PMTiles directory entry count: $numEntriesLong")
        }
        val n = numEntriesLong.toInt()

        val tileIds = LongArray(n)
        val runLengths = IntArray(n)
        val lengths = IntArray(n)
        val offsets = LongArray(n)

        var lastTileId = 0L
        for (i in 0 until n) {
            lastTileId += cursor.readVarint()
            tileIds[i] = lastTileId
        }
        for (i in 0 until n) {
            runLengths[i] = cursor.readVarint().toInt()
        }
        for (i in 0 until n) {
            lengths[i] = cursor.readVarint().toInt()
        }
        for (i in 0 until n) {
            val rawOffset = cursor.readVarint()
            if (rawOffset == 0L && i > 0) {
                offsets[i] = offsets[i - 1] + lengths[i - 1].toLong()
            } else {
                offsets[i] = rawOffset - 1L
            }
        }

        val entries = ArrayList<PmTilesDirectoryEntry>(n)
        for (i in 0 until n) {
            entries.add(
                PmTilesDirectoryEntry(
                    tileId = tileIds[i],
                    offset = offsets[i],
                    length = lengths[i],
                    runLength = runLengths[i]
                )
            )
        }
        return entries
    }

    fun decompressBytes(rawBytes: ByteArray, compression: PmTilesCompression): ByteArray {
        return when (compression) {
            PmTilesCompression.NONE -> rawBytes
            PmTilesCompression.GZIP -> {
                GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() }
            }
            else -> throw IOException("Unsupported PMTiles compression: $compression")
        }
    }

    /**
     * Binary search for [targetTileId] inside a sorted PMTiles directory.
     * Returns either:
     * - a direct tile hit (`runLength > 0` and `targetTileId in tileId until (tileId + runLength)`), or
     * - the enclosing leaf directory entry (`runLength == 0` with greatest `tileId <= targetTileId`), or
     * - `null` if the tile does not exist in this archive.
     */
    fun findEntry(
        entries: List<PmTilesDirectoryEntry>,
        targetTileId: Long
    ): PmTilesDirectoryEntry? {
        if (entries.isEmpty()) return null
        var low = 0
        var high = entries.lastIndex
        var candidateIdx = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            val midTileId = entries[mid].tileId
            if (midTileId <= targetTileId) {
                candidateIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (candidateIdx < 0) return null
        val candidate = entries[candidateIdx]
        if (candidate.runLength == 0) {
            return candidate
        }
        if (targetTileId < candidate.tileId + candidate.runLength.toLong()) {
            return candidate
        }

        // Entries are sorted by tileId; because candidate has runLength > 0 and targetTileId falls
        // past its run (and before the next entry), the tile is definitively absent in this gap.
        return null
    }

    private class VarintCursor(private val data: ByteArray) {
        private var pos: Int = 0

        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (shift < 64) {
                if (pos >= data.size) {
                    throw IOException("Unexpected EOF while reading PMTiles varint")
                }
                val b = data[pos++].toLong() and 0xFFL
                result = result or ((b and 0x7FL) shl shift)
                if ((b and 0x80L) == 0L) {
                    return result
                }
                shift += 7
            }
            throw IOException("Malformed PMTiles varint (> 64 bits)")
        }
    }
}

interface PmTilesRangeFetcher {
    fun fetchRange(url: String, startByte: Long, endByteInclusive: Long): ByteArray
}

class OkHttpPmTilesRangeFetcher(
    private val httpClient: OkHttpClient
) : PmTilesRangeFetcher {

    override fun fetchRange(url: String, startByte: Long, endByteInclusive: Long): ByteArray {
        val request = Request.Builder()
            .url(url)
            .header("Range", "bytes=$startByte-$endByteInclusive")
            .header("User-Agent", PisteLabConfig.HTTP_USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.code != 206 && response.code != 200) {
                throw IOException("PMTiles HTTP ${response.code} for Range bytes=$startByte-$endByteInclusive")
            }
            val bodyBytes = response.body?.bytes()
                ?: throw IOException("Empty PMTiles range response body")

            // If a server ignored Range and returned 200 OK with full payload, slice requested window safely
            if (response.code == 200) {
                if (startByte < 0L || startByte > Int.MAX_VALUE.toLong() || startByte >= bodyBytes.size.toLong()) {
                    throw IOException(
                        "PMTiles 200 OK body (${bodyBytes.size} bytes) cannot satisfy Range bytes=$startByte-$endByteInclusive"
                    )
                }
                val startIdx = startByte.toInt()
                val expectedLenLong = (endByteInclusive - startByte + 1L).coerceAtLeast(0L)
                val safeEnd = minOf(bodyBytes.size.toLong(), startByte + expectedLenLong).toInt()
                return bodyBytes.copyOfRange(startIdx, safeEnd)
            }
            return bodyBytes
        }
    }
}

sealed interface PmTilesTileResult {
    data class Hit(val mvtBytes: ByteArray) : PmTilesTileResult
    data object Empty : PmTilesTileResult
}

/**
 * Thread-safe PMTiles v3 reader backed by HTTP `Range` requests, an in-memory directory cache, and
 * a bounded local disk LRU cache (default 64 MB) so MapLibre Native streams vector ski tiles on
 * demand without bulk downloading.
 */
class PmTilesClient(
    private val archiveUrlProvider: () -> String,
    private val rangeFetcher: PmTilesRangeFetcher,
    private val cacheDirectory: File,
    private val maxDiskCacheBytes: Long = DEFAULT_DISK_CACHE_MAX_BYTES
) {

    private data class ArchiveMetadataContext(
        val url: String,
        val header: PmTilesHeader,
        val rootEntries: List<PmTilesDirectoryEntry>
    )

    private val lock = Any()
    private var cachedArchiveContext: ArchiveMetadataContext? = null

    private val leafDirectoryCache = object : LinkedHashMap<String, List<PmTilesDirectoryEntry>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<PmTilesDirectoryEntry>>?): Boolean =
            size > MAX_CACHED_LEAF_DIRECTORIES
    }

    fun getTile(z: Int, x: Int, y: Int): PmTilesTileResult {
        val archiveUrl = archiveUrlProvider().trim()
        if (archiveUrl.isEmpty() || z !in 0..26) return PmTilesTileResult.Empty

        val ctx = resolveArchiveContext(archiveUrl)
        if (z < ctx.header.minZoom || z > ctx.header.maxZoom) {
            return PmTilesTileResult.Empty
        }

        val targetTileId = PmTilesHilbert.zxyToTileId(z, x, y)
        var currentEntries = ctx.rootEntries

        for (depth in 0..MAX_DIRECTORY_DEPTH) {
            val match = PmTilesBinaryParser.findEntry(currentEntries, targetTileId)
                ?: return PmTilesTileResult.Empty

            if (match.runLength > 0) {
                val absStart = ctx.header.tileDataOffset + match.offset
                val absEnd = absStart + match.length.toLong() - 1L
                val rawTileBytes = readCachedOrFetchRange(
                    archiveUrl = archiveUrl,
                    cacheKind = "tile",
                    startByte = absStart,
                    endByteInclusive = absEnd
                )
                val uncompressedMvt = PmTilesBinaryParser.decompressBytes(
                    rawBytes = rawTileBytes,
                    compression = ctx.header.tileCompression
                )
                return if (uncompressedMvt.isEmpty()) {
                    PmTilesTileResult.Empty
                } else {
                    PmTilesTileResult.Hit(uncompressedMvt)
                }
            }

            // Leaf directory traversal (runLength == 0)
            if (depth == MAX_DIRECTORY_DEPTH || ctx.header.leafDirectoriesLength <= 0L) {
                return PmTilesTileResult.Empty
            }
            val leafStart = ctx.header.leafDirectoriesOffset + match.offset
            val leafEnd = leafStart + match.length.toLong() - 1L
            currentEntries = resolveLeafDirectory(
                archiveUrl = archiveUrl,
                compression = ctx.header.internalCompression,
                startByte = leafStart,
                endByteInclusive = leafEnd
            )
        }

        return PmTilesTileResult.Empty
    }

    private fun resolveArchiveContext(archiveUrl: String): ArchiveMetadataContext {
        synchronized(lock) {
            val existing = cachedArchiveContext
            if (existing != null && existing.url == archiveUrl) {
                return existing
            }
        }

        val initialChunk = readCachedOrFetchRange(
            archiveUrl = archiveUrl,
            cacheKind = "init16k",
            startByte = 0L,
            endByteInclusive = (PmTilesBinaryParser.INITIAL_ROOT_FETCH_BYTES - 1).toLong()
        )
        val header = PmTilesBinaryParser.parseHeader(initialChunk)
        val rootStart = header.rootDirectoryOffset.toInt()
        val rootLen = header.rootDirectoryLength.toInt()

        val rootBytes = if (rootStart >= 0 && rootLen > 0 && rootStart + rootLen <= initialChunk.size) {
            initialChunk.copyOfRange(rootStart, rootStart + rootLen)
        } else {
            val absEnd = header.rootDirectoryOffset + header.rootDirectoryLength - 1L
            readCachedOrFetchRange(
                archiveUrl = archiveUrl,
                cacheKind = "root",
                startByte = header.rootDirectoryOffset,
                endByteInclusive = absEnd
            )
        }

        val rootEntries = PmTilesBinaryParser.decodeDirectory(
            rawBytes = rootBytes,
            compression = header.internalCompression
        )
        val built = ArchiveMetadataContext(
            url = archiveUrl,
            header = header,
            rootEntries = rootEntries
        )

        synchronized(lock) {
            cachedArchiveContext = built
        }
        return built
    }

    private fun resolveLeafDirectory(
        archiveUrl: String,
        compression: PmTilesCompression,
        startByte: Long,
        endByteInclusive: Long
    ): List<PmTilesDirectoryEntry> {
        val memKey = "$archiveUrl|$startByte-$endByteInclusive"
        synchronized(lock) {
            leafDirectoryCache[memKey]?.let { return it }
        }

        val rawLeaf = readCachedOrFetchRange(
            archiveUrl = archiveUrl,
            cacheKind = "leaf",
            startByte = startByte,
            endByteInclusive = endByteInclusive
        )
        val decoded = PmTilesBinaryParser.decodeDirectory(rawLeaf, compression)
        synchronized(lock) {
            leafDirectoryCache[memKey] = decoded
        }
        return decoded
    }

    private fun readCachedOrFetchRange(
        archiveUrl: String,
        cacheKind: String,
        startByte: Long,
        endByteInclusive: Long
    ): ByteArray {
        val cacheKey = sha256Hex("$archiveUrl|$cacheKind|$startByte-$endByteInclusive")
        val targetFile = File(cacheDirectory, "$cacheKey.bin")

        synchronized(lock) {
            if (targetFile.isFile && targetFile.length() > 0L) {
                runCatching {
                    targetFile.setLastModified(System.currentTimeMillis())
                    return targetFile.readBytes()
                }
            }
        }

        val fetched = rangeFetcher.fetchRange(
            url = archiveUrl,
            startByte = startByte,
            endByteInclusive = endByteInclusive
        )

        synchronized(lock) {
            runCatching {
                if (!cacheDirectory.exists()) {
                    cacheDirectory.mkdirs()
                }
                val tmpFile = File(cacheDirectory, "$cacheKey.tmp")
                tmpFile.writeBytes(fetched)
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                tmpFile.renameTo(targetFile)
                evictDiskLruIfNeededLocked()
            }
        }
        return fetched
    }

    private fun evictDiskLruIfNeededLocked() {
        val files = cacheDirectory.listFiles()?.filter { it.isFile } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= maxDiskCacheBytes) return

        val oldestFirst = files.sortedBy { it.lastModified() }
        for (file in oldestFirst) {
            if (totalBytes <= maxDiskCacheBytes) break
            val len = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                totalBytes -= len
            }
        }
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    companion object {
        const val DEFAULT_DISK_CACHE_MAX_BYTES: Long = 64L * 1024L * 1024L
        private const val MAX_CACHED_LEAF_DIRECTORIES = 48
        private const val MAX_DIRECTORY_DEPTH = 3
    }
}
