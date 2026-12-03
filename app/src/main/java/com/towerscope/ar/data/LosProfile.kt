package com.towerscope.ar.data

import com.towerscope.ar.util.Fresnel
import com.towerscope.ar.util.GeoUtils
import java.util.Locale
import kotlin.math.max

/**
 * One sample along a line-of-sight path (user → tower).
 */
data class LosSample(
    val index: Int,
    val distanceMeters: Double,
    val latitude: Double,
    val longitude: Double,
    /** Orthometric / surface elevation (meters). */
    val groundElevationMeters: Double,
    /** Earth curvature bulge at this distance from the observer (meters). */
    val curvatureDropMeters: Double,
    /** LiDAR first-return vs bare-earth DEM. */
    val source: ElevationSource = ElevationSource.DEM,
    /**
     * Measured tree-canopy height at this point (metres), when the canopy tiles
     * had data for it. Replaces the flat clutter allowance rather than adding
     * to it; a measured 0 means bare ground.
     */
    val canopyHeightMeters: Double? = null
) {
    /**
     * Terrain height used on the flat chart.
     * LiDAR already includes canopy; a DEM sample uses the measured canopy when
     * available and falls back to the flat clutter allowance when it is not.
     */
    fun effectiveTerrainMeters(clutterHeightMeters: Double): Double {
        if (source == ElevationSource.LIDAR) {
            return groundElevationMeters + curvatureDropMeters
        }
        val obstacle = canopyHeightMeters ?: clutterHeightMeters
        return groundElevationMeters + obstacle + curvatureDropMeters
    }
}

/**
 * Built LOS elevation profile between observer and a tower.
 */
data class LosProfile(
    val towerId: String,
    val towerName: String,
    val samples: List<LosSample>,
    /** Absolute orthometric elevation of the device camera / eye. */
    val observerEyeElevationMeters: Double,
    /** Absolute orthometric elevation of the tower tip. */
    val towerTipElevationMeters: Double,
    val totalDistanceMeters: Double,
    val sampleCount: Int = samples.size,
    /** Fraction of samples that came from LiDAR (0–1). */
    val lidarCoverageFraction: Double = 0.0,
    /** Whether the elevation service was reached to build this profile. */
    val elevationOrigin: LosElevationOrigin = LosElevationOrigin.DEVICE_DEM,
    /** Why the service was skipped, when [elevationOrigin] is [LosElevationOrigin.DEVICE_DEM]. */
    val elevationFallbackNote: String? = null,
    /** Whether measured canopy heights were applied to the on-device DEM samples. */
    val canopyHeightsUsed: Boolean = false
) {
    /** One-line provenance label shared by every screen that shows a profile. */
    val elevationSourceLabel: String
        get() = when (elevationOrigin) {
            LosElevationOrigin.LIDAR_SERVICE -> if (lidarCoverageFraction >= 0.9) {
                "LiDAR · service"
            } else {
                String.format(
                    Locale.US,
                    "LiDAR+DEM %.0f%% · service",
                    lidarCoverageFraction * 100.0
                )
            }
            LosElevationOrigin.DEM_SERVICE -> "DEM · service"
            LosElevationOrigin.DEVICE_DEM -> {
                val base = if (canopyHeightsUsed) "on-device DEM + canopy" else "on-device DEM"
                elevationFallbackNote?.let { "$base · $it" } ?: base
            }
        }

    fun losElevationAt(distanceMeters: Double): Double {
        if (totalDistanceMeters <= 0.0) return observerEyeElevationMeters
        val t = (distanceMeters / totalDistanceMeters).coerceIn(0.0, 1.0)
        return observerEyeElevationMeters +
            t * (towerTipElevationMeters - observerEyeElevationMeters)
    }

    /** Minimum clearance (LOS − effective terrain). Negative = blocked. */
    fun minClearanceMeters(clutterHeightMeters: Double): Double {
        if (samples.isEmpty()) return 0.0
        return samples.minOf { sample ->
            losElevationAt(sample.distanceMeters) -
                sample.effectiveTerrainMeters(clutterHeightMeters)
        }
    }

    /**
     * Sample with the worst clearance (obstruction peak for blocked paths).
     * Null if no samples.
     */
    fun worstClearanceSample(clutterHeightMeters: Double): Pair<LosSample, Double>? {
        if (samples.isEmpty()) return null
        return samples
            .map { sample ->
                sample to (
                    losElevationAt(sample.distanceMeters) -
                        sample.effectiveTerrainMeters(clutterHeightMeters)
                    )
            }
            .minByOrNull { it.second }
    }

    fun isClear(clutterHeightMeters: Double): Boolean =
        minClearanceMeters(clutterHeightMeters) > 0.0

    /**
     * Geometric clearance minus [fraction] of the first Fresnel radius at each sample.
     * Positive ⇒ that fraction of F1 is clear of terrain/clutter.
     */
    fun minFresnelClearanceMeters(
        clutterHeightMeters: Double,
        frequencyGhz: Double,
        fraction: Double = Fresnel.CLEARANCE_FRACTION
    ): Double {
        if (samples.isEmpty() || totalDistanceMeters <= 0.0) return 0.0
        return samples.minOf { sample ->
            val geometric = losElevationAt(sample.distanceMeters) -
                sample.effectiveTerrainMeters(clutterHeightMeters)
            val r = Fresnel.radiusMeters(
                frequencyGhz = frequencyGhz,
                pathLengthMeters = totalDistanceMeters,
                distanceFromObserverMeters = sample.distanceMeters
            )
            geometric - fraction * r
        }
    }

    fun isFresnelClear(
        clutterHeightMeters: Double,
        frequencyGhz: Double,
        fraction: Double = Fresnel.CLEARANCE_FRACTION
    ): Boolean = minFresnelClearanceMeters(clutterHeightMeters, frequencyGhz, fraction) > 0.0

    val usesLidar: Boolean get() = lidarCoverageFraction > 0.0
}

