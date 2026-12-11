package app.pistelab.android.data.map

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.GZIPOutputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PmTilesClientTest {

    @Test
    fun `PmTilesHilbert matches official Protomaps PMTiles v3 golden spec vectors`() {
        assertEquals(0L, PmTilesHilbert.zxyToTileId(0, 0, 0))
        assertEquals(1L, PmTilesHilbert.zxyToTileId(1, 0, 0))
        assertEquals(2L, PmTilesHilbert.zxyToTileId(1, 0, 1))
        assertEquals(3L, PmTilesHilbert.zxyToTileId(1, 1, 1))
        assertEquals(4L, PmTilesHilbert.zxyToTileId(1, 1, 0))
        assertEquals(5L, PmTilesHilbert.zxyToTileId(2, 0, 0))
        // Official PMTiles v3 spec high-zoom golden test vector
        assertEquals(19_078_479L, PmTilesHilbert.zxyToTileId(12, 3423, 1763))
    }

    @Test
    fun `parseHeader decodes 127-byte PMTiles v3 header and rejects invalid magic or version`() {
        val validHeader = buildSyntheticHeaderBytes(
            rootDirOffset = 127L,
            rootDirLength = 64L,
            leafDirOffset = 512L,
            leafDirLength = 128L,
            tileDataOffset = 1024L,
            tileDataLength = 4096L,
            internalCompression = PmTilesCompression.GZIP,
            tileCompression = PmTilesCompression.GZIP,
            minZoom = 6,
            maxZoom = 15
        )
        val parsed = PmTilesBinaryParser.parseHeader(validHeader)
        assertEquals(3, parsed.specVersion)
        assertEquals(127L, parsed.rootDirectoryOffset)
        assertEquals(64L, parsed.rootDirectoryLength)
        assertEquals(512L, parsed.leafDirectoriesOffset)
        assertEquals(128L, parsed.leafDirectoriesLength)
        assertEquals(1024L, parsed.tileDataOffset)
        assertEquals(4096L, parsed.tileDataLength)
        assertTrue(parsed.clustered)
        assertEquals(PmTilesCompression.GZIP, parsed.internalCompression)
        assertEquals(PmTilesCompression.GZIP, parsed.tileCompression)
        assertEquals(PmTilesTileType.MVT, parsed.tileType)
        assertEquals(6, parsed.minZoom)
        assertEquals(15, parsed.maxZoom)
        assertEquals(19.50, parsed.minLon, 1e-5)
        assertEquals(48.90, parsed.minLat, 1e-5)
        assertEquals(19.65, parsed.maxLon, 1e-5)
        assertEquals(49.00, parsed.maxLat, 1e-5)

        val badMagic = validHeader.copyOf().also { it[0] = 'X'.code.toByte() }
        assertThrows(java.io.IOException::class.java) {
            PmTilesBinaryParser.parseHeader(badMagic)
        }

        val badVersion = validHeader.copyOf().also { it[7] = 2 }
        assertThrows(java.io.IOException::class.java) {
            PmTilesBinaryParser.parseHeader(badVersion)
        }
    }

    @Test
    fun `PmTilesClient streams root and leaf directories via HTTP Range, decompresses GZIP MVT, and hits disk cache`() {
        val tempCacheDir = Files.createTempDirectory("pistelab_pmtiles_test").toFile()
        try {
            val z = 12
            val x = 2270
            val y = 1405
            val targetTileId = PmTilesHilbert.zxyToTileId(z, x, y)
            val directTileId = PmTilesHilbert.zxyToTileId(10, 567, 351)

            val expectedLeafMvt = "MVT_CHOPOK_1A_PRETEKARSKA".toByteArray(Charsets.UTF_8)
            val expectedDirectMvt = "MVT_OVERVIEW_Z10".toByteArray(Charsets.UTF_8)
            val gzLeafMvt = gzip(expectedLeafMvt)
            val gzDirectMvt = gzip(expectedDirectMvt)

            // Leaf directory holds targetTileId at tileDataOffset + gzDirectMvt.size
            val leafDirCompressed = gzip(
                encodeDirectory(
                    listOf(
                        PmTilesDirectoryEntry(
                            tileId = targetTileId,
                            offset = gzDirectMvt.size.toLong(),
                            length = gzLeafMvt.size,
                            runLength = 2 // Also covers targetTileId + 1 via RLE
                        )
                    )
                )
            )

            // Root directory holds direct z10 entry + leaf pointer (runLength == 0) starting at targetTileId - 10
            val rootDirCompressed = gzip(
                encodeDirectory(
                    listOf(
                        PmTilesDirectoryEntry(
                            tileId = directTileId,
                            offset = 0L,
                            length = gzDirectMvt.size,
                            runLength = 1
                        ),
                        PmTilesDirectoryEntry(
                            tileId = targetTileId - 10L,
                            offset = 0L,
                            length = leafDirCompressed.size,
                            runLength = 0
                        )
                    )
                )
            )

            val rootOffset = 127L
            val leafOffset = rootOffset + rootDirCompressed.size.toLong()
            val tileDataOffset = leafOffset + leafDirCompressed.size.toLong()
            val tileDataBytes = gzDirectMvt + gzLeafMvt

            val headerBytes = buildSyntheticHeaderBytes(
                rootDirOffset = rootOffset,
                rootDirLength = rootDirCompressed.size.toLong(),
                leafDirOffset = leafOffset,
                leafDirLength = leafDirCompressed.size.toLong(),
                tileDataOffset = tileDataOffset,
                tileDataLength = tileDataBytes.size.toLong(),
                internalCompression = PmTilesCompression.GZIP,
                tileCompression = PmTilesCompression.GZIP,
                minZoom = 6,
                maxZoom = 15
            )

            val archiveBytes = ByteArrayOutputStream().apply {
                write(headerBytes)
                write(rootDirCompressed)
                write(leafDirCompressed)
                write(tileDataBytes)
            }.toByteArray()

            val rangeCalls = ArrayList<Pair<Long, Long>>()
            val fakeFetcher = object : PmTilesRangeFetcher {
                override fun fetchRange(url: String, startByte: Long, endByteInclusive: Long): ByteArray {
                    rangeCalls.add(startByte to endByteInclusive)
                    val safeStart = startByte.toInt().coerceAtLeast(0)
                    val safeEndExclusive = (endByteInclusive.toInt() + 1).coerceAtMost(archiveBytes.size)
                    return archiveBytes.copyOfRange(safeStart, safeEndExclusive)
                }
            }

            val client = PmTilesClient(
                archiveUrlProvider = { "https://tiles.pistelab.app/pistelab-ski.pmtiles" },
                rangeFetcher = fakeFetcher,
                cacheDirectory = tempCacheDir
            )

            // 1. Traverse root -> leaf -> tile
            val hit = client.getTile(z, x, y)
            assertTrue(hit is PmTilesTileResult.Hit)
            assertArrayEquals(expectedLeafMvt, (hit as PmTilesTileResult.Hit).mvtBytes)
            val callsAfterFirstHit = rangeCalls.size
            assertEquals(3, callsAfterFirstHit, "Expected init16k + leaf + tile range requests")

            // 2. Second request for the same tile is served 100% from disk/memory cache (0 network calls)
            val cachedHit = client.getTile(z, x, y)
            assertTrue(cachedHit is PmTilesTileResult.Hit)
            assertArrayEquals(expectedLeafMvt, (cachedHit as PmTilesTileResult.Hit).mvtBytes)
            assertEquals(callsAfterFirstHit, rangeCalls.size, "Cached tile must not trigger extra HTTP Range calls")

            // 3. Out-of-zoom tile returns Empty without network calls
            assertEquals(PmTilesTileResult.Empty, client.getTile(4, 1, 1))
            assertEquals(callsAfterFirstHit, rangeCalls.size)

            // 4. Verify PmTilesInterceptor serves 200 OK MVT on virtual host and 204 for missing tile
            val okHttp = OkHttpClient.Builder()
                .addInterceptor(PmTilesInterceptor { client })
                .build()

            okHttp.newCall(
                Request.Builder()
                    .url("https://pmtiles.local/ski/$z/$x/$y.pbf")
                    .build()
            ).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("application/x-protobuf", resp.header("Content-Type"))
                assertArrayEquals(expectedLeafMvt, resp.body!!.bytes())
            }

            okHttp.newCall(
                Request.Builder()
                    .url("https://pmtiles.local/ski/12/10/10.pbf")
                    .build()
            ).execute().use { resp ->
                assertEquals(204, resp.code)
            }
        } finally {
            tempCacheDir.deleteRecursively()
        }
    }

    private fun buildSyntheticHeaderBytes(
        rootDirOffset: Long,
        rootDirLength: Long,
        leafDirOffset: Long,
        leafDirLength: Long,
        tileDataOffset: Long,
        tileDataLength: Long,
        internalCompression: PmTilesCompression,
        tileCompression: PmTilesCompression,
        minZoom: Int,
        maxZoom: Int
    ): ByteArray {
        val bytes = ByteArray(PmTilesBinaryParser.HEADER_SIZE_BYTES)
        val magic = "PMTiles".toByteArray(Charsets.US_ASCII)
        System.arraycopy(magic, 0, bytes, 0, magic.size)
        bytes[7] = 3
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.putLong(8, rootDirOffset)
        buf.putLong(16, rootDirLength)
        buf.putLong(24, 0L)
        buf.putLong(32, 0L)
        buf.putLong(40, leafDirOffset)
        buf.putLong(48, leafDirLength)
        buf.putLong(56, tileDataOffset)
        buf.putLong(64, tileDataLength)
        buf.putLong(72, 2L)
        buf.putLong(80, 2L)
        buf.putLong(88, 2L)
        bytes[96] = 1
        bytes[97] = internalCompression.code.toByte()
        bytes[98] = tileCompression.code.toByte()
        bytes[99] = PmTilesTileType.MVT.code.toByte()
        bytes[100] = minZoom.toByte()
        bytes[101] = maxZoom.toByte()
        buf.putInt(102, (19.50 * 10_000_000).toInt())
        buf.putInt(106, (48.90 * 10_000_000).toInt())
        buf.putInt(110, (19.65 * 10_000_000).toInt())
        buf.putInt(114, (49.00 * 10_000_000).toInt())
        bytes[118] = 12
        buf.putInt(119, (19.59 * 10_000_000).toInt())
        buf.putInt(123, (48.95 * 10_000_000).toInt())
        return bytes
    }

    private fun encodeDirectory(entries: List<PmTilesDirectoryEntry>): ByteArray {
        val sorted = entries.sortedBy { it.tileId }
        val out = ByteArrayOutputStream()
        writeVarint(out, sorted.size.toLong())

        var prevId = 0L
        for (e in sorted) {
            writeVarint(out, e.tileId - prevId)
            prevId = e.tileId
        }
        for (e in sorted) {
            writeVarint(out, e.runLength.toLong())
        }
        for (e in sorted) {
            writeVarint(out, e.length.toLong())
        }
        for (i in sorted.indices) {
            val e = sorted[i]
            if (i > 0 && e.offset == sorted[i - 1].offset + sorted[i - 1].length.toLong()) {
                writeVarint(out, 0L)
            } else {
                writeVarint(out, e.offset + 1L)
            }
        }
        return out.toByteArray()
    }

    private fun writeVarint(out: ByteArrayOutputStream, value: Long) {
        var v = value
        while (v >= 0x80L) {
            out.write(((v and 0x7FL) or 0x80L).toInt())
            v = v ushr 7
        }
        out.write(v.toInt())
    }

    private fun gzip(raw: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(raw) }
        return bos.toByteArray()
    }
}
