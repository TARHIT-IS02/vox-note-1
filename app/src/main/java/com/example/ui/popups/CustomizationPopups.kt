package com.example.ui.popups

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NoteAlt
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AccentColorOption
import com.example.data.preferences.AppSettings
import com.example.data.preferences.BubbleActionConfig
import com.example.data.preferences.BubbleIconStyle
import com.example.data.preferences.DarkSurfaceShade
import com.example.ui.components.CenteredModalPopup
import com.example.ui.components.VoxSlider
import com.example.ui.components.VoxSwitch
import com.example.ui.theme.LocalVoxPalette
import kotlin.math.roundToInt

@Composable
fun BubbleModulesPopup(
    actions: BubbleActionConfig,
    onUpdateActions: ((BubbleActionConfig) -> BubbleActionConfig) -> Unit,
    onDismiss: () -> Unit
) {
    CenteredModalPopup(
        title = "Floating Bubble Buttons",
        subtitle = "Customize the 4 quick-action buttons inside the docked side panel",
        onDismiss = onDismiss,
        testTagPrefix = "bubble_modules_popup"
    ) {
        ToggleRow(
            title = "Record / Stop",
            subtitle = "1-tap live voice transcription control",
            checked = actions.showTranscribeToggle,
            onCheckedChange = { checked ->
                onUpdateActions { it.copy(showTranscribeToggle = checked) }
            },
            testTag = "toggle_action_transcribe"
        )

        ToggleRow(
            title = "Note (Floating Notepad)",
            subtitle = "Open an editable floating note window anytime",
            checked = actions.showFloatingNotepadButton,
            onCheckedChange = { checked ->
                onUpdateActions { it.copy(showFloatingNotepadButton = checked) }
            },
            testTag = "toggle_action_notepad"
        )

        ToggleRow(
            title = "Copy",
            subtitle = "Copy live transcript text with one tap",
            checked = actions.showCopyTranscriptButton,
            onCheckedChange = { checked ->
                onUpdateActions { it.copy(showCopyTranscriptButton = checked) }
            },
            testTag = "toggle_action_copy"
        )

        ToggleRow(
            title = "Preview",
            subtitle = "Expand the live transcript preview drawer",
            checked = actions.showTranscriptPreviewButton,
            onCheckedChange = { checked ->
                onUpdateActions { it.copy(showTranscriptPreviewButton = checked) }
            },
            testTag = "toggle_action_preview"
        )
    }
}

