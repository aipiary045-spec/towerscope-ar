package com.towerscope.ar.location

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MagneticFieldMonitorTest {

    @Test
    fun warmupDoesNotFlagNormalEarthField() {
        val monitor = MagneticFieldMonitor()
        repeat(20) {
            assertFalse(monitor.observe(20f, 20f, 30f))
        }
    }

    @Test
    fun hardLimitFlagsExtremeField() {
        val monitor = MagneticFieldMonitor()
        repeat(12) { monitor.observe(20f, 20f, 30f) }
        assertTrue(monitor.observe(80f, 80f, 80f))
    }
}
