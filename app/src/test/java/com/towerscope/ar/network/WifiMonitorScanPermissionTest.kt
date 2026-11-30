package com.towerscope.ar.network

import android.content.Context
import com.towerscope.ar.TowerScopeApp
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TowerScopeApp::class, qualifiers = "en-rUS")
class WifiMonitorScanPermissionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
    }

    /**
     * The hub reads cached results on every open, so a denied location prompt
     * has to come back empty rather than throw out of the activity.
     */
    @Test
    fun latestScanResults_withoutLocationPermissionIsEmpty() {
        val results = WifiMonitor(context).latestScanResults()
        assertTrue(results.isEmpty())
    }
}
