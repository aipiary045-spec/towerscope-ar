package com.towerscope.ar.ui

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import com.towerscope.ar.R
import com.towerscope.ar.util.GeoUtils
import com.towerscope.ar.util.UnitFormat
import com.towerscope.ar.viewmodel.TowerUiState

/** Fills the home hero card with the nearest site, or the reason there isn't one. */
object HeroActionCardBinder {

    fun bind(
        heroRoot: View,
        context: Context,
        state: TowerUiState,
        onClick: () -> Unit
    ) {
        val subtitle = heroRoot.findViewById<TextView>(R.id.heroActionSubtitle)
        val meta = heroRoot.findViewById<TextView>(R.id.heroActionMeta)
        heroRoot.setOnClickListener { onClick() }

        when {
            state.towers.isEmpty() -> {
                subtitle.text = context.getString(R.string.home_hero_compass_empty)
                meta.isVisible = false
            }
            state.positioningLocation() == null -> {
                subtitle.text = context.getString(R.string.home_hero_compass_waiting)
                meta.isVisible = false
            }
            else -> {
                subtitle.text = context.getString(R.string.home_hero_compass_sub)
                val nearest = state.visibleTowers()
                    .minByOrNull { state.distanceTo(it) ?: Double.MAX_VALUE }
                if (nearest != null) {
                    val distText = state.distanceTo(nearest)?.let {
                        UnitFormat.formatDistance(it, state.distanceUnitSystem)
                    } ?: "—"
                    val azText = state.bearingTo(nearest)?.let { GeoUtils.formatBearing(it) } ?: "—"
                    meta.text = context.getString(
                        R.string.home_hero_compass_meta,
                        nearest.name,
                        distText,
                        azText
                    )
                    meta.isVisible = true
                } else {
                    meta.isVisible = false
                }
            }
        }
    }
}
