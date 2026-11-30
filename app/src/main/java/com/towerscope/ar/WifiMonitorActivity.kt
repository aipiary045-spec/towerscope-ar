package com.towerscope.ar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.towerscope.ar.network.ChannelPlanner
import com.towerscope.ar.network.ConnectionSnapshotCollector
import com.towerscope.ar.network.InterferenceLevel
import com.towerscope.ar.network.TestResultExport
import com.towerscope.ar.network.WifiChannelAnalysis
import com.towerscope.ar.network.WifiLinkStatus
import com.towerscope.ar.network.WifiMonitor
import com.towerscope.ar.network.WifiScanAp
import com.towerscope.ar.ui.NetworkTopologyBinder
import com.towerscope.ar.ui.ScreenHeaderView
import com.towerscope.ar.ui.SystemBars
import com.towerscope.ar.ui.WifiScanAdapter
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Field Wi‑Fi RSSI monitor: live channel, overlapping APs, interference hints
 * and a channel plan built from the last scan.
 */
class WifiMonitorActivity : AppCompatActivity() {

    private lateinit var monitor: WifiMonitor
    private lateinit var ssidLabel: TextView
    private lateinit var rssiLabel: TextView
    private lateinit var qualityLabel: TextView
    private lateinit var metaLabel: TextView
    private lateinit var channelLiveLabel: TextView
    private lateinit var overlapSummary: TextView
    private lateinit var interferenceLevel: TextView
    private lateinit var interferenceHints: TextView
    private lateinit var plannerStatus: TextView
    private lateinit var plannerResult: TextView
    private lateinit var scanStatus: TextView
    private lateinit var scanAdapter: WifiScanAdapter
    private lateinit var scanButton: MaterialButton
    private lateinit var factorSpectrum: View
    private lateinit var factorRadio: View
    private lateinit var factorChannel: View
    private lateinit var topologyRoot: View
    private var topologyJob: Job? = null
    private var topologyPublicIpv4: String? = null
    private var publicIpRequested = false
    private var scanJob: Job? = null
    private var latestScan: List<WifiScanAp> = emptyList()
    private var lastPlannerReport = ""

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val nearbyOk = result[Manifest.permission.NEARBY_WIFI_DEVICES] == true
        val fineOk = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
        if (nearbyOk || fineOk) {
            startScan()
        } else {
            scanStatus.text = "Wi‑Fi permission needed to scan nearby APs"
        }
        refreshLink()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_wifi_monitor)
        SystemBars.apply(findViewById(R.id.wifiRoot))
        monitor = WifiMonitor(this)

        ssidLabel = findViewById(R.id.wifiSsid)
        rssiLabel = findViewById(R.id.wifiRssi)
        qualityLabel = findViewById(R.id.wifiQuality)
        metaLabel = findViewById(R.id.wifiMeta)
        channelLiveLabel = findViewById(R.id.wifiChannelLive)
        overlapSummary = findViewById(R.id.wifiOverlapSummary)
        interferenceLevel = findViewById(R.id.wifiInterferenceLevel)
        interferenceHints = findViewById(R.id.wifiInterferenceHints)
        plannerStatus = findViewById(R.id.wifiPlannerStatus)
        plannerResult = findViewById(R.id.wifiPlannerResult)
        scanStatus = findViewById(R.id.wifiScanStatus)
        scanButton = findViewById(R.id.wifiScanButton)
        factorSpectrum = findViewById(R.id.wifiFactorSpectrum)
        factorRadio = findViewById(R.id.wifiFactorRadio)
        factorChannel = findViewById(R.id.wifiFactorChannel)
        topologyRoot = findViewById(R.id.wifiTopology)

        scanAdapter = WifiScanAdapter()
        findViewById<RecyclerView>(R.id.wifiScanList).apply {
            layoutManager = LinearLayoutManager(this@WifiMonitorActivity)
            adapter = scanAdapter
            itemAnimator = null
        }

        scanButton.setOnClickListener { ensureScanPermissionAndStart() }
        findViewById<MaterialButton>(R.id.wifiBackButton).setOnClickListener { finish() }
        findViewById<ScreenHeaderView>(R.id.screenHeader).action.setOnClickListener { share() }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (isActive) {
                    refreshLink()
                    delay(1_000L)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        refreshLink()
        refreshTopology(fetchPublicIp = true)
        if (hasScanPermission()) {
            startScan()
        }
    }

    override fun onStop() {
        scanJob?.cancel()
        scanJob = null
        topologyJob?.cancel()
        topologyJob = null
        super.onStop()
    }

    /**
     * The path card only changes when the link does, so it is refreshed on start
     * and after each scan instead of from the one-second link tick. The public IP
     * costs a network round trip, so it is looked up once per screen open and
     * reused by the later refreshes.
     */
    private fun refreshTopology(fetchPublicIp: Boolean = false) {
        val shouldFetchPublicIp = fetchPublicIp && !publicIpRequested
        if (shouldFetchPublicIp) publicIpRequested = true
        topologyJob?.cancel()
        topologyJob = lifecycleScope.launch {
            val snapshot = ConnectionSnapshotCollector.collect(
                this@WifiMonitorActivity,
                fetchPublicIp = shouldFetchPublicIp
            )
            snapshot.publicIpv4?.let { topologyPublicIpv4 = it }
            NetworkTopologyBinder.bind(
                topologyRoot,
                snapshot.copy(publicIpv4 = snapshot.publicIpv4 ?: topologyPublicIpv4)
            )
        }
    }

    private fun refreshLink() {
        val link = monitor.currentLink()
        ssidLabel.text = when {
            !link.connected -> "Not connected"
            link.ssid != null -> link.ssid
            else -> "Connected (SSID hidden)"
        }
        val rssi = link.rssiDbm
        rssiLabel.text = if (rssi != null) {
            String.format(Locale.US, "%d dBm", rssi)
        } else {
            "—"
        }
        rssiLabel.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    rssi == null -> R.color.text_muted
                    rssi >= -60 -> R.color.accent_teal
                    rssi >= -75 -> R.color.accent_yellow
                    else -> R.color.chip_poor
                }
            )
        )
        qualityLabel.text = monitor.signalQualityLabel(rssi)
        qualityLabel.setTextColor(
            ContextCompat.getColor(
                this,
                when {
                    rssi == null -> R.color.text_muted
                    rssi >= -60 -> R.color.status_clear
                    rssi >= -75 -> R.color.accent_yellow
                    else -> R.color.chip_poor
                }
            )
        )
        val speed = link.linkSpeedMbps?.let { "$it Mbps" } ?: "—"
        val band = link.band ?: "—"
        metaLabel.text = "Link  $speed  ·  Band  $band"
        channelLiveLabel.text = when {
            link.channel != null && link.frequencyMhz != null ->
                String.format(
                    Locale.US,
                    "Channel  %d  ·  %d MHz  ·  %s",
                    link.channel,
                    link.frequencyMhz,
                    link.band ?: ""
                )
            else -> "Channel  —"
        }

        val annotated = monitor.annotateScan(link, latestScan)
        val analysis = monitor.analyzeChannels(link, annotated)
        overlapSummary.text = analysis.overlapSummary
        interferenceLevel.text =
            "RF risk  ${WifiMonitor.interferenceLabel(analysis.interferenceLevel)}"
        interferenceLevel.setTextColor(
            ContextCompat.getColor(
                this,
                when (analysis.interferenceLevel) {
                    InterferenceLevel.LOW -> R.color.status_clear
                    InterferenceLevel.MODERATE -> R.color.accent_yellow
                    InterferenceLevel.HIGH -> R.color.chip_poor
                    InterferenceLevel.UNKNOWN -> R.color.text_muted
                }
            )
        )
        interferenceHints.text = analysis.interferenceHints.joinToString("\n")
        interferenceHints.isVisible = analysis.interferenceHints.isNotEmpty()
        updateFactorCards(link, analysis)
        updateChannelPlanner(annotated)
    }

    private fun updateFactorCards(link: WifiLinkStatus, analysis: WifiChannelAnalysis) {
        val band = link.band ?: "—"
        val channel = link.channel?.toString() ?: "—"
        val freq = link.frequencyMhz?.let { "$it MHz" } ?: "—"
        bindFactor(
            factorSpectrum,
            getString(R.string.wifi_factor_spectrum),
            "Wi‑Fi band  $band\nChannel width  $freq",
            link.connected && link.band != null
        )
        val rssi = link.rssiDbm
        val signalLine = rssi?.let { String.format(Locale.US, "Signal  %d dBm", it) } ?: "Signal  —"
        bindFactor(
            factorRadio,
            getString(R.string.wifi_factor_radio),
            "Link  ${link.linkSpeedMbps ?: "—"} Mbps\n$signalLine",
            rssi != null && rssi >= -75
        )
        bindFactor(
            factorChannel,
            getString(R.string.wifi_factor_channel),
            "Channel  $channel\n${analysis.overlapSummary}",
            analysis.interferenceLevel != InterferenceLevel.HIGH
        )
    }

    private fun bindFactor(root: View, title: String, body: String, ok: Boolean) {
        root.findViewById<TextView>(R.id.wifiFactorTitle).text = title
        root.findViewById<TextView>(R.id.wifiFactorBody).text = body
        root.findViewById<TextView>(R.id.wifiFactorCheck).isVisible = ok
    }

    private fun updateChannelPlanner(scan: List<WifiScanAp>) {
        if (scan.isEmpty()) {
            plannerStatus.setText(R.string.wifi_planner_waiting)
            plannerResult.text = "—"
            lastPlannerReport = ""
            return
        }
        val report = ChannelPlanner.analyze(scan)
        lastPlannerReport = ChannelPlanner.formatReport(report)
        plannerResult.text = lastPlannerReport
        val best = report.best5 ?: report.best24 ?: report.best6
        plannerStatus.text = best?.let {
            "Best: ch ${it.channel} (${it.band})"
        } ?: getString(R.string.wifi_planner_waiting)
    }

    private fun share() {
        if (lastPlannerReport.isBlank()) return
        val link = monitor.currentLink()
        val header = buildString {
            append("Connected: ")
            append(ssidLabel.text)
            append("  ·  ")
            append(rssiLabel.text)
            if (link.channel != null) {
                append("  ·  ch ")
                append(link.channel)
            }
        }
        TestResultExport.shareText(
            this,
            "Wi‑Fi survey",
            "$header\n\n$lastPlannerReport"
        )
    }

    private fun ensureScanPermissionAndStart() {
        if (hasScanPermission()) {
            startScan()
            return
        }
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.NEARBY_WIFI_DEVICES,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        )
    }

    private fun hasScanPermission(): Boolean {
        val nearby = ContextCompat.checkSelfPermission(
            this, Manifest.permission.NEARBY_WIFI_DEVICES
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return nearby || fine
    }

    private fun startScan() {
        scanJob?.cancel()
        scanStatus.text = "Scanning…"
        scanButton.isEnabled = false
        val started = monitor.startScan()
        if (!started) {
            scanStatus.text = "Scan throttled — showing last results"
            val link = monitor.currentLink()
            latestScan = monitor.annotateScan(link, monitor.latestScanResults())
            renderScanRows(latestScan)
            refreshLink()
            scanButton.isEnabled = true
        }
        scanJob = lifecycleScope.launch {
            monitor.scanUpdates().collect { results ->
                val link = monitor.currentLink()
                latestScan = monitor.annotateScan(link, results)
                renderScanRows(latestScan)
                refreshLink()
                refreshTopology()
                val overlap = latestScan.count { it.overlapWithActive }
                scanStatus.text = if (latestScan.isEmpty()) {
                    "No APs found — try again outdoors / near CPE"
                } else {
                    "${latestScan.size} APs · $overlap overlapping your channel"
                }
                scanButton.isEnabled = true
            }
        }
    }

    private fun renderScanRows(results: List<WifiScanAp>) {
        scanAdapter.submitList(WifiScanAdapter.sortForDisplay(results))
    }
}
