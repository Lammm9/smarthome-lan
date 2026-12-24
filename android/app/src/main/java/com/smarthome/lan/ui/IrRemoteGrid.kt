package com.smarthome.lan.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A button-per-learned-command grid for a Tuya IR blaster hub. */
@Composable
fun IrRemoteGrid(
    hubName: String,
    commandNames: List<String>,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(hubName, style = MaterialTheme.typography.titleMedium)
            if (commandNames.isEmpty()) {
                Text(
                    "No IR codes learned yet — use the device settings modal to teach buttons.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxWidth().height(((commandNames.size / 3 + 1) * 64).dp),
                ) {
                    items(commandNames) { name ->
                        Button(
                            onClick = { onSend(name) },
                            modifier = Modifier.padding(4.dp).aspectRatio(1.6f).fillMaxWidth(),
                        ) {
                            Text(name, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}
