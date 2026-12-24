package com.smarthome.lan.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SignalWifi4Bar
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uniffi.smarthome_ffi.WifiRepeaterSnapshot

/**
 * Read-mostly status card for a Wi-Fi repeater/extender: uplink state,
 * connected client count and signal strength, as reported locally by the
 * device's own Tuya/miIO status DPs — never from a cloud "my devices" API.
 */
@Composable
fun WifiRepeaterCard(name: String, room: String, snapshot: WifiRepeaterSnapshot?, online: Boolean) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Router, contentDescription = null)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(room, style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            ) {
                Text(snapshot?.ssid ?: "SSID unknown", style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.SignalWifi4Bar, contentDescription = "Signal")
                    Text(
                        snapshot?.signalStrengthDbm?.let { "$it dBm" } ?: "—",
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }

            Text(
                text = buildString {
                    append(if (snapshot?.uplinkConnected == true) "Uplink connected" else "Uplink down")
                    snapshot?.connectedClients?.let { append("  ·  $it client${if (it == 1u) "" else "s"}") }
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )

            if (!online) {
                Text(
                    "Unreachable on LAN",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
