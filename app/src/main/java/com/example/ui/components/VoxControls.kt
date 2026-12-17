package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalVoxPalette

/**
 * Clean, modern, studio-grade pill toggle switch.
 * Matches a pro dark photo-editor aesthetic with crisp thumb contrast and smooth spring motion.
 */
@Composable
fun VoxSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val palette = LocalVoxPalette.current
    val trackWidth = 46.dp
    val trackHeight = 26.dp
    val thumbSize = 20.dp
    val padding = 3.dp

    val trackColor by animateColorAsState(
        targetValue = when {
            !enabled -> palette.trackOff.copy(alpha = 0.45f)
            checked -> palette.accent
            else -> palette.trackOff
        },
        animationSpec = tween(durationMillis = 160),
        label = "vox_switch_track"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> palette.border.copy(alpha = 0.35f)
            checked -> palette.accent
            else -> palette.border
        },
        animationSpec = tween(durationMillis = 160),
        label = "vox_switch_border"
    )
    val thumbColor by animateColorAsState(
        targetValue = when {
            !enabled -> palette.textMuted.copy(alpha = 0.6f)
            checked -> Color(0xFFFFFFFF)
            else -> Color(0xFFD5DAE3)
        },
        animationSpec = tween(durationMillis = 160),
        label = "vox_switch_thumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) trackWidth - thumbSize - padding else padding,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "vox_switch_offset"
    )

    Box(
        modifier = modifier
            .width(trackWidth)
            .height(trackHeight)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, borderColor, CircleShape)
            .semantics { stateDescription = if (checked) "On" else "Off" }
            .clickable(
                enabled = enabled,
                role = Role.Switch,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .shadow(elevation = 2.dp, shape = CircleShape)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

/**
 * Clean, smooth, normal-style slider without clunky Material 3 gap/stop-dot artifacts.
 */
@Composable
fun VoxSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val palette = LocalVoxPalette.current
    val density = LocalDensity.current
    val currentOnChange by rememberUpdatedState(onValueChange)
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    val trackHeight = 4.dp
    val thumbDiameter = 18.dp
    val touchHeight = 34.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(touchHeight),
        contentAlignment = Alignment.CenterStart
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val thumbRadiusPx = with(density) { (thumbDiameter / 2).toPx() }
        val usableWidthPx = (totalWidthPx - thumbRadiusPx * 2f).coerceAtLeast(1f)

        fun updateFromX(x: Float) {
            val nextFraction = ((x - thumbRadiusPx) / usableWidthPx).coerceIn(0f, 1f)
            currentOnChange(valueRange.start + nextFraction * span)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(touchHeight)
                .pointerInput(enabled, valueRange, usableWidthPx) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        updateFromX(offset.x)
                    }
                }
                .pointerInput(enabled, valueRange, usableWidthPx) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset -> updateFromX(offset.x) },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            updateFromX(change.position.x)
                        }
                    )
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Inactive track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = thumbDiameter / 2)
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(palette.trackOff)
            )

            // Active filled track
            val filledWidth = with(density) { (usableWidthPx * fraction).toDp() }
            Box(
                modifier = Modifier
                    .padding(start = thumbDiameter / 2)
                    .width(filledWidth)
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(if (enabled) palette.accent else palette.textMuted)
            )

            // Clean circular thumb
            val thumbOffsetX = with(density) { (usableWidthPx * fraction).toDp() }
            Box(
                modifier = Modifier
                    .offset(x = thumbOffsetX)
                    .size(thumbDiameter)
                    .shadow(elevation = 3.dp, shape = CircleShape)
                    .clip(CircleShape)
                    .background(if (enabled) Color.White else palette.textMuted)
                    .border(
                        width = 2.dp,
                        color = if (enabled) palette.accent else palette.border,
                        shape = CircleShape
                    )
            )
        }
    }
}
