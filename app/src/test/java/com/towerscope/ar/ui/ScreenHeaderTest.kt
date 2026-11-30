package com.towerscope.ar.ui

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.towerscope.ar.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The faceplate header is shared markup ([R.layout.include_screen_header] via
 * [ScreenHeaderView]). If it stops inflating, every screen using it crashes on
 * launch, so inflate them all here with the real app theme.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScreenHeaderTest {

    // The activity layouts are inflated against Theme.TowerScopeAR, so the test
    // must supply it too — MaterialButton cannot resolve its colours without it.
    private val context: Context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext(),
        R.style.Theme_TowerScopeAR
    )

    private data class Screen(
        val layout: Int,
        val eyebrow: Int,
        val title: Int,
        val subtitle: Int? = null,
        val action: Int? = null,
        val titleSizeSp: Float = 26f,
        val titleSpacing: Float = 0.05f,
        val eyebrowColor: Int? = null
    )

    private val screens = listOf(
        Screen(
            layout = R.layout.activity_lan_scanner,
            eyebrow = R.string.lan_scan_eyebrow,
            title = R.string.lan_scan_title,
            subtitle = R.string.lan_scan_sub,
            action = R.string.tool_share
        ),
        Screen(
            layout = R.layout.activity_site_browser,
            eyebrow = R.string.site_browser_eyebrow,
            title = R.string.site_browser_title,
            subtitle = R.string.site_browser_sub
        ),
        Screen(
            layout = R.layout.activity_signal_walk,
            eyebrow = R.string.signal_walk_eyebrow,
            title = R.string.signal_walk_title,
            subtitle = R.string.signal_walk_sub,
            action = R.string.tool_share
        ),
        Screen(
            layout = R.layout.activity_connection_snapshot,
            eyebrow = R.string.connection_eyebrow,
            title = R.string.connection_title,
            subtitle = R.string.connection_sub,
            action = R.string.tool_share
        ),
        Screen(
            layout = R.layout.activity_wifi_monitor,
            eyebrow = R.string.wifi_monitor_eyebrow,
            title = R.string.wifi_monitor_title,
            subtitle = R.string.wifi_monitor_sub,
            action = R.string.tool_share
        ),
        Screen(
            layout = R.layout.activity_ping_monitor,
            eyebrow = R.string.ping_monitor_eyebrow,
            title = R.string.ping_monitor_title,
            subtitle = R.string.ping_monitor_sub,
            action = R.string.tool_share
        ),
        Screen(
            layout = R.layout.activity_network_diagnose,
            eyebrow = R.string.diagnose_eyebrow,
            title = R.string.diagnose_title,
            subtitle = R.string.diagnose_sub
        ),
        Screen(
            layout = R.layout.activity_speed_test,
            eyebrow = R.string.speed_eyebrow,
            title = R.string.speed_title,
            subtitle = R.string.speed_sub,
            action = R.string.tool_share
        ),
        Screen(
            layout = R.layout.activity_traceroute,
            eyebrow = R.string.trace_eyebrow,
            title = R.string.trace_title,
            subtitle = R.string.trace_sub
        ),
        Screen(
            layout = R.layout.activity_channel_planner,
            eyebrow = R.string.channel_plan_eyebrow,
            title = R.string.channel_plan_title,
            subtitle = R.string.channel_plan_sub,
            action = R.string.tool_share
        ),
        Screen(
            layout = R.layout.activity_dns_lookup,
            eyebrow = R.string.dns_eyebrow,
            title = R.string.dns_title,
            subtitle = R.string.dns_sub
        ),
        // Check LOS overwrites this subtitle at runtime with the GPS/pin line.
        Screen(
            layout = R.layout.activity_los_profiles,
            eyebrow = R.string.los_eyebrow,
            title = R.string.los_title,
            subtitle = R.string.los_sub
        ),
        Screen(
            layout = R.layout.activity_bandwidth,
            eyebrow = R.string.bandwidth_eyebrow,
            title = R.string.bandwidth_title,
            subtitle = R.string.bandwidth_sub
        ),
        Screen(
            layout = R.layout.activity_data_menu,
            eyebrow = R.string.data_menu_eyebrow,
            title = R.string.data_menu_title,
            subtitle = R.string.data_menu_sub
        ),
        // The map floats this header above the viewport and uses its action for range.
        Screen(
            layout = R.layout.activity_map,
            eyebrow = R.string.map_eyebrow,
            title = R.string.map_title,
            subtitle = R.string.map_sub,
            action = R.string.map_range_nearby
        ),
        // Hubs run the same header at 32sp with wider tracking; AIM keeps its teal eyebrow.
        Screen(
            layout = R.layout.activity_network_hub,
            eyebrow = R.string.hub_network_eyebrow,
            title = R.string.home_hub_network,
            subtitle = R.string.hub_network_sub,
            titleSizeSp = 32f,
            titleSpacing = 0.08f
        ),
        Screen(
            layout = R.layout.activity_installation_hub,
            eyebrow = R.string.hub_install_eyebrow,
            title = R.string.home_hub_install,
            subtitle = R.string.hub_install_sub,
            titleSizeSp = 32f,
            titleSpacing = 0.08f,
            eyebrowColor = R.color.accent_teal
        )
    )

    private fun inflate(layout: Int): View = LayoutInflater.from(context).inflate(layout, null)

    private fun label(layout: Int) = context.resources.getResourceEntryName(layout)

    @Test
    fun everyScreenInflatesTheSharedHeader() {
        screens.forEach { screen ->
            val name = label(screen.layout)
            val root = inflate(screen.layout)
            val header = root.findViewById<ScreenHeaderView>(R.id.screenHeader)
            assertNotNull("$name does not inflate the shared screen header", header)

            assertEquals(LinearLayout.HORIZONTAL, header.orientation)
            assertTrue(header.gravity and Gravity.CENTER_VERTICAL == Gravity.CENTER_VERTICAL)

            val eyebrow = header.findViewById<TextView>(R.id.headerEyebrow)
            assertEquals(context.getString(screen.eyebrow), eyebrow.text.toString())
            assertEquals(0.22f, eyebrow.letterSpacing, 1e-6f)
            screen.eyebrowColor?.let {
                assertEquals(
                    "$name eyebrow colour",
                    context.resources.getColor(it, context.theme),
                    eyebrow.currentTextColor
                )
            }

            val title = header.findViewById<TextView>(R.id.headerTitle)
            assertEquals(context.getString(screen.title), title.text.toString())
            assertTrue("$name title should be stamped in caps", title.isAllCaps)
            assertEquals(screen.titleSpacing, title.letterSpacing, 1e-6f)
            assertEquals(
                "$name title size",
                screen.titleSizeSp,
                title.textSize / context.resources.displayMetrics.scaledDensity,
                0.05f
            )

            val subtitle = header.findViewById<TextView>(R.id.headerSubtitle)
            screen.subtitle?.let {
                assertEquals(context.getString(it), subtitle.text.toString())
            }

            val action = header.action
            if (screen.action == null) {
                assertEquals("$name should not offer a header action", View.GONE, action.visibility)
            } else {
                assertEquals(View.VISIBLE, action.visibility)
                assertEquals(context.getString(screen.action), action.text.toString())
            }
        }
    }

    @Test
    fun headerWithoutAttributesHasNoAction() {
        val header = ScreenHeaderView(context)
        assertEquals(View.GONE, header.action.visibility)
        assertTrue(header.findViewById<TextView>(R.id.headerTitle).text.isEmpty())
    }
}
