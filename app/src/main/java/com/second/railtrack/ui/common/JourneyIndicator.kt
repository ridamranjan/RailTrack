package com.second.railtrack.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.second.railtrack.ui.theme.ThemeText as Text

@Composable
internal fun JourneyIndicator(past: Boolean, showLabel: Boolean = false) {
    val label = if (past) "Past journey" else "Ongoing journey"
    val glow = if (past) Color(0xFFE64D58) else Color(0xFF35D978)
    val border = if (past) Color(0xFF891E2B) else Color(0xFF08633C)
    val centerColor = if (past) Color(0xFFFF8791) else Color(0xFF8DF8B7)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Canvas(
            modifier = Modifier.size(20.dp).clearAndSetSemantics {
                if (!showLabel) contentDescription = label
            }
        ) {
            val radius = size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow, Color.Transparent),
                    center = center,
                    radius = radius
                ),
                radius = radius
            )
            drawCircle(border, radius = radius * 0.53f)
            drawCircle(centerColor, radius = radius * 0.36f)
        }
        if (showLabel) {
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}
