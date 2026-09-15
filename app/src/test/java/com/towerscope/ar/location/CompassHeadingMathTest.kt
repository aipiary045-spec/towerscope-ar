package com.towerscope.ar.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompassHeadingMathTest {

    @Test
    fun magneticHeading_topEdgeNorth_whenFlat() {
        val matrix = rotationMatrix(
            deviceXWorld = Triple(1.0, 0.0, 0.0),
            deviceYWorld = Triple(0.0, 1.0, 0.0),
            deviceZWorld = Triple(0.0, 0.0, 1.0)
        )
        assertEquals(0.0, CompassHeadingMath.magneticHeadingDegrees(matrix), 0.5)
    }

    @Test
    fun magneticHeading_topEdgeEast_whenFlat() {
        val matrix = rotationMatrix(
            deviceXWorld = Triple(0.0, -1.0, 0.0),
            deviceYWorld = Triple(1.0, 0.0, 0.0),
            deviceZWorld = Triple(0.0, 0.0, 1.0)
        )
        assertEquals(90.0, CompassHeadingMath.magneticHeadingDegrees(matrix), 0.5)
    }

    @Test
    fun magneticHeading_bodyFacingNorth_whenUpright() {
        // Screen toward user who faces north: device z (out of screen) points south.
        val matrix = rotationMatrix(
            deviceXWorld = Triple(1.0, 0.0, 0.0),
            deviceYWorld = Triple(0.0, 0.0, 1.0),
            deviceZWorld = Triple(0.0, -1.0, 0.0)
        )
        assertEquals(0.0, CompassHeadingMath.magneticHeadingDegrees(matrix), 0.5)
    }

    @Test
    fun magneticHeading_bodyFacingEast_whenUpright() {
        // User faces east: device z points west, device x (right hand) points south.
        val matrix = rotationMatrix(
            deviceXWorld = Triple(0.0, -1.0, 0.0),
            deviceYWorld = Triple(0.0, 0.0, 1.0),
            deviceZWorld = Triple(-1.0, 0.0, 0.0)
        )
        assertEquals(90.0, CompassHeadingMath.magneticHeadingDegrees(matrix), 0.5)
    }

    @Test
    fun magneticHeading_pitchedForty5Degrees_bothAxesAgree() {
        // Phone pitched 45° from upright aiming north: y and -z both project north.
        val s = kotlin.math.sqrt(0.5)
        val matrix = rotationMatrix(
            deviceXWorld = Triple(1.0, 0.0, 0.0),
            deviceYWorld = Triple(0.0, s, s),
            deviceZWorld = Triple(0.0, -s, s)
        )
        assertEquals(0.0, CompassHeadingMath.magneticHeadingDegrees(matrix), 1.0)
    }

    @Test
    fun isAimTilted_rejectsFlatPhone() {
        val flat = rotationMatrix(
            deviceXWorld = Triple(1.0, 0.0, 0.0),
            deviceYWorld = Triple(0.0, 1.0, 0.0),
            deviceZWorld = Triple(0.0, 0.0, 1.0)
        )
        assertTrue(CompassHeadingMath.isAimTilted(flat))
    }

    @Test
    fun isAimTilted_acceptsReadingPose() {
        // Comfortable reading hold: ~50° from vertical, screen toward user, facing north.
        val pitch = Math.toRadians(50.0)
        val s = kotlin.math.sin(pitch)
        val c = kotlin.math.cos(pitch)
        val reading = rotationMatrix(
            deviceXWorld = Triple(1.0, 0.0, 0.0),
            deviceYWorld = Triple(0.0, s, c),
            deviceZWorld = Triple(0.0, -c, s)
        )
        assertFalse(CompassHeadingMath.isAimTilted(reading))
    }

    @Test
    fun isAimTilted_acceptsUprightAim() {
        val upright = rotationMatrix(
            deviceXWorld = Triple(1.0, 0.0, 0.0),
            deviceYWorld = Triple(0.0, 0.0, 1.0),
            deviceZWorld = Triple(0.0, -1.0, 0.0)
        )
        assertFalse(CompassHeadingMath.isAimTilted(upright))
    }

    private fun rotationMatrix(
        deviceXWorld: Triple<Double, Double, Double>,
        deviceYWorld: Triple<Double, Double, Double>,
        deviceZWorld: Triple<Double, Double, Double>
    ): FloatArray = floatArrayOf(
        deviceXWorld.first.toFloat(),
        deviceYWorld.first.toFloat(),
        deviceZWorld.first.toFloat(),
        deviceXWorld.second.toFloat(),
        deviceYWorld.second.toFloat(),
        deviceZWorld.second.toFloat(),
        deviceXWorld.third.toFloat(),
        deviceYWorld.third.toFloat(),
        deviceZWorld.third.toFloat()
    )
}
