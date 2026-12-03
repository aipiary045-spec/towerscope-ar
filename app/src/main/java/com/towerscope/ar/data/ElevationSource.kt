package com.towerscope.ar.data

/**
 * Where a LOS sample elevation came from.
 * Clutter (trees) is only applied on top of [DEM] samples — LiDAR first-return
 * already includes canopy / structures.
 */
enum class ElevationSource {
    LIDAR,
    DEM
}

/**
 * Where a whole LOS profile's elevations came from — records whether the
 * elevation service was actually reached, which per-sample [ElevationSource]
 * cannot tell (a live service can also answer with bare-earth DEM only).
 */
enum class LosElevationOrigin {
    /** Service answered and at least one sample is LiDAR first-return. */
    LIDAR_SERVICE,

    /** Service answered, but every sample is bare-earth DEM. */
    DEM_SERVICE,

    /** Service was not used; elevations came from the on-device 3DEP DEM. */
    DEVICE_DEM
}
