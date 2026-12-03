package com.towerscope.ar.data

import com.towerscope.ar.BuildConfig
import com.towerscope.ar.util.GeoUtils
import java.io.IOException

/**
 * Builds a LOS elevation profile via elevation API (LiDAR + DEM)
 * and on-device 3DEP DEM fallback. Always live — no disk cache.
 */
class LosProfileService(
    private val apiClient: LosElevationApiClient? = defaultApiClient(),
    private val demService: DemElevationService = DemElevationService(),
    /** Measured canopy heights for DEM samples; null disables the lookup. */
    private val canopyService: CanopyHeightService? = CanopyHeightService()
) {

    suspend fun buildProfile(
        tower: Tower,
        observerLat: Double,
        observerLon: Double,
        eyeHeightAboveGroundMeters: Double = LosProfileBuilder.DEFAULT_EYE_HEIGHT_METERS,
        sampleCount: Int = LosProfileBuilder.DEFAULT_SAMPLE_COUNT
    ): LosProfile {
        return try {
            if (apiClient != null) {
                buildFromApi(
                    tower = tower,
                    observerLat = observerLat,
                    observerLon = observerLon,
                    eyeHeightAboveGroundMeters = eyeHeightAboveGroundMeters,
                    sampleCount = sampleCount
                )
            } else {
                buildFromDemFallback(
                    tower = tower,
                    observerLat = observerLat,
                    observerLon = observerLon,
                    eyeHeightAboveGroundMeters = eyeHeightAboveGroundMeters,
                    sampleCount = sampleCount,
                    note = "LiDAR service not configured"
                )
            }
        } catch (apiError: Exception) {
            // Last resort: direct 3DEP DEM from the device.
            runCatching {
                buildFromDemFallback(
                    tower = tower,
                    observerLat = observerLat,
                    observerLon = observerLon,
                    eyeHeightAboveGroundMeters = eyeHeightAboveGroundMeters,
                    sampleCount = sampleCount,
                    note = fallbackNoteFor(apiError)
                )
            }.getOrElse {
                throw apiError
            }
        }
    }

    private suspend fun buildFromApi(
        tower: Tower,
        observerLat: Double,
        observerLon: Double,
        eyeHeightAboveGroundMeters: Double,
        sampleCount: Int
    ): LosProfile {
        val client = apiClient ?: error("Elevation API not configured")
        val api = client.fetchProfile(
            observerLat = observerLat,
            observerLon = observerLon,
            towerLat = tower.latitude,
            towerLon = tower.longitude,
            sampleCount = sampleCount
        )
        val samples = api.samples.map { s ->
            LosSample(
                index = s.index,
                distanceMeters = s.distanceMeters,
                latitude = s.latitude,
                longitude = s.longitude,
                groundElevationMeters = s.groundElevationMeters,
                curvatureDropMeters = GeoUtils.earthCurvatureDropMeters(s.distanceMeters),
                source = s.source
            )
        }
        val observerGround = samples.first().groundElevationMeters
        val towerGround = samples.last().groundElevationMeters
        val observerEye = observerGround + eyeHeightAboveGroundMeters
        val towerTip = LosProfileBuilder.resolveTowerTipElevationMeters(
            towerGroundElevationMeters = towerGround,
            altitudeMeters = tower.altitudeMeters,
            altitudeMode = tower.altitudeMode
        )
        return LosProfileBuilder.build(
            towerId = tower.id,
            towerName = tower.name,
            samples = samples,
            observerEyeElevationMeters = observerEye,
            towerTipElevationMeters = towerTip,
            // Trust the service's coverage figure, but derive it from the samples if it omits it.
            lidarCoverageFraction = if (api.lidarCoverageFraction > 0.0) {
                api.lidarCoverageFraction
            } else {
                samples.count { it.source == ElevationSource.LIDAR }.toDouble() / samples.size
            },
            elevationOrigin = if (samples.any { it.source == ElevationSource.LIDAR }) {
                LosElevationOrigin.LIDAR_SERVICE
            } else {
                LosElevationOrigin.DEM_SERVICE
            }
        )
    }

    private suspend fun buildFromDemFallback(
        tower: Tower,
        observerLat: Double,
        observerLon: Double,
        eyeHeightAboveGroundMeters: Double,
        sampleCount: Int,
        note: String
    ): LosProfile {
        val points = GeoUtils.sampleGeodesic(
            startLat = observerLat,
            startLon = observerLon,
            endLat = tower.latitude,
            endLon = tower.longitude,
            count = sampleCount
        )
        val totalDistance = GeoUtils.haversineMeters(
            observerLat,
            observerLon,
            tower.latitude,
            tower.longitude
        )
        val elevations = demService.elevationsMeters(points)
        if (elevations.all { it == null }) {
            error("Elevation unavailable (configure LOS_ELEVATION_API_BASE_URL or check network)")
        }
        val filled = fillMissingElevations(elevations)
        // Canopy is an improvement on the flat clutter allowance, never a reason
        // to fail the profile: an offline tile simply leaves the value null.
        val canopyHeights = canopyService
            ?.let { service -> runCatching { service.heightsMeters(points) }.getOrNull() }
            ?: emptyList()
        val samples = points.mapIndexed { index, point ->
            val distance = if (sampleCount <= 1) {
                0.0
            } else {
                totalDistance * index.toDouble() / (sampleCount - 1).toDouble()
            }
            LosSample(
                index = index,
                distanceMeters = distance,
                latitude = point.latitude,
                longitude = point.longitude,
                groundElevationMeters = filled[index],
                curvatureDropMeters = GeoUtils.earthCurvatureDropMeters(distance),
                source = ElevationSource.DEM,
                canopyHeightMeters = canopyHeights.getOrNull(index)
            )
        }
        val observerGround = samples.first().groundElevationMeters
        val towerGround = samples.last().groundElevationMeters
        val observerEye = observerGround + eyeHeightAboveGroundMeters
        val towerTip = LosProfileBuilder.resolveTowerTipElevationMeters(
            towerGroundElevationMeters = towerGround,
            altitudeMeters = tower.altitudeMeters,
            altitudeMode = tower.altitudeMode
        )
        return LosProfileBuilder.build(
            towerId = tower.id,
            towerName = tower.name,
            samples = samples,
            observerEyeElevationMeters = observerEye,
            towerTipElevationMeters = towerTip,
            lidarCoverageFraction = 0.0,
            elevationOrigin = LosElevationOrigin.DEVICE_DEM,
            elevationFallbackNote = note,
            canopyHeightsUsed = samples.any { it.canopyHeightMeters != null }
        )
    }

    /** Forward/back fill across null elevation failures. */
    internal fun fillMissingElevations(raw: List<Double?>): List<Double> {
        if (raw.isEmpty()) return emptyList()
        val out = MutableList(raw.size) { i -> raw[i] }
        var lastKnown: Double? = null
        for (i in out.indices) {
            val v = out[i]
            if (v != null) {
                lastKnown = v
            } else if (lastKnown != null) {
                out[i] = lastKnown
            }
        }
        lastKnown = null
        for (i in out.indices.reversed()) {
            val v = out[i]
            if (v != null) {
                lastKnown = v
            } else if (lastKnown != null) {
                out[i] = lastKnown
            }
        }
        return out.map { it ?: 0.0 }
    }

    companion object {
        /**
         * Why the LiDAR elevation service did not supply the profile, in words the
         * field UI shows. A refused connection and a 500 both land here, so name
         * which one it was. The label always says "LiDAR service" so the note is
         * never mistaken for a failed canopy lookup — canopy comes from a separate,
         * keyless bucket and keeps working when this service is down.
         */
        internal fun fallbackNoteFor(error: Exception): String = when (error) {
            is IOException -> "LiDAR service unreachable"
            is LosElevationApiException ->
                error.httpStatus?.let { "LiDAR service error HTTP $it" }
                    ?: "LiDAR service error"
            else -> "LiDAR service error"
        }

        fun defaultApiClient(): LosElevationApiClient? {
            val base = BuildConfig.LOS_ELEVATION_API_BASE_URL.trim()
            if (base.isEmpty()) return null
            return LosElevationApiClient(base)
        }
    }
}
