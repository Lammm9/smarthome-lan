package com.smarthome.lan.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uniffi.smarthome_ffi.DeviceCategory
import uniffi.smarthome_ffi.DeviceConfigInput
import uniffi.smarthome_ffi.Protocol

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSettingsModal(
    existing: DeviceConfigInput?,
    strings: AppStrings,
    testResult: String? = null,
    onTestLan: ((String) -> Unit)? = null,
    onFetchTuyaKey: (suspend (accessId: String, accessSecret: String, region: String, deviceId: String) -> Result<String>)? = null,
    onDelete: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (DeviceConfigInput) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isFetchingTuyaKey by remember { mutableStateOf(false) }
    var tuyaFetchMsg by remember { mutableStateOf<String?>(null) }
    var id by remember(existing?.id) { mutableStateOf(existing?.id ?: java.util.UUID.randomUUID().toString().take(8)) }
    var name by remember(existing?.id) { mutableStateOf(existing?.name ?: "") }
    var room by remember(existing?.id) { mutableStateOf(existing?.room ?: "") }
    var ip by remember(existing?.id) { mutableStateOf(existing?.ip ?: "") }
    var protocol by remember(existing?.id) { mutableStateOf(existing?.protocol ?: Protocol.XIAOMI_MIIO) }
    var category by remember(existing?.id) { mutableStateOf(existing?.category ?: DeviceCategory.DEHUMIDIFIER) }
    var miioToken by remember(existing?.id) { mutableStateOf(existing?.miioTokenHex ?: "") }
    var tuyaDeviceId by remember(existing?.id) { mutableStateOf(existing?.tuyaDeviceId ?: "") }
    var tuyaLocalKey by remember(existing?.id) { mutableStateOf(existing?.tuyaLocalKey ?: "") }
    var tuyaVersion by remember(existing?.id) { mutableStateOf(existing?.tuyaVersion ?: "3.3") }

    var showToken by remember { mutableStateOf(false) }
    var protocolMenuOpen by remember { mutableStateOf(false) }
    var categoryMenuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (existing == null) strings.addDevice else strings.deviceSettings,
                style = MaterialTheme.typography.titleLarge,
            )

            OutlinedTextField(
                name, { name = it },
                label = { Text(strings.fieldName) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                room, { room = it },
                label = { Text(strings.fieldRoom) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                ip, { ip = it },
                label = { Text(strings.fieldIp) },
                placeholder = { Text("192.168.1.42") },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { protocolMenuOpen = true }) {
                    Text("${strings.fieldProtocol}: ${if (protocol == Protocol.XIAOMI_MIIO) "Xiaomi" else "Tuya"}", maxLines = 1)
                }
                DropdownMenu(expanded = protocolMenuOpen, onDismissRequest = { protocolMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("Xiaomi miIO") }, onClick = { protocol = Protocol.XIAOMI_MIIO; protocolMenuOpen = false })
                    DropdownMenuItem(text = { Text("Tuya Local") }, onClick = { protocol = Protocol.TUYA_LOCAL; protocolMenuOpen = false })
                }

                TextButton(onClick = { categoryMenuOpen = true }) {
                    Text("${strings.fieldType}: ${strings.categoryLabel(category)}", maxLines = 1)
                }
                DropdownMenu(expanded = categoryMenuOpen, onDismissRequest = { categoryMenuOpen = false }) {
                    DeviceCategory.entries.forEach { c ->
                        DropdownMenuItem(
                            text = { Text(strings.categoryLabel(c)) },
                            onClick = { category = c; categoryMenuOpen = false },
                        )
                    }
                }
            }

            if (protocol == Protocol.XIAOMI_MIIO) {
                OutlinedTextField(
                    miioToken, { miioToken = it },
                    label = { Text(strings.fieldToken) },
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showToken = !showToken }) {
                        Text(if (showToken) strings.hide else strings.show)
                    }
                    TextButton(
                        enabled = miioToken.isNotBlank(),
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("miio_token", miioToken))
                            Toast.makeText(context, strings.copied, Toast.LENGTH_SHORT).show()
                        },
                    ) {
                        Text(strings.copy)
                    }
                }
                Text(strings.tokenHint, style = MaterialTheme.typography.bodySmall)
            } else {
                OutlinedTextField(tuyaDeviceId, { tuyaDeviceId = it }, label = { Text(strings.tuyaDeviceId) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tuyaLocalKey, { tuyaLocalKey = it }, label = { Text(strings.tuyaLocalKey) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(tuyaVersion, { tuyaVersion = it }, label = { Text(strings.tuyaVersion) }, modifier = Modifier.fillMaxWidth())
                if (onFetchTuyaKey != null) {
                    OutlinedButton(
                        enabled = !isFetchingTuyaKey,
                        onClick = {
                            val prefs = context.getSharedPreferences("smarthome_prefs", Context.MODE_PRIVATE)
                            val savedAccessId = prefs.getString("tuya_access_id", "").orEmpty().trim()
                            val savedAccessSecret = prefs.getString("tuya_access_secret", "").orEmpty().trim()
                            val savedRegion = prefs.getString("tuya_region", "sg").orEmpty().trim().ifBlank { "sg" }
                            if (savedAccessId.isEmpty() || savedAccessSecret.isEmpty()) {
                                tuyaFetchMsg = if (strings.isVi) {
                                    "Chưa cấu hình Access ID / Access Secret. Vui lòng vào tab Tài khoản nhập trước."
                                } else {
                                    "Missing Tuya Access ID / Secret. Configure them in the Accounts tab first."
                                }
                                return@OutlinedButton
                            }
                            if (tuyaDeviceId.trim().isEmpty()) {
                                tuyaFetchMsg = if (strings.isVi) {
                                    "Vui lòng nhập Tuya Device ID trước khi lấy key."
                                } else {
                                    "Please enter Tuya Device ID first."
                                }
                                return@OutlinedButton
                            }
                            scope.launch {
                                isFetchingTuyaKey = true
                                tuyaFetchMsg = if (strings.isVi) "Đang lấy key từ Tuya Cloud…" else "Fetching key from Tuya Cloud…"
                                val res = onFetchTuyaKey(savedAccessId, savedAccessSecret, savedRegion, tuyaDeviceId.trim())
                                isFetchingTuyaKey = false
                                res.onSuccess { key ->
                                    tuyaLocalKey = key
                                    tuyaFetchMsg = if (strings.isVi) "Đã lấy local_key thành công!" else "Fetched local_key successfully!"
                                }.onFailure { err ->
                                    tuyaFetchMsg = err.message ?: err::class.java.simpleName
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Text(
                            if (isFetchingTuyaKey) {
                                if (strings.isVi) "Đang lấy key…" else "Fetching key…"
                            } else {
                                "Lấy key từ Tuya Cloud"
                            },
                        )
                    }
                    if (!tuyaFetchMsg.isNullOrBlank()) {
                        Text(
                            tuyaFetchMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (existing != null && onTestLan != null) {
                OutlinedButton(
                    onClick = { onTestLan(existing.id) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                ) {
                    Text(strings.testFirmwareLan)
                }
                if (!testResult.isNullOrBlank()) {
                    Text(
                        testResult,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Button(
                onClick = {
                    onSave(
                        DeviceConfigInput(
                            id = id,
                            name = name,
                            room = room,
                            protocol = protocol,
                            ip = ip.trim(),
                            miioTokenHex = miioToken.trim().ifBlank { null },
                            tuyaDeviceId = tuyaDeviceId.trim().ifBlank { null },
                            tuyaLocalKey = tuyaLocalKey.trim().ifBlank { null },
                            tuyaVersion = tuyaVersion.trim().ifBlank { null },
                            category = category,
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(strings.save)
            }

            if (existing != null && onDelete != null) {
                TextButton(
                    onClick = { confirmDelete = true },
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                ) {
                    Text(strings.delete, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmDelete && existing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(strings.deleteConfirmTitle) },
            text = { Text(strings.deleteConfirmBody(name.ifBlank { existing.id })) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete(existing.id)
                        onDismiss()
                    },
                ) {
                    Text(strings.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }
}
