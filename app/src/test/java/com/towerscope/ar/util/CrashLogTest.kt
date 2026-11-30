package com.towerscope.ar.util

import android.content.Context
import com.towerscope.ar.BuildConfig
import com.towerscope.ar.TowerScopeApp
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TowerScopeApp::class, qualifiers = "en-rUS")
class CrashLogTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        File(context.filesDir, "last-crash.txt").delete()
    }

    @Test
    fun noCrashMeansNoLog() {
        assertNull(CrashLog.last(context))
        assertNull(CrashLog.lastSummary(context))
    }

    @Test
    fun recordedCrashKeepsTraceAndBuild() {
        CrashLog.record(context, IllegalStateException("boom"))

        val log = CrashLog.last(context)
        assertNotNull(log)
        assertTrue(log!!.contains("IllegalStateException"))
        assertTrue(log.contains("boom"))
        assertTrue(log.contains("v${BuildConfig.VERSION_NAME}"))

        val summary = CrashLog.lastSummary(context)
        assertNotNull(summary)
        assertTrue(summary!!.contains("v${BuildConfig.VERSION_NAME}"))
    }
}
