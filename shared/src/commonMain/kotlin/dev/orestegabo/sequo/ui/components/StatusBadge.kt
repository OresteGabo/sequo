package dev.orestegabo.sequo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class StatusTone {
    AwaitingPayment,
    InTransit,
    Delivered,
    Cancelled,
    ReturnRequested,
    PaymentFailed,
    NeedsAttention,
    Neutral,
}

@Composable
internal fun StatusBadge(label: String, tone: StatusTone, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme.statusBadgeColors(tone)
    val icon = when (tone) {
        StatusTone.AwaitingPayment -> Icons.Outlined.Schedule
        StatusTone.InTransit -> Icons.Outlined.LocalShipping
        StatusTone.Delivered -> Icons.Outlined.Check
        StatusTone.Cancelled -> Icons.Outlined.Close
        StatusTone.ReturnRequested -> Icons.AutoMirrored.Outlined.Undo
        StatusTone.PaymentFailed -> Icons.Outlined.ErrorOutline
        StatusTone.NeedsAttention -> Icons.Outlined.WarningAmber
        StatusTone.Neutral -> null
    }

    Surface(modifier = modifier, shape = CircleShape, color = colors.background, contentColor = colors.foreground) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(13.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private data class StatusBadgeColors(val background: Color, val foreground: Color)

private fun ColorScheme.statusBadgeColors(tone: StatusTone): StatusBadgeColors {
    val dark = background.luminance() < 0.5f
    return when (tone) {
        StatusTone.AwaitingPayment, StatusTone.NeedsAttention -> if (dark) {
            StatusBadgeColors(Color(0xFF3B2E15), Color(0xFFFFD588))
        } else {
            StatusBadgeColors(Color(0xFFFDF3D7), Color(0xFF9A6700))
        }
        StatusTone.InTransit -> if (dark) {
            StatusBadgeColors(Color(0xFF193A2A), Color(0xFFA8DFBA))
        } else {
            StatusBadgeColors(Color(0xFFE3F3E8), Color(0xFF1E6B43))
        }
        StatusTone.Delivered -> if (dark) {
            StatusBadgeColors(Color(0xFF123A23), Color(0xFFA1E4B0))
        } else {
            StatusBadgeColors(Color(0xFFE6F4EA), Color(0xFF137333))
        }
        StatusTone.Cancelled -> if (dark) {
            StatusBadgeColors(Color(0xFF303231), Color(0xFFC9CDCA))
        } else {
            StatusBadgeColors(Color(0xFFEFEFEF), Color(0xFF5F6368))
        }
        StatusTone.ReturnRequested -> if (dark) {
            StatusBadgeColors(Color(0xFF452B1C), Color(0xFFFFBB87))
        } else {
            StatusBadgeColors(Color(0xFFFCE8D8), Color(0xFFB04A00))
        }
        StatusTone.PaymentFailed -> if (dark) {
            StatusBadgeColors(Color(0xFF482526), Color(0xFFFFB4AB))
        } else {
            StatusBadgeColors(Color(0xFFFCE8E6), Color(0xFFC5221F))
        }
        StatusTone.Neutral -> StatusBadgeColors(surfaceContainerHigh, onSurfaceVariant)
    }
}
