package com.towerscope.ar.ui

import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Age labels for tiles that show a cached reading, e.g. "just now", "12 min ago",
 * "5 h ago", "3 d ago". Kept short so it fits on a metric card's meta line.
 */
object RelativeAge {

    fun label(ageMs: Long?): String? {
        val millis = ageMs ?: return null
        if (millis < 0L) return null
        val minutes = TimeUnit.MILLISECONDS.toMinutes(millis)
        return when {
            minutes < 1L -> "just now"
            minutes < 60L -> String.format(Locale.US, "%d min ago", minutes)
            minutes < 60L * 24L -> String.format(Locale.US, "%d h ago", minutes / 60L)
            else -> String.format(Locale.US, "%d d ago", minutes / (60L * 24L))
        }
    }
}
