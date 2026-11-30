package com.towerscope.ar

import android.content.Context
import android.content.Intent

/**
 * Opens a tool screen with a site preselected.
 */
object TowerIntents {

    const val EXTRA_TOWER_ID = "tower_id"

    fun open(context: Context, target: Class<*>, towerId: String): Intent =
        Intent(context, target).putExtra(EXTRA_TOWER_ID, towerId)
}
