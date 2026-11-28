package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.CosmicBorder
import com.example.ui.theme.CosmicPanel
import com.example.ui.theme.CyanTelemetry
import kotlin.math.hypot

/**
 * Responsive virtual dual-axis flight stick for touchscreen 6-DOF forward/reverse/strafe thrust.
 */
@Composable
fun VirtualFlightJoystick(
    onThrustChange: (forward: Double, strafe: Double) -> Unit,
    modifier: Modifier = Modifier
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = modifier
            .size(104.dp)
            .testTag("virtual_flight_joystick")
            .pointerInput(Unit) {
                val maxRadius = size.width * 0.36f
                detectDragGestures(
                    onDragStart = {},
                    onDragEnd = {
                        knobOffset = Offset.Zero
                        onThrustChange(0.0, 0.0)
                    },
                    onDragCancel = {
                        knobOffset = Offset.Zero
                        onThrustChange(0.0, 0.0)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val raw = knobOffset + dragAmount
                        val len = hypot(raw.x, raw.y)
                        val clamped = if (len > maxRadius && len > 0.001f) {
                            Offset(raw.x / len * maxRadius, raw.y / len * maxRadius)
                        } else {
                            raw
                        }
                        knobOffset = clamped
                        val strafe = (clamped.x / maxRadius).toDouble().coerceIn(-1.0, 1.0)
                        val forward = (-clamped.y / maxRadius).toDouble().coerceIn(-1.0, 1.0)
                        onThrustChange(forward, strafe)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.size(104.dp)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerR = size.minDimension * 0.46f
            drawCircle(color = CosmicPanel, radius = outerR, center = center)
            drawCircle(color = CosmicBorder, radius = outerR, center = center, style = Stroke(width = 2f))
            drawCircle(color = CyanTelemetry.copy(alpha = 0.16f), radius = outerR * 0.55f, center = center, style = Stroke(width = 1f))
            // Crosshair guides
            drawLine(CosmicBorder.copy(alpha = 0.5f), Offset(center.x - outerR * 0.7f, center.y), Offset(center.x + outerR * 0.7f, center.y), strokeWidth = 1f)
            drawLine(CosmicBorder.copy(alpha = 0.5f), Offset(center.x, center.y - outerR * 0.7f), Offset(center.x, center.y + outerR * 0.7f), strokeWidth = 1f)
            // Thumb knob
            val knobPos = center + knobOffset
            drawCircle(color = CyanTelemetry.copy(alpha = 0.35f), radius = 19.dp.toPx(), center = knobPos)
            drawCircle(color = CyanTelemetry, radius = 14.dp.toPx(), center = knobPos)
        }
    }
}
