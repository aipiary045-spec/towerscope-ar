package com.towerscope.ar.data

import java.util.zip.DataFormatException
import java.util.zip.Inflater
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

/**
 * Geometry for the free WRI/Meta global canopy-height tiles (AWS Open Data, no key).
 *
 * Tiles are 65,536 x 65,536 uint8 metres in EPSG:3857, one deflate strip per row,
 * georeferenced by PixelScale + Tiepoint, and named by their z9 quadkey.
 * Verified against GDAL on the real tiles; see CanopyTilesTest.
 */
internal object CanopyGrid {

    const val TILE_ZOOM = 9
    const val MAX_LATITUDE = 85.05112878
    private const val EARTH_RADIUS = 6_378_137.0

    fun mercatorX(lonDeg: Double): Double = EARTH_RADIUS * Math.toRadians(lonDeg)

    fun mercatorY(latDeg: Double): Double =
        EARTH_RADIUS * ln(tan(PI / 4.0 + Math.toRadians(latDeg) / 2.0))

    /** z9 quadkey used as the tile filename (e.g. 021221131.tif). */
    fun quadkey(latDeg: Double, lonDeg: Double, zoom: Int = TILE_ZOOM): String {
        val n = 1 shl zoom
        val x = floor((lonDeg + 180.0) / 360.0 * n).toInt().coerceIn(0, n - 1)
        val lat = latDeg.coerceIn(-MAX_LATITUDE, MAX_LATITUDE)
        val y = floor(
            (1.0 - ln(tan(Math.toRadians(lat)) + 1.0 / cos(Math.toRadians(lat))) / PI) / 2.0 * n
        ).toInt().coerceIn(0, n - 1)
        return buildString(zoom) {
            for (i in zoom downTo 1) {
                val mask = 1 shl (i - 1)
                var digit = 0
                if (x and mask != 0) digit += 1
                if (y and mask != 0) digit += 2
                append(digit)
            }
        }
    }
}

/**
 * The handful of BigTIFF tags needed to read one pixel: dimensions, strip
 * arrays, predictor and georeferencing. The real tiles are BigTIFF (magic 43,
 * 20-byte entries, 8-byte offsets), which is why a classic TIFF reader fails.
 */
