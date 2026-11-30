package com.towerscope.ar

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.towerscope.ar.network.WifiMonitor
import com.towerscope.ar.ui.BottomNav
import com.towerscope.ar.ui.BottomNavTab
import com.towerscope.ar.ui.HubPreviews
import com.towerscope.ar.ui.SwipeRefreshHelper
import com.towerscope.ar.ui.SystemBars
import kotlinx.coroutines.launch

class NetworkHubActivity : AppCompatActivity() {

    private lateinit var connectionPreview: HubPreviews.PreviewViews
    private lateinit var wifiPreview: HubPreviews.PreviewViews
    private lateinit var internetPreview: HubPreviews.PreviewViews

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_network_hub)
        SystemBars.apply(
            root = findViewById(R.id.networkHubRoot),
            alsoBottom = findViewById(R.id.networkBottomNav)
        )
        BottomNav.bind(this, BottomNavTab.NETWORK)

        findViewById<TextView>(R.id.hubSectionLive).setText(R.string.hub_section_live)
        findViewById<TextView>(R.id.hubSectionChecks).setText(R.string.hub_section_field_checks)

        val root = findViewById<View>(R.id.networkHubRoot)
        connectionPreview = HubPreviews.views(root, R.id.hubConnectionPreview)
        wifiPreview = HubPreviews.views(root, R.id.hubWifiPreview)
        internetPreview = HubPreviews.views(root, R.id.hubInternetPreview)

        bindTile(
            rowId = R.id.hubWifiRow,
            icon = R.drawable.ic_wifi_signal,
            title = R.string.home_job_wifi,
            subtitle = R.string.home_job_wifi_sub
        ) { startActivity(Intent(this, WifiMonitorActivity::class.java)) }

        bindTile(
            rowId = R.id.hubChannelRow,
            icon = R.drawable.ic_layers,
            title = R.string.home_job_channel_plan,
            subtitle = R.string.home_job_channel_plan_sub
        ) { startActivity(Intent(this, ChannelPlannerActivity::class.java)) }

        bindTile(
            rowId = R.id.hubSpeedRow,
            icon = R.drawable.ic_speed_test,
            title = R.string.home_job_speed,
            subtitle = R.string.home_job_speed_sub
        ) { startActivity(Intent(this, SpeedTestActivity::class.java)) }

        bindTile(
            rowId = R.id.hubPingRow,
            icon = R.drawable.ic_ping_graph,
            title = R.string.home_job_ping,
            subtitle = R.string.home_job_ping_sub
        ) { startActivity(Intent(this, PingMonitorActivity::class.java)) }

        bindTile(
            rowId = R.id.hubLanRow,
            icon = R.drawable.ic_subnet_scan,
            title = R.string.home_job_lan_scan,
            subtitle = R.string.home_job_lan_scan_sub
        ) { startActivity(Intent(this, LanScannerActivity::class.java)) }

        bindTile(
            rowId = R.id.hubDnsRow,
            icon = R.drawable.ic_dns_lookup,
            title = R.string.home_job_dns,
            subtitle = R.string.home_job_dns_sub
        ) { startActivity(Intent(this, DnsLookupActivity::class.java)) }

        bindTile(
            rowId = R.id.hubTraceRow,
            icon = R.drawable.ic_traceroute,
            title = R.string.home_job_traceroute,
            subtitle = R.string.home_job_traceroute_sub
        ) { startActivity(Intent(this, TraceRouteActivity::class.java)) }

        bindTile(
            rowId = R.id.hubBandwidthRow,
            icon = R.drawable.ic_bandwidth,
            title = R.string.home_job_bandwidth,
            subtitle = R.string.home_job_bandwidth_sub
        ) { startActivity(Intent(this, BandwidthMonitorActivity::class.java)) }

        bindTile(
            rowId = R.id.hubDiagnoseRow,
            icon = R.drawable.ic_network_diagnose,
            title = R.string.home_job_diagnose,
            subtitle = R.string.home_job_diagnose_sub
        ) { startActivity(Intent(this, NetworkDiagnoseActivity::class.java)) }

        bindTile(
            rowId = R.id.hubSnapshotRow,
            icon = R.drawable.ic_network_diagnose,
            title = R.string.home_job_snapshot,
            subtitle = R.string.home_job_snapshot_sub
        ) { startActivity(Intent(this, ConnectionSnapshotActivity::class.java)) }

        bindTile(
            rowId = R.id.hubWalkRow,
            icon = R.drawable.ic_wifi_signal,
            title = R.string.home_job_signal_walk,
            subtitle = R.string.home_job_signal_walk_sub
        ) { startActivity(Intent(this, SignalWalkActivity::class.java)) }

        // A pull is the explicit ask for fresh data, so it rescans and probes.
        SwipeRefreshHelper.bind(
            swipeRefresh = findViewById(R.id.networkHubSwipeRefresh),
            scope = lifecycleScope
        ) { refreshPreviews(probeInternet = true, rescanWifi = true) }
    }

    override fun onStart() {
        super.onStart()
        // Opening the hub stays cheap: cached scan, no ping.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                refreshPreviews(probeInternet = false, rescanWifi = false)
            }
        }
    }

    private suspend fun refreshPreviews(probeInternet: Boolean, rescanWifi: Boolean) {
        HubPreviews.refresh(
            context = this,
            wifiMonitor = WifiMonitor(this),
            connection = connectionPreview,
            wifi = wifiPreview,
            internet = internetPreview,
            probeInternet = probeInternet,
            rescanWifi = rescanWifi
        )
    }

    private fun bindTile(
        rowId: Int,
        icon: Int,
        title: Int,
        subtitle: Int,
        onClick: () -> Unit
    ) {
        val row = findViewById<View>(rowId)
        row.findViewById<ImageView>(R.id.hubToolIcon).setImageResource(icon)
        row.findViewById<TextView>(R.id.hubToolTitle).setText(title)
        row.findViewById<TextView>(R.id.hubToolSubtitle).setText(subtitle)
        row.setOnClickListener { onClick() }
    }
}
