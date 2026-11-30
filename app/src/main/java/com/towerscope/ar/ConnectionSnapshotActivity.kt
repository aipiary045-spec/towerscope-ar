package com.towerscope.ar

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.towerscope.ar.network.ConnectionSnapshotCollector
import com.towerscope.ar.network.TestResultExport
import com.towerscope.ar.ui.ScreenHeaderView
import com.towerscope.ar.ui.SystemBars
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * One-shot readout of how this device is connected: link, signal, IP, DNS, MTU.
 */
class ConnectionSnapshotActivity : AppCompatActivity() {

    private lateinit var detailView: TextView
    private lateinit var statusView: TextView
    private lateinit var linkValue: TextView
    private lateinit var signalValue: TextView
    private lateinit var localValue: TextView
    private lateinit var gatewayValue: TextView
    private var lastReport: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_connection_snapshot)
        SystemBars.apply(findViewById(R.id.connectionRoot))

        detailView = findViewById(R.id.connectionDetail)
        statusView = findViewById(R.id.connectionStatus)
        linkValue = findViewById(R.id.connectionLinkValue)
        signalValue = findViewById(R.id.connectionSignalValue)
        localValue = findViewById(R.id.connectionLocalValue)
        gatewayValue = findViewById(R.id.connectionGatewayValue)

        findViewById<MaterialButton>(R.id.connectionRefreshButton).setOnClickListener { refresh() }
        findViewById<ScreenHeaderView>(R.id.screenHeader).action.setOnClickListener { share() }
        refresh()
    }

    private fun refresh() {
        statusView.text = getString(R.string.connection_refreshing)
        lifecycleScope.launch {
            val snapshot = ConnectionSnapshotCollector.collect(this@ConnectionSnapshotActivity)
            lastReport = ConnectionSnapshotCollector.format(snapshot)
            detailView.text = lastReport
            linkValue.text = snapshot.linkType
            signalValue.text = snapshot.wifiRssiDbm?.let { dbm ->
                snapshot.wifiChannel?.let { channel ->
                    String.format(Locale.US, "%d dBm · ch %d", dbm, channel)
                } ?: String.format(Locale.US, "%d dBm", dbm)
            } ?: "—"
            localValue.text = snapshot.localIpv4 ?: "—"
            gatewayValue.text = snapshot.gatewayIpv4 ?: "—"
            statusView.text = if (snapshot.isConnected) {
                getString(
                    R.string.connection_connected,
                    snapshot.linkType,
                    if (snapshot.isValidated) {
                        getString(R.string.connection_validated)
                    } else {
                        getString(R.string.connection_unvalidated)
                    }
                )
            } else {
                getString(R.string.connection_disconnected)
            }
        }
    }

    private fun share() {
        if (lastReport.isNotBlank()) {
            TestResultExport.shareText(
                this,
                getString(R.string.connection_share_subject),
                lastReport
            )
        }
    }
}
