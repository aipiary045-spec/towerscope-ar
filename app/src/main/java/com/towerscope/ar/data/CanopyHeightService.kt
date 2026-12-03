package com.towerscope.ar.data

import com.towerscope.ar.util.GeoUtils
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Tree-canopy height per sample, straight from the free WRI/Meta tiles on AWS
 * Open Data — no elevation service of our own in the path.
 *
 * One profile costs a few small range requests per tile: the IFD, one slice of
 * each strip array, then one contiguous byte span holding the rows it needs.
 * Nothing is downloaded whole (a rainforest tile is ~850 MB).
 *
 * [rangeFetch] is injectable so the whole pipeline can be unit-tested without
 * a network.
 */
class CanopyHeightService(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val rangeFetch: (url: String, from: Long, to: Long) -> ByteArray? =
        { url, from, to -> httpRange(url, from, to, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS) },
    private val maxRowsPerSpan: Int = 512,
    private val maxSpanBytes: Long = 8L * 1024 * 1024
) {

    private data class Cell(val index: Int, val row: Int, val col: Int)

    /**
     * Canopy height in metres for each point, null where the tile has no data
     * (open water, outside coverage, offline). A measured 0 means bare ground.
     */
    suspend fun heightsMeters(points: List<GeoUtils.LatLng>): List<Double?> =
        withContext(Dispatchers.IO) {
            if (points.isEmpty()) return@withContext emptyList()
            val out = MutableList<Double?>(points.size) { null }
            points.indices
                .groupBy { CanopyGrid.quadkey(points[it].latitude, points[it].longitude) }
                .forEach { (quadkey, indexes) ->
                    runCatching { readTile(quadkey, points, indexes, out) }
                }
            out
        }

    private fun readTile(
        quadkey: String,
        points: List<GeoUtils.LatLng>,
        indexes: List<Int>,
        out: MutableList<Double?>
    ) {
        val url = baseUrl + quadkey + ".tif"
        val head = rangeFetch(url, 0, CanopyTileHeader.HEAD_WINDOW.toLong() - 1) ?: return
        val header = CanopyTileHeader.parse(head) { offset, length ->
            rangeFetch(url, offset, offset + length - 1)
        } ?: return
        if (header.compression != CanopyTileHeader.COMPRESSION_DEFLATE) return

        val cells = indexes.mapNotNull { i ->
            val row = header.rowFor(points[i].latitude)
            val col = header.columnFor(points[i].longitude)
            if (row in 0 until header.height && col in 0 until header.width) {
                Cell(i, row, col)
            } else {
                null
            }
        }
        if (cells.isEmpty()) return

        cells.map { it.row }.distinct().sorted()
            .chunked(maxRowsPerSpan)
            .forEach { rows -> readRows(url, header, rows, cells, out) }
    }

    private fun readRows(
        url: String,
        header: CanopyTileHeader,
        rows: List<Int>,
        cells: List<Cell>,
        out: MutableList<Double?>
    ) {
        val first = rows.first()
        val last = rows.last()
        val offsetsSpan = rangeFetch(
            url,
            header.stripOffsetsAt + 8L * first,
            header.stripOffsetsAt + 8L * (last + 1) - 1
        ) ?: return
        val countsSpan = rangeFetch(
            url,
            header.stripByteCountsAt + 8L * first,
            header.stripByteCountsAt + 8L * (last + 1) - 1
        ) ?: return

        // The spans hold the entries for rows first..last, so an entry is addressed
        // by its distance from `first` — the rows themselves need not be adjacent.
        fun stripOffset(row: Int): Long = leU64(offsetsSpan, 8 * (row - first))
        fun stripCount(row: Int): Long = leU64(countsSpan, 8 * (row - first))

        val start = stripOffset(first)
        val end = stripOffset(last) + stripCount(last) - 1
        if (end < start) return

        if (end - start + 1 > maxSpanBytes) {
            // Rows too far apart to share one request: fetch them one by one.
            rows.forEach { row ->
                val offset = stripOffset(row)
                val count = stripCount(row)
                val raw = rangeFetch(url, offset, offset + count - 1) ?: return@forEach
                store(header, row, raw, cells, out)
            }
            return
        }

        val data = rangeFetch(url, start, end) ?: return
        rows.forEach { row ->
            val from = (stripOffset(row) - start).toInt()
            val size = stripCount(row).toInt()
            if (from < 0 || size <= 0 || from + size > data.size) return@forEach
            store(header, row, data.copyOfRange(from, from + size), cells, out)
        }
    }

    private fun store(
        header: CanopyTileHeader,
        row: Int,
        raw: ByteArray,
        cells: List<Cell>,
        out: MutableList<Double?>
    ) {
        val decoded = CanopyRow.decode(raw, header.width, header.predictor) ?: return
        cells.filter { it.row == row }.forEach { cell ->
            if (cell.col >= decoded.size) return@forEach
            val value = decoded[cell.col].toInt() and 0xFF
            out[cell.index] = if (value == CanopyRow.NODATA) null else value.toDouble()
        }
    }

    companion object {
        const val DEFAULT_BASE_URL =
            "https://dataforgood-fb-data.s3.amazonaws.com/forests/v1/alsgedi_global_v6_float/chm/"

        /** Canopy is optional, but a cold JVM/first request can be slow. */
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
    }
}

/** Single HTTP range request; null on any failure so canopy stays optional. */
private fun httpRange(
    url: String,
    from: Long,
    to: Long,
    connectTimeoutMs: Int,
    readTimeoutMs: Int
): ByteArray? {
    var connection: HttpURLConnection? = null
    return try {
        connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            setRequestProperty("Range", "bytes=$from-$to")
            setRequestProperty("User-Agent", "TowerScopeAR/1.0 (Android; canopy height)")
        }
        if (connection.responseCode !in 200..299) return null
        connection.inputStream.use { it.readBytes() }
    } catch (_: Exception) {
        null
    } finally {
        connection?.disconnect()
    }
}
