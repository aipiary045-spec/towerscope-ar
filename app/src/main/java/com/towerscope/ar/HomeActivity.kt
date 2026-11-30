package com.towerscope.ar

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.towerscope.ar.network.WifiMonitor
import com.towerscope.ar.ui.BottomNav
import com.towerscope.ar.ui.BottomNavTab
import com.towerscope.ar.ui.FieldGreeting
import com.towerscope.ar.ui.HeroActionCardBinder
import com.towerscope.ar.ui.HomeLiveMetrics
import com.towerscope.ar.ui.LocationSourceChip
import com.towerscope.ar.ui.SystemBars
import com.towerscope.ar.util.DisplayUnits
import com.towerscope.ar.util.GeoUtils
import com.towerscope.ar.util.LocationPermissions
import com.towerscope.ar.util.UnitFormat
import com.towerscope.ar.viewmodel.TowerScopeViewModel
import com.towerscope.ar.viewmodel.TowerUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Field dashboard: time-of-day greeting, hero compass entry, three live metric
 * tiles, the nearest sites and the two hub links.
 */
class HomeActivity : AppCompatActivity() {

    private lateinit var viewModel: TowerScopeViewModel
    private lateinit var greeting: TextView
    private lateinit var sitesSummary: TextView
    private lateinit var nearbySitesEmpty: TextView
    private lateinit var nearbySitesList: LinearLayout
    private lateinit var gpsStatus: TextView
    private lateinit var locationChip: LocationSourceChip
    private lateinit var wifiMetric: HomeLiveMetrics.MetricViews
    private lateinit var internetMetric: HomeLiveMetrics.MetricViews
    private lateinit var speedMetric: HomeLiveMetrics.MetricViews

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Metrics fill in once a fix arrives. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_home)
        SystemBars.apply(
            root = findViewById(R.id.homeRoot),
            alsoBottom = findViewById(R.id.homeBottomNav)
        )

        viewModel = ViewModelProvider(this)[TowerScopeViewModel::class.java]

        greeting = findViewById(R.id.homeGreeting)
        sitesSummary = findViewById(R.id.homeSitesSummary)
        nearbySitesEmpty = findViewById(R.id.homeNearbySitesEmpty)
        nearbySitesList = findViewById(R.id.homeNearbySitesList)
        gpsStatus = findViewById(R.id.homeGpsStatus)
        wifiMetric = HomeLiveMetrics.views(findViewById(R.id.homeRoot), R.id.homeMetricWifi)
        internetMetric = HomeLiveMetrics.views(findViewById(R.id.homeRoot), R.id.homeMetricInternet)
        speedMetric = HomeLiveMetrics.views(findViewById(R.id.homeRoot), R.id.homeMetricSpeed)

        locationChip = LocationSourceChip(
            chip = findViewById(R.id.homeLocationChip),
            fragmentManager = supportFragmentManager,
            viewModel = viewModel
        )

        bindHubLink(
            rowId = R.id.homeNetworkHubButton,
            icon = R.drawable.ic_wifi_signal,
            iconTint = R.color.accent_teal,
            title = R.string.home_hub_network,
            subtitle = R.string.home_hub_network_sub
        ) { startActivity(Intent(this, NetworkHubActivity::class.java)) }

        bindHubLink(
            rowId = R.id.homeInstallHubButton,
            icon = R.drawable.ic_compass_rose,
            iconTint = R.color.accent_yellow,
            title = R.string.home_hub_install,
            subtitle = R.string.home_hub_install_sub
        ) { startActivity(Intent(this, InstallationHubActivity::class.java)) }

        findViewById<View>(R.id.homeMetricSpeed).setOnClickListener {
            startActivity(Intent(this, NetworkHubActivity::class.java))
        }

        BottomNav.bind(this, BottomNavTab.HOME)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    DisplayUnits.apply(state.distanceUnitSystem, state.coordinateFormat)
                    render(state)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                val wifiMonitor = WifiMonitor(this@HomeActivity)
                while (isActive) {
                    HomeLiveMetrics.refresh(
                        context = this@HomeActivity,
                        wifiMonitor = wifiMonitor,
                        wifi = wifiMetric,
                        internet = internetMetric,
                        speed = speedMetric
                    )
                    delay(4_000L)
                }
            }
        }

        if (!LocationPermissions.granted(this)) {
            permissionLauncher.launch(LocationPermissions.REQUEST)
        }
    }

    override fun onResume() {
        super.onResume()
        if (LocationPermissions.granted(this)) {
            viewModel.startLocationUpdates(includeHeading = false)
        }
    }

    override fun onPause() {
        viewModel.stopLocationUpdates()
        super.onPause()
    }

    private fun render(state: TowerUiState) {
        greeting.text = FieldGreeting.headline(this)
        HeroActionCardBinder.bind(
            heroRoot = findViewById(R.id.homeHeroCompass),
            context = this,
            state = state,
            onClick = { startActivity(Intent(this, MainActivity::class.java)) }
        )

        val towerCount = state.towers.size
        val inRange = state.visibleTowers().size
        sitesSummary.text = if (towerCount == 0) {
            getString(R.string.home_no_sites)
        } else {
            getString(R.string.home_sites_summary, towerCount, inRange)
        }

        locationChip.render(state, this)
        renderNearbySites(state)

        gpsStatus.text = when {
            state.usesCustomLocation() -> getString(
                R.string.location_mode_custom_set,
                GeoUtils.formatCoordinates(state.installLatitude!!, state.installLongitude!!)
            )
            state.userLocation != null -> {
                val accuracy = state.userLocation!!.accuracyMeters
                if (accuracy > 0f) {
                    getString(
                        R.string.home_gps_accuracy,
                        UnitFormat.formatDistance(accuracy.toDouble(), state.distanceUnitSystem)
                    )
                } else {
                    getString(R.string.location_chip_gps)
                }
            }
            else -> getString(R.string.home_gps_waiting)
        }
    }

    private fun renderNearbySites(state: TowerUiState) {
        val sorted = state.visibleTowers()
            .sortedBy { state.distanceTo(it) ?: Double.MAX_VALUE }
        when {
            state.towers.isEmpty() -> showNearbyMessage(getString(R.string.home_nearest_none))
            state.positioningLocation() == null ->
                showNearbyMessage(getString(R.string.home_nearby_waiting))
            sorted.isEmpty() -> showNearbyMessage(getString(R.string.home_nearby_none_in_range))
            else -> {
                nearbySitesEmpty.isVisible = false
                nearbySitesList.isVisible = true
                val newIds = sorted.map { it.id }
                val currentIds = (0 until nearbySitesList.childCount).map {
                    nearbySitesList.getChildAt(it).tag as String
                }
                if (currentIds != newIds) {
                    nearbySitesList.removeAllViews()
                    val inflater = LayoutInflater.from(this)
                    sorted.forEach { tower ->
                        val row = inflater.inflate(R.layout.item_home_nearby_site_row, nearbySitesList, false)
                        row.tag = tower.id
                        row.setOnClickListener {
                            viewModel.selectTower(tower.id)
                            startActivity(Intent(this, InstallationHubActivity::class.java))
                        }
                        nearbySitesList.addView(row)
                    }
                }
                for (index in sorted.indices) {
                    val tower = sorted[index]
                    val row = nearbySitesList.getChildAt(index)
                    row.findViewById<TextView>(R.id.homeNearbySiteName).text = tower.name
                    val distText = state.distanceTo(tower)?.let {
                        UnitFormat.formatDistance(it, state.distanceUnitSystem)
                    } ?: "—"
                    val azText = state.bearingTo(tower)?.let { GeoUtils.formatBearing(it) } ?: "—"
                    row.findViewById<TextView>(R.id.homeNearbySiteMeta).text =
                        getString(R.string.home_site_row_meta, distText, azText)
                }
            }
        }
    }

    private fun showNearbyMessage(message: String) {
        nearbySitesEmpty.isVisible = true
        nearbySitesEmpty.text = message
        nearbySitesList.isVisible = false
        nearbySitesList.removeAllViews()
    }

    private fun bindHubLink(
        rowId: Int,
        icon: Int,
        iconTint: Int,
        title: Int,
        subtitle: Int,
        onClick: () -> Unit
    ) {
        val row = findViewById<View>(rowId)
        row.findViewById<ImageView>(R.id.homeHubIcon).apply {
            setImageResource(icon)
            setColorFilter(ContextCompat.getColor(this@HomeActivity, iconTint))
        }
        row.findViewById<TextView>(R.id.homeHubTitle).setText(title)
        row.findViewById<TextView>(R.id.homeHubSubtitle).setText(subtitle)
        row.setOnClickListener { onClick() }
    }
}
