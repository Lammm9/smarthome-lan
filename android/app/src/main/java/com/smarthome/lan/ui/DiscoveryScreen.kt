package com.smarthome.lan.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uniffi.smarthome_ffi.DiscoveredDeviceFfi

@Composable
fun DiscoveryScreen(
    strings: AppStrings,
    defaultSubnets: List<String>,
    isScanning: Boolean,
    hasScanned: Boolean,
    lastError: String?,
    discovered: List<DiscoveredDeviceFfi>,
    onScan: (String) -> Unit,
    onConfigure: (DiscoveredDeviceFfi) -> Unit,
) {
    var cidr by remember(defaultSubnets) { mutableStateOf(defaultSubnets.firstOrNull() ?: "192.168.1.0/24") }
    var subnetMenuOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text(strings.discoverTitle, style = MaterialTheme.typography.titleLarge)
        Text(
            strings.discoverDesc,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )

        OutlinedTextField(
            value = cidr,
            onValueChange = { cidr = it },
            label = { Text(strings.subnetLabel) },
            modifier = Modifier.fillMaxWidth(),
        )

        Row(Modifier.padding(top = 4.dp)) {
            TextButton(onClick = { subnetMenuOpen = true }, enabled = defaultSubnets.isNotEmpty()) {
                Text(strings.useDetectedSubnet)
            }
            DropdownMenu(expanded = subnetMenuOpen, onDismissRequest = { subnetMenuOpen = false }) {
                defaultSubnets.forEach { s ->
                    DropdownMenuItem(text = { Text(s) }, onClick = { cidr = s; subnetMenuOpen = false })
                }
            }
        }

        Button(
            onClick = { onScan(cidr) },
            enabled = !isScanning,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Text(if (isScanning) strings.scanning else strings.scanNow)
        }

        if (isScanning) {
            CircularProgressIndicator(modifier = Modifier.padding(top = 16.dp))
        }

        if (!lastError.isNullOrBlank()) {
            Text(
                "${strings.errorPrefix}$lastError",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 12.dp),
            )
        } else if (!isScanning && hasScanned && discovered.isEmpty()) {
            Text(
                strings.noDevicesFound(cidr),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 12.dp),
            )
        }

        LazyColumn(Modifier.padding(top = 12.dp)) {
            items(discovered) { device ->
                ListItem(
                    headlineContent = { Text(device.ip) },
                    supportingContent = {
                        Text(
                            listOfNotNull(
                                device.kind,
                                device.deviceId,
                                device.version?.let { "v$it" },
                            ).joinToString(" · "),
                        )
                    },
                    trailingContent = {
                        TextButton(onClick = { onConfigure(device) }) { Text(strings.configure) }
                    },
                )
            }
        }
    }
}
