package com.smarthome.lan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MeetingRoom
import androidx.compose.material.icons.filled.Thermostat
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smarthome.lan.ui.theme.HumidityBlue
import com.smarthome.lan.ui.theme.LanGreen
import com.smarthome.lan.ui.theme.TempOrange
import uniffi.smarthome_ffi.DeviceSnapshotFfi

@Composable
fun RoomsScreen(
    devices: List<DeviceSnapshotFfi>,
    strings: AppStrings,
    onSelectRoom: (String) -> Unit,
) {
    val grouped = groupByRoom(devices, strings.roomUnassigned)

    if (grouped.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = strings.roomsEmpty,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(grouped.entries.toList(), key = { it.key }) { (room, roomDevices) ->
            val onlineCount = roomDevices.count { it.online }
            val temps = roomDevices.mapNotNull { it.dehumidifier?.currentTemperatureC?.takeIf { t -> t > -30f && t < 70f } }
            val hums = roomDevices.mapNotNull { it.dehumidifier?.currentHumidityPct?.toInt() }
            val avgTemp = temps.takeIf { it.isNotEmpty() }?.average()?.toFloat()
            val avgHum = hums.takeIf { it.isNotEmpty() }?.average()?.toInt()

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onSelectRoom(room) },
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.MeetingRoom,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = room,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${strings.devicesCountFmt(roomDevices.size)} · $onlineCount online",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (onlineCount > 0) LanGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (avgTemp != null || avgHum != null) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (avgTemp != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Thermostat,
                                            contentDescription = null,
                                            tint = TempOrange,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Text(strings.avgTempFmt(avgTemp), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (avgHum != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.WaterDrop,
                                            contentDescription = null,
                                            tint = HumidityBlue,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Text(strings.avgHumFmt(avgHum), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
