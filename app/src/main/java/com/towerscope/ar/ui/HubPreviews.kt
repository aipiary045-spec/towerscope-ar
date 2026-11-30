package com.towerscope.ar.ui

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.towerscope.ar.R
import com.towerscope.ar.network.ConnectionSnapshot
import com.towerscope.ar.network.ConnectionSnapshotCollector
import com.towerscope.ar.network.InterferenceLevel
import com.towerscope.ar.network.NetworkSession
import com.towerscope.ar.network.PingMonitor
import com.towerscope.ar.network.WifiChannelAnalysis
import com.towerscope.ar.network.WifiLinkStatus
import com.towerscope.ar.network.WifiMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Live preview cards at the top of the network hub: the current link, the Wi-Fi
 * signal with its interference estimate, and internet reachability.
 *
 * Opening the hub only reads state: it reuses the last Wi-Fi scan instead of
 * kicking a new one, and leaves the ping card asking for a pull. Both expensive
 * steps run when the user actually pulls to refresh.
 */
object HubPreviews {

    private const val PING_HOST = "1.1.1.1"
    private const val PING_TIMEOUT_MS = 1_200

    data class PreviewViews(
        val label: TextView,
        val hero: TextView,
        val meta: TextView,
        val detail: TextView
    )

    fun views(root: View, previewId: Int): PreviewViews {
        val card = root.findViewById<View>(previewId)
        return PreviewViews(
            label = card.findViewById(R.id.hubPreviewLabel),
            hero = card.findViewById(R.id.hubPreviewHero),
            meta = card.findViewById(R.id.hubPreviewMeta),
            detail = card.findViewById(R.id.hubPreviewDetail)
        )
    }

    suspend fun refresh(
        context: Context,
        wifiMonitor: WifiMonitor,
        connection: PreviewViews,
        wifi: PreviewViews,
        internet: PreviewViews,
        probeInternet: Boolean = false,
        rescanWifi: Boolean = false
    ) {
        val snapshot = withContext(Dispatchers.IO) {
            ConnectionSnapshotCollector.collect(context, fetchPublicIp = false)
        }
        bindConnection(context, snapshot, connection)

        val link = wifiMonitor.currentLink()
        if (rescanWifi) wifiMonitor.startScan()
        // Without a rescan this is the cached result set, so opening the hub
        // never triggers a scan (Android throttles them to four per two minutes).
        val analysis = wifiMonitor.analyzeChannels(
            link,
            wifiMonitor.annotateScan(link, wifiMonitor.latestScanResults())
        )
        bindWifi(context, wifiMonitor, link, analysis, wifi)

        if (probeInternet) {
            val latency = withContext(Dispatchers.IO) {
                PingMonitor.icmpProbe(PING_HOST, PING_TIMEOUT_MS)
            }
            bindInternet(context, latency, NetworkSession.lastSpeedSnapshot(context), internet)
        } else {
            bindInternetIdle(context, NetworkSession.lastSpeedSnapshot(context), internet)
        }
    }

    private fun bindConnection(context: Context, snapshot: ConnectionSnapshot, views: PreviewViews) {
        views.label.setText(R.string.hub_preview_connection_label)
        views.hero.text = when {
            snapshot.isValidated -> context.getString(R.string.hub_preview_online)
            snapshot.isConnected -> context.getString(R.string.hub_preview_limited)
            else -> context.getString(R.string.hub_preview_offline)
        }
        views.hero.setTextColor(
            ContextCompat.getColor(
                context,
                when {
                    snapshot.isValidated -> R.color.status_clear
                    snapshot.isConnected -> R.color.accent_yellow
                    else -> R.color.status_blocked
                }
            )
        )
        views.meta.isVisible = true
        views.meta.text = snapshot.linkType
        views.detail.text = buildString {
            snapshot.localIpv4?.let { append(context.getString(R.string.hub_preview_device_ip, it)) }
            snapshot.gatewayIpv4?.let {
                if (isNotEmpty()) append('\n')
                append(context.getString(R.string.hub_preview_gateway_ip, it))
            }
            if (snapshot.dnsServers.isNotEmpty()) {
                if (isNotEmpty()) append('\n')
                append(
                    context.getString(
                        R.string.hub_preview_dns,
                        snapshot.dnsServers.take(2).joinToString(", ")
                    )
                )
            }
            if (isEmpty()) append(context.getString(R.string.hub_preview_connection_empty))
        }
    }

