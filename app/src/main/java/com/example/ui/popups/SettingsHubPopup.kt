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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BubbleChart
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppSettings
import com.example.data.preferences.GeminiModelOption
import com.example.network.DiagnosticStepStatus
import com.example.network.HealthCheckReport
import com.example.ui.components.CenteredModalPopup
import com.example.ui.components.VoxSwitch
import com.example.ui.theme.LocalVoxPalette
import java.text.NumberFormat
import java.util.Locale

enum class SettingsPopupRoute {
    NONE,
    HUB,
    AI_AND_QUOTA,
    HEALTH_CHECK,
    BUBBLE_MODULES,
    APPEARANCE_AND_PRO
}

@Composable
fun SettingsHubPopup(
    settings: AppSettings,
    maskedKeyPreview: String,
    hasMicPermission: Boolean,
    hasOverlayPermission: Boolean,
    onToggleBubble: (Boolean) -> Unit,
    onRequestPermissions: () -> Unit,
    onNavigate: (SettingsPopupRoute) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVoxPalette.current

    CenteredModalPopup(
        title = "Settings",
        subtitle = "Workspace, Gemini AI & floating controls",
        onDismiss = onDismiss,
        testTagPrefix = "settings_hub"
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Outlined.BubbleChart,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(
                        text = "Floating Bubble Overlay",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                    Text(
                        text = if (hasOverlayPermission) "Docked edge bubble with side panel"
                        else "Overlay permission needed",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }
            VoxSwitch(
                checked = settings.bubbleEnabled,
                onCheckedChange = onToggleBubble,
                modifier = Modifier.testTag("settings_bubble_master_switch")
            )
        }

        SettingsNavRow(
            icon = Icons.Outlined.Key,
            title = "AI Model, API Key & Quota",
            subtitle = "${settings.activeModel.displayName} · $maskedKeyPreview",
            onClick = { onNavigate(SettingsPopupRoute.AI_AND_QUOTA) },
            testTag = "settings_nav_ai_quota"
        )

        SettingsNavRow(
            icon = Icons.Outlined.HealthAndSafety,
            title = "Advanced API Health Check",
            subtitle = "Verify network, auth, ${settings.activeModel.displayName} & SSE stream",
            onClick = { onNavigate(SettingsPopupRoute.HEALTH_CHECK) },
            testTag = "settings_nav_health"
        )

        SettingsNavRow(
            icon = Icons.Outlined.Tune,
            title = "Floating Bubble Buttons",
            subtitle = "Record, Note, Copy & Preview toggles",
            onClick = { onNavigate(SettingsPopupRoute.BUBBLE_MODULES) },
            testTag = "settings_nav_bubble_modules"
        )

        SettingsNavRow(
            icon = Icons.Outlined.Palette,
            title = "Appearance, Size & Pro Audio",
            subtitle = "${settings.darkSurfaceShade.label} · ${settings.accentColor.label} · ${settings.bubbleSizeDp}dp",
            onClick = { onNavigate(SettingsPopupRoute.APPEARANCE_AND_PRO) },
            testTag = "settings_nav_appearance"
        )

        if (!hasMicPermission || !hasOverlayPermission) {
            SettingsNavRow(
                icon = Icons.Outlined.Security,
                title = "System Permissions",
                subtitle = "Grant microphone & overlay permissions",
                onClick = onRequestPermissions,
                testTag = "settings_nav_permissions"
            )
        }
    }
}

