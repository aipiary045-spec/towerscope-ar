package com.towerscope.ar.data

import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LosElevationSourceLabelTest {

    private fun label(
        origin: LosElevationOrigin,
        lidarCoverageFraction: Double = 0.0,
        note: String? = null,
        canopy: Boolean = false
    ): String = LosProfileBuilder.build(
        towerId = "t1",
        towerName = "Tower",
        samples = listOf(
            LosSample(0, 0.0, 0.0, 0.0, 100.0, 0.0),
            LosSample(1, 100.0, 0.0, 0.0, 100.0, 0.0)
        ),
        observerEyeElevationMeters = 101.5,
        towerTipElevationMeters = 160.0,
        lidarCoverageFraction = lidarCoverageFraction,
        elevationOrigin = origin,
        elevationFallbackNote = note,
        canopyHeightsUsed = canopy
    ).elevationSourceLabel

    @Test
    fun lidarOnlyServiceNamesTheService() {
        assertEquals("LiDAR · service", label(LosElevationOrigin.LIDAR_SERVICE, 1.0))
    }

    @Test
    fun mixedServiceReportsCoverage() {
        assertEquals(
            "LiDAR+DEM 62% · service",
            label(LosElevationOrigin.LIDAR_SERVICE, 0.62)
        )
    }

    @Test
    fun demOnlyServiceStillReadsAsServiceReached() {
        // The whole point of the label: a DEM-only answer from a live service
        // must not look like the on-device fallback.
        val text = label(LosElevationOrigin.DEM_SERVICE)
        assertEquals("DEM · service", text)
        assertFalse(text.contains("on-device"))
    }

    @Test
    fun fallbackCarriesTheReason() {
        assertEquals(
            "on-device DEM · LiDAR service unreachable",
            label(LosElevationOrigin.DEVICE_DEM, note = "LiDAR service unreachable")
        )
        assertEquals(
            "on-device DEM · LiDAR service error HTTP 503",
            label(LosElevationOrigin.DEVICE_DEM, note = "LiDAR service error HTTP 503")
        )
    }

    @Test
    fun fallbackWithoutReasonIsStillExplicit() {
        assertEquals("on-device DEM", label(LosElevationOrigin.DEVICE_DEM))
    }
    @Test
    fun onDeviceProfilesWithCanopySaySo() {
        assertEquals(
            "on-device DEM + canopy · LiDAR service unreachable",
            label(
                LosElevationOrigin.DEVICE_DEM,
                note = "LiDAR service unreachable",
                canopy = true
            )
        )
        assertEquals(
            "on-device DEM + canopy",
            label(LosElevationOrigin.DEVICE_DEM, canopy = true)
        )
    }

    @Test
    fun everyOriginProducesADistinctLabel() {
        val labels = setOf(
            label(LosElevationOrigin.LIDAR_SERVICE, 1.0),
            label(LosElevationOrigin.DEM_SERVICE),
            label(LosElevationOrigin.DEVICE_DEM, note = "LiDAR service unreachable")
        )
        assertEquals(3, labels.size)
    }
}

class LosFallbackNoteTest {

    @Test
    fun connectionThatNeverAnsweredIsUnreachable() {
        assertEquals(
            "LiDAR service unreachable",
            LosProfileService.fallbackNoteFor(UnknownHostException("towerscope-elevation.fly.dev"))
        )
        assertEquals(
            "LiDAR service unreachable",
            LosProfileService.fallbackNoteFor(SocketTimeoutException("connect timed out"))
        )
    }

    @Test
    fun answeredErrorNamesTheStatus() {
        assertEquals(
            "LiDAR service error HTTP 503",
            LosProfileService.fallbackNoteFor(
                LosElevationApiException("elevation index warming up", httpStatus = 503)
            )
        )
        assertEquals(
            "LiDAR service error HTTP 429",
            LosProfileService.fallbackNoteFor(
                LosElevationApiException("rate limit exceeded", httpStatus = 429)
            )
        )
    }

    @Test
    fun unusablePayloadIsAnErrorWithoutAStatus() {
        assertEquals(
            "LiDAR service error",
            LosProfileService.fallbackNoteFor(
                LosElevationApiException("Elevation API returned too few samples")
            )
        )
    }

    @Test
    fun unexpectedFailureIsNotCalledUnreachable() {
        assertEquals(
            "LiDAR service error",
            LosProfileService.fallbackNoteFor(IllegalStateException("boom"))
        )
    }

    @Test
    fun everyNoteNamesTheLiDARServiceNotTheCanopy() {
        val notes = listOf(
            LosProfileService.fallbackNoteFor(UnknownHostException("no dns")),
            LosProfileService.fallbackNoteFor(LosElevationApiException("down", httpStatus = 503)),
            LosProfileService.fallbackNoteFor(LosElevationApiException("bad payload")),
            LosProfileService.fallbackNoteFor(IllegalStateException("boom"))
        )
        notes.forEach { note ->
            assertTrue(note, note.startsWith("LiDAR service"))
            // Canopy lookups are independent of this service, so the note must
            // never read as though the canopy fetch is what failed.
            assertFalse(note.lowercase().contains("canopy"))
        }
    }
}
