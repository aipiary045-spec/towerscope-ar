package com.towerscope.ar.data

import com.towerscope.ar.util.GeoUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Deflater
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.exp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanopyTilesTest {

    // ---- geometry against the real tiles (values produced by the Python proof) ----

    @Test
    fun quadkeyMatchesRealTileNames() {
        assertEquals("021221131", CanopyGrid.quadkey(47.86, -123.93)) // Hoh rainforest, WA
        assertEquals("023131001", CanopyGrid.quadkey(31.5, -94.8)) // east Texas pines
        assertEquals("023112112", CanopyGrid.quadkey(35.9, -96.87))
        assertEquals("021230032", CanopyGrid.quadkey(47.5, -121.8))
    }

    @Test
    fun pixelMappingRoundTripsInsideOnePixel() {
        // Hoh tile georef, as published in the tile's PixelScale/Tiepoint tags.
        val header = parseHeader(
            buildTile(
                4, 4, List(4) { ByteArray(4) },
                scale = 1.1943285669558747,
                tieX = -13854058.50,
                tieY = 6105178.32
            )
        )!!
        for ((lat, lon) in listOf(47.86 to -123.93, 47.85 to -123.90, 31.5 to -94.8)) {
            val row = header.rowFor(lat)
            val col = header.columnFor(lon)
            val centreX = header.tiepointX + (col + 0.5) * header.pixelScaleX
            val centreY = header.tiepointY - (row + 0.5) * header.pixelScaleX
            assertTrue(abs(centreX - CanopyGrid.mercatorX(lon)) <= header.pixelScaleX)
            assertTrue(abs(centreY - CanopyGrid.mercatorY(lat)) <= header.pixelScaleX)
        }
    }

    // ---- header parsing ----

    @Test
    fun parsesBigTiffHeader() {
        val header = parseHeader(buildTile(4, 3, List(3) { ByteArray(4) }))!!
        assertEquals(4, header.width)
        assertEquals(3, header.height)
        assertEquals(1, header.rowsPerStrip)
        assertEquals(CanopyTileHeader.COMPRESSION_DEFLATE, header.compression)
        assertEquals(CanopyTileHeader.PREDICTOR_HORIZONTAL, header.predictor)
    }

    @Test
    fun rejectsClassicTiff() {
        val classic = buildTile(4, 3, List(3) { ByteArray(4) }, magic = 42)
        assertNull(parseHeaderOrNull(classic))
    }

    // ---- decoding ----

    @Test
    fun undoHorizontalPredictorRestoresTheRow() {
        val row = byteArrayOf(0, 26, 26, 26, 30, 28)
        val restored = CanopyRow.undoHorizontalPredictor(predictorDeltas(row))
        assertTrue(restored.contentEquals(row))
    }

    @Test
    fun decodesDeflatedPredictorRow() {
        val row = byteArrayOf(0, 26, 26, 26, 30, 28)
        val decoded = CanopyRow.decode(
            deflate(predictorDeltas(row)),
            row.size,
            CanopyTileHeader.PREDICTOR_HORIZONTAL
        )
        assertNotNull(decoded)
        assertTrue(decoded!!.contentEquals(row))
    }

    // ---- the whole pipeline, over a synthetic tile and an injected fetcher ----

    @Test
    fun readsHeightsForPointsThroughTheService() {
        val rows = listOf(
            byteArrayOf(0, 2, 3, 4),
            byteArrayOf(5, 6, 7, 8),
            byteArrayOf(9, 10, 11, 12),
            byteArrayOf(13, 14, 15, 255.toByte())
        )
        val tile = buildTile(4, 4, rows)
        val service = serviceFor(tile)

        val bare = cell(0, 0) // measured 0 m canopy: bare ground, not "no data"
        val forest = cell(2, 2) // 11 m
        val nodata = cell(3, 3) // 255 = no data

        val heights = runBlocking { service.heightsMeters(listOf(bare, forest, nodata)) }
        assertEquals(3, heights.size)
        assertEquals(0.0, heights[0]!!, 0.001)
        assertEquals(11.0, heights[1]!!, 0.001)
        assertNull(heights[2])
    }

    @Test
    fun readsRowsThatAreNotAdjacent() {
        // Forcing the per-row path with two rows that are not next to each other is
        // what caught an index bug: entries are addressed by distance from the
        // first row, not by the row number.
        val rows = listOf(
            byteArrayOf(0, 2, 3, 4),
            byteArrayOf(5, 6, 7, 8),
            byteArrayOf(9, 10, 11, 12),
            byteArrayOf(13, 14, 15, 16)
        )
        val service = CanopyHeightService(
            baseUrl = "test://canopy/",
            rangeFetch = { _, from, to -> slice(buildTile(4, 4, rows), from, to) },
            maxSpanBytes = 1
        )
        val heights = runBlocking {
            service.heightsMeters(listOf(cell(1, 1), cell(3, 2)))
        }
        assertEquals(6.0, heights[0]!!, 0.001)
        assertEquals(15.0, heights[1]!!, 0.001)
    }

    @Test
    fun pointOutsideTheTileIsNull() {
        val service = serviceFor(buildTile(4, 4, List(4) { ByteArray(4) }))
        // A degree away from the tile's 4 m footprint.
        val heights = runBlocking { service.heightsMeters(listOf(GeoUtils.LatLng(1.0, 1.0))) }
        assertNull(heights.single())
    }

    @Test
    fun offlineTileLeavesEveryValueNull() {
        val service = CanopyHeightService(
            baseUrl = "test://canopy/",
            rangeFetch = { _, _, _ -> null }
        )
        val heights = runBlocking {
            service.heightsMeters(listOf(cell(0, 0), cell(1, 1)))
        }
        assertEquals(listOf(null, null), heights)
    }

    // ---- how a measured canopy feeds the profile maths ----

    @Test
    fun measuredCanopyReplacesTheClutterAllowance() {
        val withCanopy = LosSample(
            index = 0,
            distanceMeters = 50.0,
            latitude = 0.0,
            longitude = 0.0,
            groundElevationMeters = 100.0,
            curvatureDropMeters = 0.0,
            source = ElevationSource.DEM,
            canopyHeightMeters = 25.0
        )
        val bareGround = withCanopy.copy(canopyHeightMeters = 0.0)
        val noTile = withCanopy.copy(canopyHeightMeters = null)

        assertEquals(125.0, withCanopy.effectiveTerrainMeters(10.0), 0.001)
        assertEquals(100.0, bareGround.effectiveTerrainMeters(10.0), 0.001)
        assertEquals(110.0, noTile.effectiveTerrainMeters(10.0), 0.001)
    }

    // ---- helpers ----

    private fun serviceFor(tile: ByteArray) = CanopyHeightService(
        baseUrl = "test://canopy/",
        rangeFetch = { _, from, to -> slice(tile, from, to) }
    )

    /** Centre of a cell in the fixture tile, whose georef is scale 1 m, tie (-2, +2). */
    private fun cell(row: Int, col: Int): GeoUtils.LatLng {
        val x = -2.0 + (col + 0.5)
        val y = 2.0 - (row + 0.5)
        val lon = Math.toDegrees(x / 6_378_137.0)
        val lat = Math.toDegrees(2.0 * atan(exp(y / 6_378_137.0)) - PI / 2.0)
        return GeoUtils.LatLng(lat, lon)
    }

    private fun slice(bytes: ByteArray, from: Long, to: Long): ByteArray? {
        if (from < 0 || to < from || from >= bytes.size) return null
        val end = minOf(to, bytes.size.toLong() - 1).toInt()
        return bytes.copyOfRange(from.toInt(), end + 1)
    }

    private fun parseHeader(tile: ByteArray) = parseHeaderOrNull(tile)!!

    private fun parseHeaderOrNull(tile: ByteArray): CanopyTileHeader? =
        CanopyTileHeader.parse(tile) { offset, length ->
            if (offset < 0 || offset + length > tile.size) null
            else tile.copyOfRange(offset.toInt(), (offset + length).toInt())
        }

    private fun predictorDeltas(row: ByteArray): ByteArray {
        val out = ByteArray(row.size)
        var prev = 0
        for (i in row.indices) {
            val v = row[i].toInt() and 0xFF
            out[i] = ((v - prev) and 0xFF).toByte()
            prev = v
        }
        return out
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater()
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val out = ByteArray(bytes.size * 2 + 64)
            val n = deflater.deflate(out)
            return out.copyOf(n)
        } finally {
            deflater.end()
        }
    }

    /**
     * A BigTIFF shaped like the published canopy tiles: one deflate strip per row,
     * predictor 2, PixelScale + Tiepoint doubles out of line after the IFD.
     */
    private fun buildTile(
        width: Int,
        height: Int,
        rows: List<ByteArray>,
        compression: Int = 8,
        predictor: Int = 2,
        scale: Double = 1.0,
        tieX: Double = -2.0,
        tieY: Double = 2.0,
        magic: Int = 43
    ): ByteArray {
        require(rows.size == height)
        val ifdOffset = 16
        val entryCount = 12
        val entriesAt = ifdOffset + 8
        val nextIfdAt = entriesAt + entryCount * 20
        val scaleAt = nextIfdAt + 8
        val tieAt = scaleAt + 24
        val offsetsAt = tieAt + 48
        val countsAt = offsetsAt + 8 * height
        val dataAt = countsAt + 8 * height

        val encoded = rows.map { deflate(if (predictor == 2) predictorDeltas(it) else it) }
        val buffer = ByteBuffer.allocate(dataAt + encoded.sumOf { it.size })
            .order(ByteOrder.LITTLE_ENDIAN)

        buffer.put('I'.code.toByte())
        buffer.put('I'.code.toByte())
        buffer.putShort(magic.toShort())
        buffer.putShort(8) // offset size
        buffer.putShort(0) // reserved
        buffer.putLong(ifdOffset.toLong())
        buffer.putLong(entryCount.toLong())

        fun entry(tag: Int, type: Int, count: Long, value: Long) {
            buffer.putShort(tag.toShort())
            buffer.putShort(type.toShort())
            buffer.putLong(count)
            buffer.putLong(value)
        }
        entry(256, 3, 1, width.toLong())
        entry(257, 3, 1, height.toLong())
        entry(258, 3, 1, 8)
        entry(259, 3, 1, compression.toLong())
        entry(277, 3, 1, 1)
        entry(278, 3, 1, 1)
        entry(317, 3, 1, predictor.toLong())
        entry(339, 3, 1, 1)
        entry(273, 16, height.toLong(), offsetsAt.toLong())
        entry(279, 16, height.toLong(), countsAt.toLong())
        entry(33550, 12, 3, scaleAt.toLong())
        entry(33922, 12, 6, tieAt.toLong())

        buffer.putLong(0) // no next IFD
        buffer.putDouble(scale)
        buffer.putDouble(scale)
        buffer.putDouble(0.0)
        buffer.putDouble(0.0)
        buffer.putDouble(0.0)
        buffer.putDouble(0.0)
        buffer.putDouble(tieX)
        buffer.putDouble(tieY)
        buffer.putDouble(0.0)

        var cursor = dataAt.toLong()
        encoded.forEach { strip ->
            buffer.putLong(cursor)
            cursor += strip.size
        }
        encoded.forEach { strip -> buffer.putLong(strip.size.toLong()) }
        encoded.forEach { strip -> buffer.put(strip) }
        return buffer.array()
    }
}