@Composable
fun AiModelAndQuotaPopup(
    settings: AppSettings,
    initialUserKey: String,
    hasSavedUserKey: Boolean,
    maskedKeyPreview: String,
    quotaResetCountdown: String,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onSelectModel: (String) -> Unit,
    onResetModelToDefault: () -> Unit,
    onOpenHealthCheck: () -> Unit,
    onBack: () -> Unit
) {
    val palette = LocalVoxPalette.current
    var apiKeyInput by remember(initialUserKey) { mutableStateOf(initialUserKey) }
    var revealKey by remember { mutableStateOf(false) }

    val numberFormatter = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val activeModel = settings.activeModel
    val quota = settings.quotaUsage
    val contextLimit = quota.cachedModelContextLimit.coerceAtLeast(activeModel.defaultContextTokens)
    val dailyLimit = activeModel.defaultDailyQuotaTokens
    val remainingDaily = (dailyLimit - quota.totalTokensToday).coerceAtLeast(0L)
    val dailyFraction = (quota.totalTokensToday.toFloat() / dailyLimit.toFloat()).coerceIn(0f, 1f)

    CenteredModalPopup(
        title = "AI Model & Quota",
        subtitle = "Google AI Studio key, model selector & token monitor",
        onDismiss = onBack,
        testTagPrefix = "ai_quota_popup"
    ) {
        Text(
            text = "GOOGLE AI STUDIO API KEY",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Active: $maskedKeyPreview",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (maskedKeyPreview == "Not configured") palette.warning else palette.success
                )
                if (hasSavedUserKey) {
                    Text(
                        text = "Encrypted",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.background)
                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (apiKeyInput.isEmpty()) {
                        Text(
                            text = "Paste Google AI Studio API key...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textMuted
                        )
                    }
                    BasicTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        singleLine = true,
                        visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                        cursorBrush = SolidColor(palette.accent),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.textPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("api_key_input")
                    )
                }
                IconButton(
                    onClick = { revealKey = !revealKey },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = if (revealKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = "Toggle key visibility",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onSaveApiKey(apiKeyInput) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.onAccent
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_api_key_button")
                ) {
                    Text("Save Key", style = MaterialTheme.typography.labelMedium)
                }
                if (hasSavedUserKey) {
                    OutlinedButton(
                        onClick = {
                            apiKeyInput = ""
                            onClearApiKey()
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
                        modifier = Modifier.testTag("clear_api_key_button")
                    ) {
                        Text("Clear", color = palette.textSecondary, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        Text(
            text = "TOKEN & CONTEXT MONITOR",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.card)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = activeModel.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Resets in $quotaResetCountdown",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }
            }

            LinearProgressIndicator(
                progress = { dailyFraction },
                color = palette.accent,
                trackColor = palette.background,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                QuotaStatColumn(
                    label = "Context Window",
                    value = numberFormatter.format(contextLimit)
                )
                QuotaStatColumn(
                    label = "Used Today",
                    value = numberFormatter.format(quota.totalTokensToday)
                )
                QuotaStatColumn(
                    label = "Remaining",
                    value = numberFormatter.format(remainingDaily)
                )
            }

            HorizontalDivider(color = palette.border, thickness = 1.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "In: ${numberFormatter.format(quota.promptTokensToday)} · Out: ${numberFormatter.format(quota.outputTokensToday)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
                Text(
                    text = "${quota.requestsToday} calls today",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TRANSCRIPTION MODEL",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
            if (activeModel != GeminiModelOption.GEMINI_4_HYDROGEN) {
                TextButton(
                    onClick = onResetModelToDefault,
                    modifier = Modifier.testTag("reset_default_model_button")
                ) {
                    Text(
                        text = "Restore Default",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            GeminiModelOption.entries.forEach { option ->
                val isSelected = option.modelId == settings.selectedModelId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isSelected) palette.accentContainer else palette.card)
                        .border(
                            1.dp,
                            if (isSelected) palette.accent else palette.border,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectModel(option.modelId) }
                        .padding(12.dp)
                        .testTag("model_option_${option.modelId}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = option.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                            if (option.isDefault) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.background)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "DEFAULT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                        Text(
                            text = option.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(
                                width = if (isSelected) 5.dp else 1.5.dp,
                                color = if (isSelected) palette.accent else palette.textMuted,
                                shape = CircleShape
                            )
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onOpenHealthCheck,
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("open_health_from_ai_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.HealthAndSafety,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Run Advanced API Health Check", color = palette.textPrimary)
        }
    }
}

@Composable
fun AdvancedHealthCheckPopup(
    report: HealthCheckReport,
    activeModel: GeminiModelOption,
    onRunCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVoxPalette.current

    CenteredModalPopup(
        title = "API Health Diagnostics",
        subtitle = "5-stage Google AI Studio & ${activeModel.displayName} verification",
        onDismiss = onDismiss,
        testTagPrefix = "health_check_popup"
    ) {
        Button(
            onClick = onRunCheck,
            enabled = !report.isRunning,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.onAccent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("run_diagnostics_button")
        ) {
            if (report.isRunning) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = palette.onAccent
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Running Verification...", style = MaterialTheme.typography.titleMedium)
            } else {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Run Full Diagnostics", style = MaterialTheme.typography.titleMedium)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            report.steps.forEach { step ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.card)
                        .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .testTag("diagnostic_step_${step.id}"),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (step.status) {
                        DiagnosticStepStatus.PENDING -> Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = "Pending",
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                        DiagnosticStepStatus.RUNNING -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent
                        )
                        DiagnosticStepStatus.PASS -> Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Passed",
                            tint = palette.success,
                            modifier = Modifier.size(18.dp)
                        )
                        DiagnosticStepStatus.WARN -> Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = "Warning",
                            tint = palette.warning,
                            modifier = Modifier.size(18.dp)
                        )
                        DiagnosticStepStatus.FAIL -> Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = "Failed",
                            tint = palette.danger,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = step.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                            step.latencyMs?.let { ms ->
                                Text(
                                    text = "$ms ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent
                                )
                            }
                        }
                        Text(
                            text = step.detail,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        }

        if (report.checkedAtMillis != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.card)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${report.passedCount}/${report.steps.size} checks passed",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (report.failedCount == 0) palette.success else palette.warning
                )
                report.totalLatencyMs?.let { ms ->
                    Text(
                        text = "Model Ping: $ms ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    val palette = LocalVoxPalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = palette.card,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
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
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun QuotaStatColumn(label: String, value: String) {
    val palette = LocalVoxPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary
        )
    }
}
