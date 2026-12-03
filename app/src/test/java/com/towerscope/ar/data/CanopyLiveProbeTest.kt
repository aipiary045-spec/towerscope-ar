package com.towerscope.ar.data

import com.towerscope.ar.util.GeoUtils
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Live check of the real tiles, skipped unless CANOPY_LIVE=1.
 *
 * The expected values were produced independently by GDAL 3.12 (/vsicurl on the
 * same objects), so this proves the shipped reader — BigTIFF parse, range reads,
 * deflate, predictor — agrees with a reference implementation on real data.
 *
 *   CANOPY_LIVE=1 ./gradlew :app:testDebugUnitTest --tests "*CanopyLiveProbe*"
 */
class CanopyLiveProbeTest {

    @Before
    fun onlyWhenRequested() {
        assumeTrue(System.getenv("CANOPY_LIVE") == "1")
    }

    @Test
    fun matchesGdalOnRealTiles() {
        val service = CanopyHeightService()
        val points = listOf(
            GeoUtils.LatLng(47.86, -123.93), // Hoh rainforest, WA
            GeoUtils.LatLng(47.85, -123.90),
            GeoUtils.LatLng(47.88, -123.95),
            GeoUtils.LatLng(31.5, -94.8), // east Texas pines
            GeoUtils.LatLng(31.499, -94.79)
        )
        val heights = runBlocking { service.heightsMeters(points) }

        assertEquals(26.0, heights[0]!!, 0.001)
        assertEquals(28.0, heights[1]!!, 0.001)
        assertEquals(24.0, heights[2]!!, 0.001)
        assertEquals(16.0, heights[3]!!, 0.001)
        assertEquals(7.0, heights[4]!!, 0.001)
    }
}
