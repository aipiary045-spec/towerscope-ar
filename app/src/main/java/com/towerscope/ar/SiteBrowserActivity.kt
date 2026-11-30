package com.towerscope.ar

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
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
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import android.widget.EditText
import com.towerscope.ar.data.Tower
import com.towerscope.ar.location.UserLocation
import com.towerscope.ar.ui.LocationSourceChip
import com.towerscope.ar.ui.SiteBrowserAdapter
import com.towerscope.ar.ui.SystemBars
import com.towerscope.ar.ui.TowerDetailsBottomSheet
import com.towerscope.ar.util.DisplayUnits
import com.towerscope.ar.util.GeoUtils
import com.towerscope.ar.viewmodel.LocationMode
import com.towerscope.ar.viewmodel.TowerScopeViewModel
import com.towerscope.ar.viewmodel.TowerUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Searchable list of imported sites with distance, bearing, and quick tool links.
 */
class SiteBrowserActivity : AppCompatActivity() {

    private lateinit var viewModel: TowerScopeViewModel
    private lateinit var searchField: EditText
    private lateinit var statusView: TextView
    private lateinit var emptyView: TextView
    private lateinit var recycler: RecyclerView
    private lateinit var locationSourceChip: LocationSourceChip
    private lateinit var adapter: SiteBrowserAdapter
    private val searchQuery = MutableStateFlow("")
    private var lastLocationChipKey: String? = null
    private var navigating = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val fineOk = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseOk = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (fineOk || coarseOk) {
            viewModel.startLocationUpdates(includeHeading = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_site_browser)
        SystemBars.apply(findViewById(R.id.siteBrowserRoot))
        viewModel = ViewModelProvider(this)[TowerScopeViewModel::class.java]

        searchField = findViewById(R.id.siteBrowserSearch)
        statusView = findViewById(R.id.siteBrowserStatus)
        emptyView = findViewById(R.id.siteBrowserEmpty)
        recycler = findViewById(R.id.siteBrowserRecycler)
        locationSourceChip = LocationSourceChip(
            chip = findViewById(R.id.siteBrowserLocationChip),
            fragmentManager = supportFragmentManager,
            viewModel = viewModel,
            onModeChanged = { if (hasLocationPermission()) startLocation() }
        )
        adapter = SiteBrowserAdapter(
            onDetails = { openTowerDetails(it) },
            onAim = { openTowerTool(it, MainActivity::class.java) },
            onMap = { openTowerTool(it, MapActivity::class.java) },
            onLos = { openTowerTool(it, LosProfilesActivity::class.java) }
        )
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter
        recycler.setHasFixedSize(true)
        recycler.itemAnimator = null

        searchField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                searchQuery.value = s?.toString().orEmpty()
            }
        })

        findViewById<MaterialButton>(R.id.siteBrowserImportButton).setOnClickListener {
            startActivity(Intent(this, DataMenuActivity::class.java))
        }

        observeList()
        ensureLocationPermission()
    }

    @OptIn(FlowPreview::class)
    private fun observeList() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val listState = viewModel.uiState
                    .map { state ->
                        SiteBrowserStateSlice(
                            towers = state.towers,
                            hiddenTowerIds = state.hiddenTowerIds,
                            userLocation = state.userLocation,
                            locationMode = state.locationMode,
                            hasInstallSite = state.hasInstallSite,
                            maxDistanceMeters = state.maxDistanceMeters,
                            installLatitude = state.installLatitude,
                            installLongitude = state.installLongitude
                        )
                    }
                    .distinctUntilChanged()
                combine(listState, searchQuery.debounce(120)) { slice, query ->
                    buildUiModel(slice, query.trim())
                }
                    .flowOn(Dispatchers.Default)
                    .distinctUntilChanged()
                    .collect { model ->
                        DisplayUnits.apply(
                            viewModel.uiState.value.distanceUnitSystem,
                            viewModel.uiState.value.coordinateFormat
                        )
                        applyUiModel(model)
                    }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        navigating = false
        viewModel.syncFromFileStore()
        if (hasLocationPermission()) {
            startLocation()
        }
    }

    override fun onPause() {
        viewModel.stopLocationUpdates()
        super.onPause()
    }

    private fun startLocation() {
        viewModel.startLocationUpdates(includeHeading = false)
    }

    private fun ensureLocationPermission() {
        if (hasLocationPermission()) {
            startLocation()
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED ||
            coarse == PackageManager.PERMISSION_GRANTED
    }

    private data class SiteBrowserStateSlice(
        val towers: List<Tower>,
        val hiddenTowerIds: Set<String>,
        val userLocation: UserLocation?,
        val locationMode: LocationMode,
        val hasInstallSite: Boolean,
        val maxDistanceMeters: Float,
        val installLatitude: Double?,
        val installLongitude: Double?
    )

    private data class UiModel(
        val statusText: String,
        val rows: List<SiteBrowserAdapter.Row>,
        val emptyText: String?,
        val locationChipKey: String
    )

    private fun buildUiModel(slice: SiteBrowserStateSlice, query: String): UiModel {
        val state = TowerUiState(
            towers = slice.towers,
            hiddenTowerIds = slice.hiddenTowerIds,
            maxDistanceMeters = slice.maxDistanceMeters,
            userLocation = slice.userLocation,
            installLatitude = slice.installLatitude,
            installLongitude = slice.installLongitude,
            locationMode = slice.locationMode
        )
        val outOfRangeLabel = applicationContext.getString(R.string.site_browser_out_of_range)
        val rows = rankSites(state, query).map { entry ->
            val meta = buildString {
                append(entry.distanceMeters?.let { GeoUtils.formatDistance(it) } ?: "—")
                if (entry.bearingDegrees != null) {
                    append("  ·  Az ").append(GeoUtils.formatAzimuthPadded(entry.bearingDegrees))
                }
                if (!entry.inRange) {
                    append("  ·  ").append(outOfRangeLabel)
                }
                append('\n')
                append(GeoUtils.formatCoordinates(entry.tower.latitude, entry.tower.longitude))
            }
            SiteBrowserAdapter.Row(
                towerId = entry.tower.id,
                name = entry.tower.name,
                meta = meta,
                inRange = entry.inRange
            )
        }

        val statusText = when {
            state.towers.isEmpty() -> applicationContext.getString(R.string.site_browser_status_empty)
            query.isNotEmpty() -> applicationContext.getString(
                R.string.site_browser_status_filtered,
                rows.size,
                state.towers.size
            )
            else -> applicationContext.getString(
                R.string.site_browser_status_count,
                state.towers.size
            )
        }
        val emptyText = when {
            rows.isNotEmpty() -> null
            state.towers.isEmpty() -> applicationContext.getString(R.string.site_browser_empty_import)
            else -> applicationContext.getString(R.string.site_browser_empty_search)
        }
        val locationChipKey = buildString {
            append(slice.locationMode)
            append('|').append(slice.hasInstallSite)
            append('|').append(slice.userLocation?.latitude?.let { (it * 100).toInt() })
            append('|').append(slice.userLocation?.longitude?.let { (it * 100).toInt() })
        }
        return UiModel(statusText, rows, emptyText, locationChipKey)
    }

    private fun applyUiModel(model: UiModel) {
        statusView.text = model.statusText
        emptyView.text = model.emptyText
        emptyView.isVisible = model.emptyText != null
        recycler.isVisible = model.rows.isNotEmpty()
        adapter.submitList(model.rows)
        if (model.locationChipKey != lastLocationChipKey) {
            lastLocationChipKey = model.locationChipKey
            locationSourceChip.render(viewModel.uiState.value, this)
        }
    }

    private fun openTowerDetails(towerId: String) {
        if (navigating) return
        viewModel.selectTower(towerId)
        if (supportFragmentManager.findFragmentByTag(TowerDetailsBottomSheet.TAG) == null) {
            TowerDetailsBottomSheet.newInstance(towerId)
                .show(supportFragmentManager, TowerDetailsBottomSheet.TAG)
        }
    }

    private fun openTowerTool(towerId: String, activityClass: Class<*>) {
        if (navigating) return
        navigating = true
        viewModel.selectTower(towerId)
        startActivity(TowerIntents.open(this, activityClass, towerId))
    }

    companion object {

        /** A site as the browser lists it: range verdict plus the numbers behind it. */
        internal data class RankedSite(
            val tower: Tower,
            /** Meters from the observer, or null until a location fix exists. */
            val distanceMeters: Double?,
            /** Azimuth to the site, or null until a location fix exists. */
            val bearingDegrees: Double?,
            /** False only when a known distance exceeds [TowerUiState.maxDistanceMeters]. */
            val inRange: Boolean
        )

        /**
         * Distance, bearing and max-range filtering for the site browser.
         *
         * Adapted from the WispEaze helpers onto [TowerUiState.positioningLocation] so a
         * dropped pin resolves exactly as it does elsewhere in the app, and measured with
         * [GeoUtils] rather than the old range helpers. Unknown distance counts as in range.
         */
        internal fun rankSites(state: TowerUiState, query: String): List<RankedSite> {
            val location = state.positioningLocation()
            return state.towers
                .asSequence()
                .filter { tower ->
                    tower.id !in state.hiddenTowerIds && matchesSearch(tower, query)
                }
                .map { tower ->
                    val distance = location?.let {
                        GeoUtils.haversineMeters(
                            it.latitude,
                            it.longitude,
                            tower.latitude,
                            tower.longitude
                        )
                    }
                    RankedSite(
                        tower = tower,
                        distanceMeters = distance,
                        bearingDegrees = state.bearingTo(tower),
                        inRange = distance == null || distance <= state.maxDistanceMeters
                    )
                }
                .sortedWith(
                    compareBy(
                        { it.distanceMeters ?: Double.MAX_VALUE },
                        { it.tower.name.lowercase() }
                    )
                )
                .toList()
        }

        private fun matchesSearch(tower: Tower, query: String): Boolean {
            if (query.isEmpty()) return true
            if (tower.name.contains(query, ignoreCase = true)) return true
            if (tower.id.contains(query, ignoreCase = true)) return true
            return GeoUtils.formatCoordinates(tower.latitude, tower.longitude)
                .contains(query, ignoreCase = true)
        }
    }
}
