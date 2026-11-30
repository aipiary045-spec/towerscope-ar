package com.towerscope.ar.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class RelativeAgeTest {

    @Test
    fun nullAgeHasNoLabel() {
        assertNull(RelativeAge.label(null))
    }

    @Test
    fun negativeAgeHasNoLabel() {
        assertNull(RelativeAge.label(-1L))
    }

    @Test
    fun underAMinuteReadsJustNow() {
        assertEquals("just now", RelativeAge.label(0L))
        assertEquals("just now", RelativeAge.label(TimeUnit.SECONDS.toMillis(59)))
    }

    @Test
    fun minutesHoursAndDaysAreShortened() {
        assertEquals("1 min ago", RelativeAge.label(TimeUnit.MINUTES.toMillis(1)))
        assertEquals("59 min ago", RelativeAge.label(TimeUnit.MINUTES.toMillis(59)))
        assertEquals("1 h ago", RelativeAge.label(TimeUnit.HOURS.toMillis(1)))
        assertEquals("23 h ago", RelativeAge.label(TimeUnit.HOURS.toMillis(23)))
        assertEquals("1 d ago", RelativeAge.label(TimeUnit.DAYS.toMillis(1)))
        assertEquals("30 d ago", RelativeAge.label(TimeUnit.DAYS.toMillis(30)))
    }
}
