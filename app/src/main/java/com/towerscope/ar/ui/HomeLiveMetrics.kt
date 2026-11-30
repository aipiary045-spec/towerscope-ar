package com.towerscope.ar.ui

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.towerscope.ar.R
import com.towerscope.ar.network.ConnectionSnapshotCollector
import com.towerscope.ar.network.NetworkSession
import com.towerscope.ar.network.PingMonitor
import com.towerscope.ar.network.WifiLinkStatus
import com.towerscope.ar.network.WifiMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Binds the three compact tiles on the home dashboard: current Wi-Fi link,
 * a single internet probe and the last saved speed run.
 */
object HomeLiveMetrics {

    private const val PING_HOST = "1.1.1.1"
    private const val PING_TIMEOUT_MS = 1_200

    /**
     * A probe launches a process and waits on the network, so the tile keeps the
     * last answer for a while instead of paying for one on every dashboard tick.
     * A failed probe is retried sooner so a recovered link shows up quickly.
     */
    private const val PING_FRESH_MS = 15_000L
    private const val PING_RETRY_MS = 5_000L

    private var lastPingAtMs: Long? = null
    private var lastPingMs: Double? = null

    /**
     * The speed tile only asks whether the link is usable, so it never needs a
     * whole connection snapshot. Hold the answer for a while rather than
     * asking ConnectivityManager on every dashboard tick.
     */
    private const val ONLINE_FRESH_MS = 15_000L
    private const val ONLINE_RETRY_MS = 5_000L

    private var lastOnlineAtMs: Long? = null
    private var lastOnline: Boolean? = null

    data class MetricViews(
        val label: TextView,
        val hero: TextView,
        val meta: TextView
    )

    fun views(root: View, tileId: Int): MetricViews {
        val tile = root.findViewById<View>(tileId)
        return MetricViews(
            label = tile.findViewById(R.id.homeMetricLabel),
            hero = tile.findViewById(R.id.homeMetricHero),
            meta = tile.findViewById(R.id.homeMetricMeta)
        )
    }

    suspend fun refresh(
        context: Context,
        wifiMonitor: WifiMonitor,
        wifi: MetricViews,
        internet: MetricViews,
        speed: MetricViews
    ) {
        bindWifi(context, wifiMonitor, wifiMonitor.currentLink(), wifi)
        bindInternet(context, latestLatency(), internet)
        val snapshot = NetworkSession.lastSpeedSnapshot(context)
        bindSpeed(
            context = context,
            snapshot = snapshot,
            ageMs = NetworkSession.speedSnapshotAgeMs(context),
            online = latestOnline(context),
            views = speed
        )
    }

    private suspend fun latestLatency(): Double? {
        val lastAt = lastPingAtMs
        val freshMs = if (lastPingMs != null) PING_FRESH_MS else PING_RETRY_MS
        if (lastAt != null && SystemClock.elapsedRealtime() - lastAt < freshMs) {
            return lastPingMs
        }
        val probed = withContext(Dispatchers.IO) {
            PingMonitor.icmpProbe(PING_HOST, PING_TIMEOUT_MS)
        }
        lastPingAtMs = SystemClock.elapsedRealtime()
        lastPingMs = probed
        return probed
    }

    private suspend fun latestOnline(context: Context): Boolean {
        val lastAt = lastOnlineAtMs
        val cached = lastOnline
        if (lastAt != null && cached != null) {
            val freshMs = if (cached) ONLINE_FRESH_MS else ONLINE_RETRY_MS
            if (SystemClock.elapsedRealtime() - lastAt < freshMs) {
                return cached
            }
        }
        val online = withContext(Dispatchers.IO) {
            ConnectionSnapshotCollector.isOnline(context)
        }
        lastOnlineAtMs = SystemClock.elapsedRealtime()
        lastOnline = online
        return online
    }

    private fun bindWifi(
        context: Context,
        monitor: WifiMonitor,
        link: WifiLinkStatus,
        views: MetricViews
    ) {
        views.label.setText(R.string.home_metric_wifi)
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
        val ssid = link.ssid
            ?: context.getString(
                if (link.connected) R.string.home_wifi_hidden else R.string.home_wifi_not_connected
            )
        val channel = link.channel?.let { ch ->
            context.getString(R.string.home_wifi_channel, ch, link.band ?: "—")
        }
        views.meta.text = listOfNotNull(monitor.signalQualityLabel(rssi), channel, ssid)
            .joinToString("\n")
    }

    private fun bindInternet(context: Context, latencyMs: Double?, views: MetricViews) {
        views.label.setText(R.string.home_metric_internet)
        if (latencyMs != null) {
            views.hero.text = String.format(Locale.US, "%.0f ms", latencyMs)
            views.hero.setTextColor(ContextCompat.getColor(context, R.color.status_clear))
        } else {
            views.hero.text = context.getString(R.string.hub_preview_ping_failed)
            views.hero.setTextColor(ContextCompat.getColor(context, R.color.status_blocked))
        }
        views.meta.text = context.getString(R.string.hub_preview_ping_to, PING_HOST)
    }

    private fun bindSpeed(
        context: Context,
        snapshot: NetworkSession.SpeedSnapshot?,
        ageMs: Long?,
        online: Boolean,
        views: MetricViews
    ) {
        views.label.setText(R.string.home_metric_speed)
        if (snapshot != null) {
            val age = RelativeAge.label(ageMs)
            views.hero.text = String.format(Locale.US, "%.0f Mbps", snapshot.downloadMbps)
            // A saved run stays on screen, but a stale one is dimmed so the
            // number is not mistaken for the current link speed.
            views.hero.setTextColor(
                ContextCompat.getColor(
                    context,
                    if (online) R.color.status_clear else R.color.text_muted
                )
            )
            views.meta.text = if (online) {
                listOfNotNull(
                    String.format(
                        Locale.US,
                        "%.0f↑ · %.0f ms",
                        snapshot.uploadMbps,
                        snapshot.latencyMs
                    ),
                    age
                ).joinToString(" · ")
            } else {
                context.getString(R.string.home_speed_offline_meta, age ?: "—")
            }
        } else {
            views.hero.text = if (online) {
                "—"
            } else {
                context.getString(R.string.hub_preview_offline)
            }
            views.hero.setTextColor(ContextCompat.getColor(context, R.color.text_muted))
            views.meta.text = context.getString(R.string.hub_preview_speed_none)
        }
    }
}
