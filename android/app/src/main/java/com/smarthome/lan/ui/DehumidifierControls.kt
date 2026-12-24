package com.smarthome.lan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uniffi.smarthome_ffi.DehumidifierMode
import uniffi.smarthome_ffi.DehumidifierSnapshot

@Composable
fun DehumidifierCard(
    name: String,
    room: String,
    snapshot: DehumidifierSnapshot?,
    online: Boolean,
    strings: AppStrings,
    onPowerChange: (Boolean) -> Unit,
    onTargetHumidityChange: (UByte) -> Unit,
    onModeChange: (DehumidifierMode) -> Unit,
) {
    var sliderValue by remember(snapshot?.targetHumidityPct) {
        mutableStateOf((snapshot?.targetHumidityPct ?: 50u).toFloat().coerceIn(40f, 80f))
    }
    var modeMenuOpen by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        val fc = snapshot?.faultCode
                        if (fc != null && fc > 0u) {
                            Icon(
                                Icons.Filled.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(start = 6.dp),
                            )
                        }
                    }
                    Text(
                        if (online) strings.onlineLan else strings.offlineLan,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (online) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                Switch(
                    checked = snapshot?.powerOn ?: false,
                    onCheckedChange = onPowerChange,
                    enabled = online,
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.WaterDrop, contentDescription = null)
                Text(
                    snapshot?.currentHumidityPct?.let { strings.currentHumidityFmt(it.toInt()) }
                        ?: strings.currentHumidityEmpty,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Text(
                    "  ·  ${strings.targetHumidityShortFmt(sliderValue.toInt())}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                val temp = snapshot?.currentTemperatureC
                if (temp != null && temp > -30f && temp < 70f) {
                    Text(
                        "  ·  %.1f°C".format(temp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            Slider(
                value = sliderValue,
                onValueChange = { sliderValue = it },
                onValueChangeFinished = { onTargetHumidityChange(sliderValue.toInt().toUByte()) },
                valueRange = 40f..80f,
                enabled = online,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { modeMenuOpen = true }, enabled = online) {
                    Text(
                        "${strings.modeLabel}: ${snapshot?.mode?.let { strings.modeName(it) } ?: "—"}",
                        maxLines = 1,
                        softWrap = false,
                    )
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = modeMenuOpen, onDismissRequest = { modeMenuOpen = false }) {
                    DehumidifierMode.entries.forEach { m ->
                        DropdownMenuItem(
                            text = { Text(strings.modeName(m)) },
                            onClick = {
                                modeMenuOpen = false
                                onModeChange(m)
                            },
                        )
                    }
                }
            }

            val fc = snapshot?.faultCode
            if (fc != null && fc > 0u) {
                Text(
                    strings.faultMessage(fc),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (!online) {
                Text(
                    strings.unreachableLan,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