    private fun bindWifi(
        context: Context,
        monitor: WifiMonitor,
        link: WifiLinkStatus,
        analysis: WifiChannelAnalysis,
        views: PreviewViews
    ) {
        views.label.setText(R.string.hub_preview_wifi_label)
        val rssi = link.rssiDbm
        views.hero.text = when {
            rssi != null -> String.format(Locale.US, "%d dBm", rssi)
            !link.connected -> context.getString(R.string.hub_preview_wifi_off)
            else -> "—"
        }
        views.hero.setTextColor(
            ContextCompat.getColor(
                context,
                when {
                    rssi == null -> R.color.text_muted
                    rssi >= -60 -> R.color.status_clear
                    rssi >= -75 -> R.color.accent_yellow
                    else -> R.color.status_blocked
                }
            )
        )
        views.meta.isVisible = true
        views.meta.text = context.getString(
            R.string.hub_preview_interference_label,
            WifiMonitor.interferenceLabel(analysis.interferenceLevel)
        )
        views.meta.setTextColor(
            ContextCompat.getColor(
                context,
                when (analysis.interferenceLevel) {
                    InterferenceLevel.LOW -> R.color.status_clear
                    InterferenceLevel.MODERATE -> R.color.accent_yellow
                    InterferenceLevel.HIGH -> R.color.chip_poor
                    InterferenceLevel.UNKNOWN -> R.color.text_muted
                }
            )
        )
        views.detail.text = buildString {
            append(monitor.signalQualityLabel(rssi))
            append('\n')
            append(
                link.ssid ?: context.getString(
                    if (link.connected) R.string.home_wifi_hidden else R.string.home_wifi_not_connected
                )
            )
            link.channel?.let { ch ->
                append('\n')
                append(context.getString(R.string.home_wifi_channel, ch, link.band ?: "—"))
            }
            link.linkSpeedMbps?.let { speed ->
                append('\n')
                append(context.getString(R.string.hub_preview_link_speed, speed))
            }
            analysis.interferenceHints.firstOrNull()?.let {
                append('\n')
                append(it)
            }
        }
    }

    private fun bindInternet(
        context: Context,
        latencyMs: Double?,
        speed: NetworkSession.SpeedSnapshot?,
        views: PreviewViews
    ) {
        views.label.setText(R.string.hub_preview_internet_label)
        if (latencyMs != null) {
            views.hero.text = String.format(Locale.US, "%.0f ms", latencyMs)
            views.hero.setTextColor(ContextCompat.getColor(context, R.color.status_clear))
        } else {
            views.hero.text = context.getString(R.string.hub_preview_ping_failed)
            views.hero.setTextColor(ContextCompat.getColor(context, R.color.status_blocked))
        }
        views.meta.isVisible = true
        views.meta.text = context.getString(R.string.hub_preview_ping_to, PING_HOST)
        views.detail.text = speedDetail(context, speed)
    }

    /** No probe ran: keep the last speed run and say how to get a latency reading. */
    private fun bindInternetIdle(
        context: Context,
        speed: NetworkSession.SpeedSnapshot?,
        views: PreviewViews
    ) {
        views.label.setText(R.string.hub_preview_internet_label)
        views.hero.text = "—"
        views.hero.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
        views.meta.isVisible = true
        views.meta.text = context.getString(R.string.hub_preview_ping_idle)
        views.detail.text = speedDetail(context, speed)
    }

    private fun speedDetail(context: Context, speed: NetworkSession.SpeedSnapshot?): String =
        if (speed != null) {
            context.getString(
                R.string.hub_preview_speed_detail,
                speed.downloadMbps,
                speed.uploadMbps,
                speed.latencyMs
            )
        } else {
            context.getString(R.string.hub_preview_speed_none)
        }
}
