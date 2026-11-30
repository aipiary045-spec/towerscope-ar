package com.towerscope.ar

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Home is assembled from four includes whose ids only [HomeActivity] binds at
 * runtime, so a missing include or renamed id would not break the compiler.
 * Inflate the dashboard and each include here with the real app theme.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeScreenTest {

    private val context: Context = ContextThemeWrapper(
        ApplicationProvider.getApplicationContext(),
        R.style.Theme_TowerScopeAR
    )

    private fun inflate(layout: Int): View = LayoutInflater.from(context).inflate(layout, null)

    @Test
    fun homeDashboardInflatesWithEverySectionTheActivityBinds() {
        val root = inflate(R.layout.activity_home)

        // Containers the activity looks up first.
        assertNotNull(root.findViewById<View>(R.id.homeRoot))
        assertNotNull(root.findViewById<View>(R.id.homeScroll))
        assertNotNull(root.findViewById<View>(R.id.homeBottomNav))
        assertNotNull(root.findViewById<View>(R.id.bottomNavBar))

        // Greeting, identity row and location chip.
        assertNotNull(root.findViewById<View>(R.id.homeGreeting))
        assertNotNull(root.findViewById<View>(R.id.homeLocationChip))

        // Hero card.
        val hero = root.findViewById<View>(R.id.homeHeroCompass)
        assertNotNull("home hero card missing", hero)
        assertNotNull(hero.findViewById<View>(R.id.heroActionTitle))
        assertNotNull(hero.findViewById<View>(R.id.heroActionSubtitle))
        assertNotNull(hero.findViewById<View>(R.id.heroActionMeta))

        // Live metric tiles: each needs its own label/hero/meta trio.
        val tiles = listOf(R.id.homeMetricWifi, R.id.homeMetricInternet, R.id.homeMetricSpeed)
        tiles.forEach { tileId ->
            val tile = root.findViewById<View>(tileId)
            assertNotNull("metric tile $tileId missing", tile)
            assertNotNull(tile.findViewById<View>(R.id.homeMetricLabel))
            val heroText = tile.findViewById<TextView>(R.id.homeMetricHero)
            assertNotNull(heroText)
            assertEquals("—", heroText.text.toString())
            assertNotNull(tile.findViewById<View>(R.id.homeMetricMeta))
        }

        // Nearby sites block.
        assertNotNull(root.findViewById<View>(R.id.homeSitesSummary))
        assertNotNull(root.findViewById<View>(R.id.homeGpsStatus))
        assertNotNull(root.findViewById<View>(R.id.homeNearbySitesCard))
        val empty = root.findViewById<TextView>(R.id.homeNearbySitesEmpty)
        assertNotNull(empty)
        assertEquals(context.getString(R.string.home_nearest_none), empty.text.toString())
        assertNotNull(root.findViewById<View>(R.id.homeNearbySitesList))

        // Both hub links expose the icon/title/subtitle the activity fills in.
        listOf(R.id.homeNetworkHubButton, R.id.homeInstallHubButton).forEach { rowId ->
            val row = root.findViewById<View>(rowId)
            assertNotNull("hub link $rowId missing", row)
            assertNotNull(row.findViewById<View>(R.id.homeHubIcon))
            assertNotNull(row.findViewById<TextView>(R.id.homeHubTitle))
            assertNotNull(row.findViewById<TextView>(R.id.homeHubSubtitle))
        }
    }

    @Test
    fun homeHeroCardInflatesStandalone() {
        val hero = inflate(R.layout.include_hero_action_card)
        assertEquals(
            context.getString(R.string.home_hero_compass_title),
            hero.findViewById<TextView>(R.id.heroActionTitle).text.toString()
        )
        assertEquals(
            context.getString(R.string.home_hero_compass_sub),
            hero.findViewById<TextView>(R.id.heroActionSubtitle).text.toString()
        )
        // The meta pill stays hidden until there is a nearest site.
        assertEquals(View.GONE, hero.findViewById<View>(R.id.heroActionMeta).visibility)
    }

    @Test
    fun homeMetricTileInflatesStandalone() {
        val tile = inflate(R.layout.include_home_metric_tile)
        assertEquals(
            "—",
            tile.findViewById<TextView>(R.id.homeMetricHero).text.toString()
        )
        assertEquals(
            "—",
            tile.findViewById<TextView>(R.id.homeMetricMeta).text.toString()
        )
    }

    @Test
    fun homeNearbySiteRowInflatesStandalone() {
        val row = inflate(R.layout.item_home_nearby_site_row)
        assertNotNull(row.findViewById<View>(R.id.homeNearbySiteName))
        assertNotNull(row.findViewById<View>(R.id.homeNearbySiteMeta))
    }

    @Test
    fun homeHubLinkInflatesStandalone() {
        val row = inflate(R.layout.include_home_hub_link_inline)
        assertNotNull(row.findViewById<View>(R.id.homeHubIcon))
        assertEquals(
            context.getString(R.string.home_hub_network),
            row.findViewById<TextView>(R.id.homeHubTitle).text.toString()
        )
        assertEquals(
            context.getString(R.string.home_hub_network_sub),
            row.findViewById<TextView>(R.id.homeHubSubtitle).text.toString()
        )
    }
}
