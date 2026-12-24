package com.smarthome.lan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.smarthome.lan.ui.theme.LanAmber
import com.smarthome.lan.ui.theme.LanGreen
import com.smarthome.lan.viewmodel.LanStatus

/**
 * Compact high-contrast badge confirming local-only LAN reachability.
 * Designed to stay crisp next to the TopAppBar title without overlapping.
 */
@Composable
fun NetworkStatusBadge(
    status: LanStatus,
    strings: AppStrings,
    modifier: Modifier = Modifier,
) {
    val (dotColor, bg, label) = when (status) {
        LanStatus.ONLINE -> Triple(Color(0xFF1B5E20), LanGreen, strings.lanBadgeOnline)
        LanStatus.OFFLINE_ONLY -> Triple(Color(0xFFE65100), LanAmber, strings.lanBadgeOffline)
        LanStatus.CHECKING -> Triple(Color(0xFF795548), LanAmber.copy(alpha = 0.65f), strings.lanBadgeChecking)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(50),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                color = Color.Black,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
fun NoCloudFooterNote(strings: AppStrings, modifier: Modifier = Modifier) {
    Text(
        text = strings.noCloudFooter,
        style = MaterialTheme.typography.bodySmall,
        modifier = modifier,
    )
}