object LosProfileBuilder {

    const val DEFAULT_SAMPLE_COUNT = 50
    const val DEFAULT_TOWER_HEIGHT_METERS = 60.0
    const val DEFAULT_EYE_HEIGHT_METERS = 1.5
    /** Typical customer CPE / dish mount AGL. */
    const val DEFAULT_CPE_ANTENNA_AGL_METERS = 4.0

    fun build(
        towerId: String,
        towerName: String,
        samples: List<LosSample>,
        observerEyeElevationMeters: Double,
        towerTipElevationMeters: Double,
        lidarCoverageFraction: Double = 0.0,
        elevationOrigin: LosElevationOrigin = LosElevationOrigin.DEVICE_DEM,
        elevationFallbackNote: String? = null,
        canopyHeightsUsed: Boolean = false
    ): LosProfile {
        val total = samples.lastOrNull()?.distanceMeters ?: 0.0
        return LosProfile(
            towerId = towerId,
            towerName = towerName,
            samples = samples,
            observerEyeElevationMeters = observerEyeElevationMeters,
            towerTipElevationMeters = towerTipElevationMeters,
            totalDistanceMeters = total,
            lidarCoverageFraction = lidarCoverageFraction,
            elevationOrigin = elevationOrigin,
            elevationFallbackNote = elevationFallbackNote,
            canopyHeightsUsed = canopyHeightsUsed
        )
    }

    /**
     * Resolve tower tip absolute elevation from ground at the tower and KML altitude.
     */
    fun resolveTowerTipElevationMeters(
        towerGroundElevationMeters: Double,
        altitudeMeters: Double?,
        altitudeMode: AltitudeMode
    ): Double {
        if (altitudeMeters == null) {
            return towerGroundElevationMeters + DEFAULT_TOWER_HEIGHT_METERS
        }
        return when (altitudeMode) {
            AltitudeMode.ABSOLUTE -> max(altitudeMeters, towerGroundElevationMeters)
            AltitudeMode.RELATIVE_TO_GROUND ->
                towerGroundElevationMeters + max(altitudeMeters, 0.0)
            AltitudeMode.CLAMP_TO_GROUND ->
                towerGroundElevationMeters + DEFAULT_TOWER_HEIGHT_METERS
        }
    }
}
