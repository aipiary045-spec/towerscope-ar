package com.towerscope.ar

import com.towerscope.ar.data.AltitudeMode
import com.towerscope.ar.data.Tower
import com.towerscope.ar.location.UserLocation
import com.towerscope.ar.util.GeoUtils
import com.towerscope.ar.viewmodel.LocationMode
import com.towerscope.ar.viewmodel.TowerUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The site browser was adapted onto [TowerUiState.positioningLocation] and [GeoUtils]
 * instead of the old WispEaze range helpers; these tests pin that behaviour down.
 */
class SiteBrowserRankingTest {

    private val observerLat = 35.0
    private val observerLon = -96.0

    private fun fix(latitude: Double, longitude: Double) = UserLocation(
        latitude = latitude,
        longitude = longitude,
        altitudeMeters = 300.0,
        accuracyMeters = 5f,
        bearingDegrees = null
    )

    /** Site [latOffset] north of the observer; 0.002° of latitude is ~222 m here. */
    private fun tower(
        id: String,
        latOffset: Double = 0.0,
        lonOffset: Double = 0.0,
        name: String = id
    ) = Tower(
        id = id,
        name = name,
        latitude = observerLat + latOffset,
        longitude = observerLon + lonOffset,
        altitudeMeters = 40.0,
        altitudeMode = AltitudeMode.RELATIVE_TO_GROUND
    )

    private fun state(
        towers: List<Tower>,
        userLocation: UserLocation? = fix(observerLat, observerLon),
        maxDistanceMeters: Float = 500f,
        locationMode: LocationMode = LocationMode.CURRENT_GPS,
        installLatitude: Double? = null,
        installLongitude: Double? = null,
        hiddenTowerIds: Set<String> = emptySet()
    ) = TowerUiState(
        towers = towers,
        hiddenTowerIds = hiddenTowerIds,
        maxDistanceMeters = maxDistanceMeters,
        userLocation = userLocation,
        installLatitude = installLatitude,
        installLongitude = installLongitude,
        locationMode = locationMode
    )

    private fun distanceTo(latOffset: Double) = GeoUtils.haversineMeters(
        observerLat,
        observerLon,
        observerLat + latOffset,
        observerLon
    )

    @Test
    fun measuresDistanceFromThePositioningLocation() {
        val ranked = SiteBrowserActivity.rankSites(
            state(listOf(tower("near", latOffset = 0.002))),
            query = ""
        )
        assertEquals(1, ranked.size)
        assertEquals(distanceTo(0.002), ranked.single().distanceMeters!!, 1e-6)
        assertTrue(ranked.single().inRange)
    }

    @Test
    fun flagsSitesBeyondMaxRangeButKeepsThemListed() {
        val ranked = SiteBrowserActivity.rankSites(
            state(
                listOf(
                    tower("near", latOffset = 0.002),
                    tower("far", latOffset = 0.010)
                ),
                maxDistanceMeters = 500f
            ),
            query = ""
        )
        assertEquals(listOf("near", "far"), ranked.map { it.tower.id })
        assertTrue(ranked[0].inRange)
        assertFalse(ranked[1].inRange)
        assertTrue(distanceTo(0.010) > 500.0)
    }

    @Test
    fun rangeBoundaryIncludesTheConfiguredMaximum() {
        val distance = distanceTo(0.002)
        val inside = SiteBrowserActivity.rankSites(
            state(listOf(tower("site", latOffset = 0.002)), maxDistanceMeters = (distance + 1.0).toFloat()),
            query = ""
        )
        val outside = SiteBrowserActivity.rankSites(
            state(listOf(tower("site", latOffset = 0.002)), maxDistanceMeters = (distance - 1.0).toFloat()),
            query = ""
        )
        assertTrue(inside.single().inRange)
        assertFalse(outside.single().inRange)
    }

    @Test
    fun ordersNearestFirst() {
        val ranked = SiteBrowserActivity.rankSites(
            state(
                listOf(
                    tower("mid", latOffset = 0.004),
                    tower("nearest", latOffset = 0.001),
                    tower("next", latOffset = 0.002)
                ),
                maxDistanceMeters = 2000f
            ),
            query = ""
        )
        assertEquals(listOf("nearest", "next", "mid"), ranked.map { it.tower.id })
    }

    @Test
    fun bearingComesFromTheObserverPosition() {
        val ranked = SiteBrowserActivity.rankSites(
            state(
                listOf(
                    tower("east", lonOffset = 0.002),
                    tower("north", latOffset = 0.002)
                )
            ),
            query = ""
        )
        val byId = ranked.associateBy { it.tower.id }
        assertEquals(0.0, byId.getValue("north").bearingDegrees!!, 1e-6)
        // Due east along a parallel is a great-circle course slightly south of 90°.
        assertEquals(90.0, byId.getValue("east").bearingDegrees!!, 0.01)
    }

    @Test
    fun droppedPinOverridesGpsOnlyInCustomMode() {
        // GPS is ~111 km south of the sites; the saved pin sits on the observer.
        val gpsFarAway = fix(observerLat - 1.0, observerLon)
        val towers = listOf(tower("site", latOffset = 0.002))

        val fromGps = SiteBrowserActivity.rankSites(
            state(
                towers,
                userLocation = gpsFarAway,
                maxDistanceMeters = 500f,
                installLatitude = observerLat,
                installLongitude = observerLon
            ),
            query = ""
        )
        assertFalse(fromGps.single().inRange)
        assertTrue(fromGps.single().distanceMeters!! > 100_000.0)

        val fromPin = SiteBrowserActivity.rankSites(
            state(
                towers,
                userLocation = gpsFarAway,
                maxDistanceMeters = 500f,
                locationMode = LocationMode.CUSTOM,
                installLatitude = observerLat,
                installLongitude = observerLon
            ),
            query = ""
        )
        assertTrue(fromPin.single().inRange)
        assertEquals(distanceTo(0.002), fromPin.single().distanceMeters!!, 1e-6)
    }

    @Test
    fun withoutAFixDistancesAreUnknownAndSitesStayInRange() {
        val ranked = SiteBrowserActivity.rankSites(
            state(
                listOf(
                    tower("bravo", latOffset = 0.050, name = "Bravo"),
                    tower("alpha", latOffset = 0.010, name = "alpha")
                ),
                userLocation = null,
                maxDistanceMeters = 10f
            ),
            query = ""
        )
        // Unknown distance never triggers the out-of-range flag, and ties fall back to name.
        assertEquals(listOf("alpha", "bravo"), ranked.map { it.tower.id })
        ranked.forEach {
            assertNull(it.distanceMeters)
            assertNull(it.bearingDegrees)
            assertTrue(it.inRange)
        }
    }

    @Test
    fun hiddenSitesAndSearchMissesAreDropped() {
        val towers = listOf(
            tower("keep", latOffset = 0.001, name = "Ridge Tower"),
            tower("hidden", latOffset = 0.002, name = "Ridge Backup"),
            tower("other", latOffset = 0.003, name = "Valley Site")
        )
        val filtered = SiteBrowserActivity.rankSites(
            state(towers, hiddenTowerIds = setOf("hidden")),
            query = "ridge"
        )
        assertEquals(listOf("keep"), filtered.map { it.tower.id })
    }
}
