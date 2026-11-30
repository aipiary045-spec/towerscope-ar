package com.towerscope.ar

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The sheets, dialogs and list rows are inflated by adapters and bottom sheets
 * at runtime, so a broken layout would not fail the compiler. Inflate them all
 * with the real app theme.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SheetAndRowTest {

    private val context: Context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext(),
        R.style.Theme_TowerScopeAR
    )

    private fun inflate(layout: Int): View = LayoutInflater.from(context).inflate(layout, null)

    private fun label(layout: Int) = context.resources.getResourceEntryName(layout)

    @Test
    fun everySheetAndDialogInflates() {
        listOf(
            R.layout.bottom_sheet_settings,
            R.layout.bottom_sheet_tower_details,
            R.layout.bottom_sheet_location_source,
            R.layout.dialog_signal_weak_spot
        ).forEach { layout ->
            assertNotNull("${label(layout)} did not inflate", inflate(layout))
        }
    }

    @Test
    fun wifiTopologyPanelInflatesWithItsBoundIds() {
        val root = inflate(R.layout.include_wifi_topology)
        listOf(
            R.id.wifiTopoInternetDetail,
            R.id.wifiTopoInternetStatus,
            R.id.wifiTopoApDetail,
            R.id.wifiTopoDeviceLabel,
            R.id.wifiTopoDeviceDetail
        ).forEach { id ->
            assertNotNull(
                "include_wifi_topology is missing ${context.resources.getResourceEntryName(id)}",
                root.findViewById<View>(id)
            )
        }
    }

    @Test
    fun everyRowLayoutInflatesWithItsBoundIds() {
        fun check(layout: Int, vararg ids: Int) {
            val root = inflate(layout)
            val name = label(layout)
            ids.forEach { id ->
                assertNotNull(
                    "$name is missing ${context.resources.getResourceEntryName(id)}",
                    root.findViewById<View>(id)
                )
            }
        }

        check(
            R.layout.item_site_browser_row,
            R.id.siteRowName, R.id.siteRowMeta, R.id.siteRowRangeBadge,
            R.id.siteRowDetailsButton, R.id.siteRowAimButton,
            R.id.siteRowMapButton, R.id.siteRowLosButton
        )
        check(
            R.layout.item_los_range_row,
            R.id.rowStatusBar, R.id.rowRank, R.id.rowName,
            R.id.rowStatusPill, R.id.rowLinkEstimate
        )
        check(R.layout.item_ping_host_row)
        check(R.layout.item_wifi_scan_row)
        check(R.layout.item_wifi_factor_card)
        check(R.layout.item_lan_host_header)
        check(R.layout.item_lan_note)
        check(R.layout.item_diagnose_layer_row)
    }
}
