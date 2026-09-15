package com.towerscope.ar.viewmodel

import android.hardware.SensorManager
import org.junit.Assert.assertEquals
import org.junit.Test

class CompassQualityTest {

    @Test
    fun metalWinsOverTiltAndLowAccuracy() {
        val state = TowerUiState(
            compassSensorAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_LOW,
            compassTilted = true,
            compassMagneticInterference = true
        )
        assertEquals(CompassQualityIssue.METAL, state.compassQualityIssue)
    }

    @Test
    fun tiltWinsOverLowAccuracy() {
        val state = TowerUiState(
            compassSensorAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_LOW,
            compassTilted = true
        )
        assertEquals(CompassQualityIssue.TILT, state.compassQualityIssue)
    }

    @Test
    fun lowAccuracyWhenSensorIsWeak() {
        val state = TowerUiState(
            compassSensorAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE
        )
        assertEquals(CompassQualityIssue.LOW_ACCURACY, state.compassQualityIssue)
    }

    @Test
    fun noneWhenHighAndStable() {
        val state = TowerUiState(
            deviceHeadingDegrees = 12.0,
            compassSensorAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH
        )
        assertEquals(CompassQualityIssue.NONE, state.compassQualityIssue)
    }

    @Test
    fun effectiveHeadingAppliesManualOffset() {
        val state = TowerUiState(
            deviceHeadingDegrees = 10.0,
            headingCalibrationOffsetDegrees = -3.0
        )
        assertEquals(7.0, state.effectiveHeadingDegrees()!!, 0.001)
    }
}