@Composable
fun AppearanceAndProPopup(
    settings: AppSettings,
    onBubbleSizeChange: (Int) -> Unit,
    onContainerSizeChange: (Int) -> Unit,
    onBubbleOpacityChange: (Float) -> Unit,
    onContainerOpacityChange: (Float) -> Unit,
    onBubbleIconChange: (BubbleIconStyle) -> Unit,
    onAccentColorChange: (AccentColorOption) -> Unit,
    onSurfaceShadeChange: (DarkSurfaceShade) -> Unit,
    onEditorFontSizeChange: (Int) -> Unit,
    onHapticChange: (Boolean) -> Unit,
    onAutoCopyChange: (Boolean) -> Unit,
    onMicSensitivityChange: (Float) -> Unit,
    onNoiseSuppressionChange: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVoxPalette.current

    CenteredModalPopup(
        title = "Customization & Pro Controls",
        subtitle = "Bubble geometry, opacity, theme shades & microphone tuning",
        onDismiss = onDismiss,
        testTagPrefix = "appearance_pro_popup"
    ) {
        Text(
            text = "BUBBLE & PANEL GEOMETRY",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        LabeledSlider(
            label = "Bubble Size",
            valueLabel = "${settings.bubbleSizeDp} dp",
            value = settings.bubbleSizeDp.toFloat(),
            range = 44f..72f,
            onValueChange = { onBubbleSizeChange(it.roundToInt()) }
        )

        LabeledSlider(
            label = "Side Panel Width",
            valueLabel = "${settings.floatingContainerSizePercent}%",
            value = settings.floatingContainerSizePercent.toFloat(),
            range = 75f..100f,
            onValueChange = { onContainerSizeChange(it.roundToInt()) }
        )

        LabeledSlider(
            label = "Bubble Opacity",
            valueLabel = "${(settings.bubbleOpacity * 100).roundToInt()}%",
            value = settings.bubbleOpacity,
            range = 0.4f..1.0f,
            onValueChange = onBubbleOpacityChange
        )

        LabeledSlider(
            label = "Panel Opacity",
            valueLabel = "${(settings.containerOpacity * 100).roundToInt()}%",
            value = settings.containerOpacity,
            range = 0.55f..1.0f,
            onValueChange = onContainerOpacityChange
        )

        HorizontalDivider(color = palette.border, thickness = 1.dp)

        Text(
            text = "BUBBLE VECTOR ICON",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BubbleIconStyle.entries.forEach { style ->
                val selected = settings.bubbleIconStyle == style
                val icon = when (style) {
                    BubbleIconStyle.MIC -> Icons.Outlined.Mic
                    BubbleIconStyle.WAVEFORM -> Icons.Outlined.GraphicEq
                    BubbleIconStyle.NOTE -> Icons.Outlined.NoteAlt
                    BubbleIconStyle.SPARK -> Icons.Outlined.AutoAwesome
                    BubbleIconStyle.PEN -> Icons.Outlined.Edit
                    BubbleIconStyle.VOICE -> Icons.Outlined.RecordVoiceOver
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.accentContainer else palette.card)
                        .border(
                            1.dp,
                            if (selected) palette.accent else palette.border,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onBubbleIconChange(style) }
                        .padding(vertical = 10.dp)
                        .testTag("bubble_icon_${style.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = style.label,
                        tint = if (selected) palette.accent else palette.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Text(
            text = "ACCENT COLOR",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AccentColorOption.entries.forEach { option ->
                val selected = settings.accentColor == option
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.card)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) Color(option.colorHex) else palette.border,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onAccentColorChange(option) }
                        .padding(vertical = 10.dp)
                        .testTag("accent_${option.id}"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(option.colorHex)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = option.label,
                                tint = palette.onAccent,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "DARK SURFACE SHADE",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DarkSurfaceShade.entries.forEach { shade ->
                val selected = settings.darkSurfaceShade == shade
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(shade.surfaceHex))
                        .border(
                            1.dp,
                            if (selected) palette.accent else palette.border,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSurfaceShadeChange(shade) }
                        .padding(horizontal = 8.dp, vertical = 10.dp)
                        .testTag("surface_${shade.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = shade.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) palette.accent else palette.textPrimary
                    )
                }
            }
        }

        HorizontalDivider(color = palette.border, thickness = 1.dp)

        Text(
            text = "PRO EDITOR & AUDIO CONTROLS",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        LabeledSlider(
            label = "Editor Font Size",
            valueLabel = "${settings.editorFontSizeSp} sp",
            value = settings.editorFontSizeSp.toFloat(),
            range = 13f..24f,
            onValueChange = { onEditorFontSizeChange(it.roundToInt()) }
        )

        LabeledSlider(
            label = "Microphone Sensitivity",
            valueLabel = String.format("%.1fx", settings.micSensitivity),
            value = settings.micSensitivity,
            range = 0.5f..2.5f,
            onValueChange = onMicSensitivityChange
        )

        ToggleRow(
            title = "Hardware Noise Suppression",
            subtitle = "Filter ambient room noise during capture",
            checked = settings.noiseSuppressionEnabled,
            onCheckedChange = onNoiseSuppressionChange,
            testTag = "toggle_noise_suppression"
        )

        ToggleRow(
            title = "Auto-Copy Transcript on Stop",
            subtitle = "Copy finished note text automatically",
            checked = settings.autoCopyOnStop,
            onCheckedChange = onAutoCopyChange,
            testTag = "toggle_auto_copy"
        )

        ToggleRow(
            title = "Haptic Feedback",
            subtitle = "Subtle tactile confirmation on actions",
            checked = settings.hapticFeedbackEnabled,
            onCheckedChange = onHapticChange,
            testTag = "toggle_haptic"
        )
    }
}

@Composable
fun PermissionsPopup(
    hasMic: Boolean,
    hasOverlay: Boolean,
    hasNotifications: Boolean,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotifications: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVoxPalette.current

    CenteredModalPopup(
        title = "Required Permissions",
        subtitle = "Enable capabilities for uninterrupted voice notes & floating overlay",
        onDismiss = onDismiss,
        testTagPrefix = "permissions_popup"
    ) {
        PermissionItemCard(
            title = "Microphone (RECORD_AUDIO)",
            description = "Captures speech for continuous Gemini live transcription.",
            granted = hasMic,
            onGrant = onRequestMic,
            testTag = "grant_mic_button"
        )
        PermissionItemCard(
            title = "Display Over Other Apps",
            description = "Draws the Floating Bubble and Floating Notepad over any app.",
            granted = hasOverlay,
            onGrant = onRequestOverlay,
            testTag = "grant_overlay_button"
        )
        PermissionItemCard(
            title = "Notifications",
            description = "Keeps the silent foreground transcription notification active.",
            granted = hasNotifications,
            onGrant = onRequestNotifications,
            testTag = "grant_notifications_button"
        )

        OutlinedButton(
            onClick = onDismiss,
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Done", color = palette.textPrimary)
        }
    }
}

@Composable
private fun PermissionItemCard(
    title: String,
    description: String,
    granted: Boolean,
    onGrant: () -> Unit,
    testTag: String
) {
    val palette = LocalVoxPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }

        if (granted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Granted",
                    tint = palette.success,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Granted",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.success
                )
            }
        } else {
            Button(
                onClick = onGrant,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.accent,
                    contentColor = palette.onAccent
                ),
                modifier = Modifier.testTag(testTag)
            ) {
                Text("Allow", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    val palette = LocalVoxPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary
            )
        }
        VoxSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val palette = LocalVoxPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall,
                color = palette.accent
            )
        }
        VoxSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}
