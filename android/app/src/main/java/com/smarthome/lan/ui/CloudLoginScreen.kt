package com.smarthome.lan.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.smarthome.lan.cloud.CloudDevice
import com.smarthome.lan.cloud.TuyaCloudClient
import com.smarthome.lan.cloud.XiaomiCloudClient
import uniffi.smarthome_ffi.DeviceSnapshotFfi

@Composable
fun CloudLoginScreen(
    strings: AppStrings,
    onLangChange: (String) -> Unit,
    isFetching: Boolean,
    isQrPolling: Boolean,
    qrBitmap: Bitmap?,
    qrLoginUrl: String?,
    message: String?,
    cloudDevices: List<CloudDevice>,
    savedDevices: List<DeviceSnapshotFfi>,
    testLanStatus: String?,
    onStartXiaomiQrLogin: (region: String) -> Unit,
    onLoginTuya: (region: String, accessId: String, accessSecret: String, uidOrDeviceId: String) -> Unit,
    onImportDevice: (CloudDevice) -> Unit,
    onEditSavedDevice: (String) -> Unit,
    onRemoveDevice: (String) -> Unit,
    onClearAllDevices: () -> Unit,
    onTestLan: () -> Unit,
) {
    val context = LocalContext.current
    var provider by remember { mutableStateOf("xiaomi") }

    var miRegion by remember { mutableStateOf("sg") }
    var tuyaRegion by remember { mutableStateOf("us") }
    var tuyaAccessId by remember { mutableStateOf("") }
    var tuyaSecret by remember { mutableStateOf("") }
    var tuyaTarget by remember { mutableStateOf("") }
    var updateCheckMsg by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    strings.accountsTitle,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = strings.isVi,
                        onClick = {
                            context.getSharedPreferences("smarthome_prefs", Context.MODE_PRIVATE)
                                .edit().putString("lang", "vi").apply()
                            onLangChange("vi")
                        },
                        label = { Text("VI") },
                    )
                    FilterChip(
                        selected = !strings.isVi,
                        onClick = {
                            context.getSharedPreferences("smarthome_prefs", Context.MODE_PRIVATE)
                                .edit().putString("lang", "en").apply()
                            onLangChange("en")
                        },
                        label = { Text("EN") },
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = provider == "xiaomi",
                    onClick = { provider = "xiaomi" },
                    label = { Text("Xiaomi QR") },
                )
                FilterChip(
                    selected = provider == "tuya",
                    onClick = { provider = "tuya" },
                    label = { Text("Tuya OpenAPI") },
                )
            }
        }

        item {
            if (provider == "xiaomi") {
                OutlinedTextField(
                    value = miRegion,
                    onValueChange = { miRegion = it.trim().lowercase() },
                    label = { Text(strings.regionLabel(XiaomiCloudClient.REGIONS.joinToString("/"))) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onStartXiaomiQrLogin(miRegion) },
                    enabled = !isFetching,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text(
                        if (qrBitmap != null || isQrPolling) strings.qrRefreshBtn else strings.qrCreateBtn,
                    )
                }

                if (qrBitmap != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Xiaomi QR Code",
                            modifier = Modifier.size(220.dp),
                        )
                        if (!qrLoginUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(qrLoginUrl))
                                    runCatching { context.startActivity(intent) }
                                },
                            ) {
                                Text(strings.qrOpenLink)
                            }
                        }
                    }
                } else if (!qrLoginUrl.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(qrLoginUrl))
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    ) {
                        Text(strings.qrOpenLink)
                    }
                }
            } else {
                OutlinedTextField(
                    value = tuyaRegion,
                    onValueChange = { tuyaRegion = it.trim().lowercase() },
                    label = { Text(strings.regionLabel(TuyaCloudClient.REGIONS.joinToString("/") { it.first })) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tuyaAccessId,
                    onValueChange = { tuyaAccessId = it },
                    label = { Text("Access ID (Client ID)") },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = tuyaSecret,
                    onValueChange = { tuyaSecret = it },
                    label = { Text("Access Secret") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                OutlinedTextField(
                    value = tuyaTarget,
                    onValueChange = { tuyaTarget = it },
                    label = { Text(strings.tuyaTargetLabel) },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Button(
                    onClick = { onLoginTuya(tuyaRegion, tuyaAccessId, tuyaSecret, tuyaTarget) },
                    enabled = !isFetching && tuyaAccessId.isNotBlank() && tuyaSecret.isNotBlank() && tuyaTarget.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) {
                    Text(if (isFetching) strings.tuyaSyncing else strings.tuyaFetchBtn)
                }
            }
        }

        if (isFetching || isQrPolling) {
            item {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        if (isQrPolling) "  ${strings.qrWaiting}" else "  ${strings.processing}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        if (!message.isNullOrBlank()) {
            item { Text(message, style = MaterialTheme.typography.bodySmall) }
        }

        // Always-visible "Saved Accounts & Tokens" section
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(strings.savedSectionTitle, style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(onClick = onTestLan) {
                        Text(strings.testLan, maxLines = 1, softWrap = false)
                    }
                    TextButton(onClick = onClearAllDevices) {
                        Text(
                            strings.clearAll,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            if (!testLanStatus.isNullOrBlank()) {
                Text(
                    testLanStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (savedDevices.isEmpty() && cloudDevices.isEmpty()) {
            item {
                Text(
                    strings.noSavedDevices,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        } else if (savedDevices.isNotEmpty()) {
            items(savedDevices, key = { it.deviceId }) { d ->
                val tok = d.miioTokenHex
                val maskedTok = if (!tok.isNullOrBlank() && tok.length > 12) "${tok.take(6)}…${tok.takeLast(6)}" else tok
                ListItem(
                    headlineContent = { Text(d.name) },
                    supportingContent = {
                        Text(
                            buildString {
                                append(strings.categoryStrLabel(d.category))
                                if (!d.model.isNullOrBlank()) append(" · ${d.model}")
                                append("\nIP: ${d.ip} · DID: ${d.deviceId}")
                                if (!maskedTok.isNullOrBlank()) append("\nToken: $maskedTok")
                                append("\n")
                                append(if (d.online) strings.onlineLan else strings.offlineLan)
                            },
                        )
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(onClick = { onEditSavedDevice(d.deviceId) }) {
                                Text(strings.configure, maxLines = 1, softWrap = false)
                            }
                            TextButton(onClick = { onRemoveDevice(d.deviceId) }) {
                                Text(strings.delete, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                            }
                        }
                    },
                )
            }
        } else {
            items(cloudDevices, key = { it.id }) { device ->
                val tok = device.tokenOrKey
                val masked = if (tok.length > 12) "${tok.take(6)}…${tok.takeLast(6)}" else tok
                ListItem(
                    headlineContent = { Text(device.name) },
                    supportingContent = {
                        Text(
                            buildString {
                                append(device.protocol.uppercase())
                                if (device.modelOrCategory.isNotBlank()) append(" · ${device.modelOrCategory}")
                                if (device.ip.isNotBlank()) append("\nIP: ${device.ip}")
                                append(" · DID: ${device.id}")
                                append("\nToken: $masked")
                            },
                        )
                    },
                    trailingContent = {
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(onClick = { onImportDevice(device) }) {
                                Text(strings.save, maxLines = 1, softWrap = false)
                            }
                            TextButton(onClick = { onRemoveDevice(device.id) }) {
                                Text(strings.delete, color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                            }
                        }
                    },
                )
            }
        }

        // In-app Update Info
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            TuyaCloudCredentialsCard(context = context, isVi = strings.isVi)
        }

        // In-app Update Info
        item {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Card(modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(strings.appVersionTitle, style = MaterialTheme.typography.titleSmall)
                    Text("v0.3.0 (build 5)", style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        onClick = { updateCheckMsg = strings.upToDateMsg },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(strings.checkUpdateBtn)
                    }
                    if (!updateCheckMsg.isNullOrBlank()) {
                        Text(updateCheckMsg!!, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun TuyaCloudCredentialsCard(context: Context, isVi: Boolean) {
    val prefs = remember { context.getSharedPreferences("smarthome_prefs", Context.MODE_PRIVATE) }
    var accessId by remember { mutableStateOf(prefs.getString("tuya_access_id", "") ?: "") }
    var accessSecret by remember { mutableStateOf(prefs.getString("tuya_access_secret", "") ?: "") }
    var region by remember { mutableStateOf(prefs.getString("tuya_region", "sg") ?: "sg") }
    var savedMsg by remember { mutableStateOf<String?>(null) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (isVi) "Tuya Cloud (OpenAPI)" else "Tuya Cloud (OpenAPI)",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (isVi) {
                    "Lưu cục bộ thông tin Tuya Cloud để lấy local_key tự động trong phần cài đặt thiết bị Tuya."
                } else {
                    "Saved locally to auto-fetch local_key in Tuya device settings."
                },
                style = MaterialTheme.typography.bodySmall,
            )
            OutlinedTextField(
                value = accessId,
                onValueChange = { accessId = it; savedMsg = null },
                label = { Text("Access ID (Client ID)") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = accessSecret,
                onValueChange = { accessSecret = it; savedMsg = null },
                label = { Text("Access Secret") },
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = region,
                onValueChange = { region = it.trim().lowercase(); savedMsg = null },
                label = { Text(if (isVi) "Region (sg / us / eu / cn)" else "Region (sg / us / eu / cn)") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val cleanRegion = region.trim().lowercase().ifBlank { "sg" }
                    prefs.edit()
                        .putString("tuya_access_id", accessId.trim())
                        .putString("tuya_access_secret", accessSecret.trim())
                        .putString("tuya_region", cleanRegion)
                        .apply()
                    region = cleanRegion
                    savedMsg = if (isVi) {
                        "Đã lưu cấu hình Tuya Cloud (region: $cleanRegion)."
                    } else {
                        "Saved Tuya Cloud config (region: $cleanRegion)."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isVi) "Lưu cấu hình Tuya Cloud" else "Save Tuya Cloud config")
            }
            if (!savedMsg.isNullOrBlank()) {
                Text(
                    savedMsg!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
