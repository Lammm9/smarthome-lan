package com.smarthome.lan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smarthome.lan.ui.theme.HumidityBlue
import com.smarthome.lan.ui.theme.LanGreen
import com.smarthome.lan.ui.theme.LanRed
import com.smarthome.lan.ui.theme.TempOrange
import uniffi.smarthome_ffi.DeviceSnapshotFfi

fun deviceCategoryIcon(categoryOrKind: String): ImageVector = when (categoryOrKind.lowercase()) {
    "dehumidifier" -> Icons.Filled.WaterDrop
    "wifi_repeater" -> Icons.Filled.Router
    "ir_blaster" -> Icons.Filled.SettingsRemote
    "sensor" -> Icons.Filled.Thermostat
    "air_purifier" -> Icons.Filled.Air
    "fan" -> Icons.Filled.AcUnit
    "plug" -> Icons.Filled.Power
    "light" -> Icons.Filled.Lightbulb
    else -> Icons.Filled.DevicesOther
}

/**
 * Modern Xiaomi Home / Smart Life style 2-column device tile.
 * Shows category icon, live online indicator, quick power button (if supported),
 * device name, room, and key metric readout in one glance.
 */
@Composable
fun DeviceTileCard(
    device: DeviceSnapshotFfi,
    strings: AppStrings,
    onClick: () -> Unit,
    onQuickPower: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isDehum = device.category == "dehumidifier" || device.kind == "dehumidifier"
    val dehum = device.dehumidifier
    val isOn = if (isDehum) dehum?.powerOn == true else false
    val hasFault = (dehum?.faultCode ?: 0u) > 0u

    val containerColor = when {
        !device.online -> MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        isOn -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        hasFault -> MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
        isOn && device.online -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val iconTint = when {
        !device.online -> MaterialTheme.colorScheme.onSurfaceVariant
        isDehum && isOn -> HumidityBlue
        isOn -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    val metricText = when {
        !device.online -> strings.lanBadgeOffline
        isDehum && dehum != null -> {
            val h = dehum.currentHumidityPct?.let { "$it%" }
            val t = dehum.currentTemperatureC?.takeIf { it > -30f && it < 70f }?.let { "%.1f°C".format(it) }
            listOfNotNull(h, t).joinToString(" · ").ifEmpty {
                if (isOn) strings.powerOnLabel else strings.powerOffLabel
            }
        }
        device.category == "wifi_repeater" || device.kind == "wifi_repeater" ->
            device.wifiRepeater?.connectedClients?.let { "$it clients" } ?: strings.onlineLan
        else -> strings.onlineLan
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(142.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .alpha(if (device.online) 1f else 0.78f),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (device.online && isOn) 2.dp else 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isOn && device.online) iconTint.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(42.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = deviceCategoryIcon(if (device.category != "other") device.category else device.kind),
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                if (isDehum && onQuickPower != null) {
                    Surface(
                        shape = CircleShape,
                        color = when {
                            !device.online -> MaterialTheme.colorScheme.surfaceVariant
                            isOn -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(enabled = device.online) { onQuickPower(!isOn) },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PowerSettingsNew,
                                contentDescription = if (isOn) strings.powerOffLabel else strings.powerOnLabel,
                                tint = when {
                                    !device.online -> MaterialTheme.colorScheme.onSurfaceVariant
                                    isOn -> Color.White
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp, end = 4.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(if (device.online) LanGreen else LanRed.copy(alpha = 0.7f)),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = device.name.ifBlank { device.deviceId },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasFault) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(start = 4.dp).size(14.dp),
                        )
                    }
                }
                Text(
                    text = device.room.ifBlank { strings.roomUnassigned },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (device.online) LanGreen else LanRed),
                    )
                    Text(
                        text = metricText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (device.online) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Live sensor telemetry card — temperature + humidity for a sensor device. */
@Composable
fun SensorCard(
    title: String,
    temperatureC: Float?,
    humidityPct: Int?,
    online: Boolean,
    strings: AppStrings,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Thermostat, contentDescription = null, tint = TempOrange)
                    Text(
                        temperatureC?.let { "%.1f°C".format(it) } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.WaterDrop, contentDescription = null, tint = HumidityBlue)
                    Text(
                        humidityPct?.let { "$it%" } ?: "—",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            if (!online) {
                Text(
                    strings.unreachableLan,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Clean card for Unknown / Other / non-dehumidifier devices. */
@Composable
fun GenericDeviceCard(
    device: DeviceSnapshotFfi,
    strings: AppStrings,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(device.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.weight(1f))
                Text(
                    strings.categoryStrLabel(device.category),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                "IP: ${device.ip} · DID: ${device.deviceId}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (!device.model.isNullOrBlank()) {
                Text(
                    "Model: ${device.model}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                if (device.online) strings.onlineLan else strings.offlineLan,
                style = MaterialTheme.typography.labelSmall,
                color = if (device.online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Groups device snapshots by room for the dashboard's sectioned layout. */
fun groupByRoom(devices: List<DeviceSnapshotFfi>, defaultRoom: String = "Other"): Map<String, List<DeviceSnapshotFfi>> =
    devices.groupBy { it.room.ifBlank { defaultRoom } }