internal class CanopyTileHeader(
    val width: Int,
    val height: Int,
    val rowsPerStrip: Int,
    val compression: Int,
    val predictor: Int,
    val stripOffsetsAt: Long,
    val stripByteCountsAt: Long,
    val pixelScaleX: Double,
    val tiepointX: Double,
    val tiepointY: Double
) {

    fun columnFor(lonDeg: Double): Int =
        floor((CanopyGrid.mercatorX(lonDeg) - tiepointX) / pixelScaleX).toInt()

    fun rowFor(latDeg: Double): Int =
        floor((tiepointY - CanopyGrid.mercatorY(latDeg)) / pixelScaleX).toInt()

    companion object {
        const val COMPRESSION_DEFLATE = 8
        const val PREDICTOR_HORIZONTAL = 2

        /** Bytes of the file head that contains the IFD. */
        const val HEAD_WINDOW = 65_536

        private const val TAG_WIDTH = 256
        private const val TAG_HEIGHT = 257
        private const val TAG_COMPRESSION = 259
        private const val TAG_STRIP_OFFSETS = 273
        private const val TAG_ROWS_PER_STRIP = 278
        private const val TAG_STRIP_BYTE_COUNTS = 279
        private const val TAG_PREDICTOR = 317
        private const val TAG_PIXEL_SCALE = 33550
        private const val TAG_TIEPOINT = 33922

        /**
         * [readAt] fetches out-of-line tag values (doubles live past the header
         * window). Returns null when the bytes are not a readable canopy tile.
         */
        fun parse(
            header: ByteArray,
            readAt: (offset: Long, length: Int) -> ByteArray?
        ): CanopyTileHeader? {
            if (header.size < 16) return null
            if (header[0] != 'I'.code.toByte() || header[1] != 'I'.code.toByte()) return null
            if (leU16(header, 2) != 43) return null // BigTIFF

            val ifd = leU64(header, 8)
            if (ifd < 0 || ifd + 8 > header.size) return null
            val entries = leU64(header, ifd.toInt())
            if (entries !in 1..64) return null

            var width = 0
            var height = 0
            var rowsPerStrip = 1
            var compression = 0
            var predictor = 1
            var offsetsAt = -1L
            var countsAt = -1L
            var scale: Double? = null
            var tieX: Double? = null
            var tieY: Double? = null

            val base = ifd.toInt() + 8
            for (i in 0 until entries.toInt()) {
                val p = base + i * 20
                if (p + 20 > header.size) return null
                val tag = leU16(header, p)
                val count = leU64(header, p + 4)
                val value = leU64(header, p + 12)
                when (tag) {
                    TAG_WIDTH -> width = value.toInt()
                    TAG_HEIGHT -> height = value.toInt()
                    TAG_ROWS_PER_STRIP -> rowsPerStrip = value.toInt()
                    TAG_COMPRESSION -> compression = value.toInt()
                    TAG_PREDICTOR -> predictor = value.toInt()
                    TAG_STRIP_OFFSETS -> offsetsAt = value
                    TAG_STRIP_BYTE_COUNTS -> countsAt = value
                    TAG_PIXEL_SCALE -> {
                        val b = readAt(value, 8) ?: return null
                        scale = leF64(b, 0)
                    }
                    TAG_TIEPOINT -> {
                        val b = readAt(value, 6 * 8) ?: return null
                        tieX = leF64(b, 24)
                        tieY = leF64(b, 32)
                    }
                }
                if (count < 0) return null
            }

            if (width <= 0 || height <= 0 || offsetsAt < 0 || countsAt < 0) return null
            if (scale == null || scale <= 0.0 || tieX == null || tieY == null) return null
            return CanopyTileHeader(
                width = width,
                height = height,
                rowsPerStrip = rowsPerStrip.coerceAtLeast(1),
                compression = compression,
                predictor = predictor,
                stripOffsetsAt = offsetsAt,
                stripByteCountsAt = countsAt,
                pixelScaleX = scale!!,
                tiepointX = tieX!!,
                tiepointY = tieY!!
            )
        }
    }
}

/** Turns one compressed strip into a row of canopy heights. */
internal object CanopyRow {

    const val NODATA = 255

    fun decode(raw: ByteArray, width: Int, predictor: Int): ByteArray? {
        val inflated = inflate(raw, width) ?: return null
        return if (predictor == CanopyTileHeader.PREDICTOR_HORIZONTAL) {
            undoHorizontalPredictor(inflated)
        } else {
            inflated
        }
    }

    /**
     * TIFF predictor 2 stores each byte as its difference from the byte to its
     * left, so the row is the running sum mod 256. Skipping this returns zeros
     * for most forest rows — verified against GDAL.
     */
    fun undoHorizontalPredictor(row: ByteArray): ByteArray {
        val out = ByteArray(row.size)
        var acc = 0
        for (i in row.indices) {
            acc = (acc + (row[i].toInt() and 0xFF)) and 0xFF
            out[i] = acc.toByte()
        }
        return out
    }

    /** TIFF "Deflate" may be a zlib stream or a raw deflate stream; accept both. */
    private fun inflate(raw: ByteArray, expected: Int): ByteArray? {
        for (nowrap in booleanArrayOf(false, true)) {
            val inflater = Inflater(nowrap)
            try {
                inflater.setInput(raw)
                val out = ByteArray(expected)
                var total = 0
                while (total < expected) {
                    val n = inflater.inflate(out, total, expected - total)
                    if (n == 0) {
                        if (inflater.finished() || inflater.needsInput() || inflater.needsDictionary()) break
                    } else {
                        total += n
                    }
                }
                if (total >= expected) return out
            } catch (_: DataFormatException) {
                // try the other wrapping
            } finally {
                inflater.end()
            }
        }
        return null
    }
}

internal fun leU16(b: ByteArray, i: Int): Int =
    (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)

internal fun leU64(b: ByteArray, i: Int): Long {
    var v = 0L
    for (k in 0 until 8) {
        v = v or ((b[i + k].toLong() and 0xFF) shl (8 * k))
    }
    return v
}

internal fun leF64(b: ByteArray, i: Int): Double = java.lang.Double.longBitsToDouble(leU64(b, i))
