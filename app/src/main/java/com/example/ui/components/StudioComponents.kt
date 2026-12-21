package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.privacy.AiOperatingMode
import com.example.privacy.CloudAiConsentRequest
import com.example.privacy.DeviceCapabilities
import com.example.ui.i18n.AppLanguage
import com.example.ui.i18n.StudioStrings
import com.example.ui.theme.LocalStudioColors
import com.example.ui.theme.StudioThemeMode

@Composable
fun ChromeGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalStudioColors.current
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(width = 1.dp, brush = ext.glassBorderBrush, shape = shape),
        shape = shape,
        color = ext.glassSurface,
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun StudioTopBar(
    strings: StudioStrings,
    language: AppLanguage,
    themeMode: StudioThemeMode,
    orientationLocked: Boolean,
    aiOperatingMode: AiOperatingMode,
    capabilities: DeviceCapabilities,
    onToggleLanguage: () -> Unit,
    onSelectTheme: (StudioThemeMode) -> Unit,
    onToggleOrientationLock: () -> Unit,
    onSelectAiMode: (AiOperatingMode) -> Unit
) {
    val ext = LocalStudioColors.current
    var themeMenuOpen by remember { mutableStateOf(false) }
    var aiModeMenuOpen by remember { mutableStateOf(false) }
    val isBurmese = language == AppLanguage.BURMESE

    Surface(
        color = ext.glassSurface,
        border = BorderStroke(1.dp, ext.glassBorderBrush),
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.appTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Memory,
                            contentDescription = "Device tier",
                            tint = ext.accentCyan,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isBurmese) capabilities.tier.labelMy else capabilities.tier.labelEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // Instant Bilingual Toggle
                    Surface(
                        onClick = onToggleLanguage,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testTag("language_toggle_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = "Toggle Language",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (language == AppLanguage.ENGLISH) "EN / မြန်မာ" else "မြန်မာ / EN",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    // Orientation Lock Toggle
                    IconButton(
                        onClick = onToggleOrientationLock,
                        modifier = Modifier.testTag("orientation_lock_button")
                    ) {
                        Icon(
                            imageVector = if (orientationLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = if (orientationLocked) strings.orientationLocked else strings.orientationAuto,
                            tint = if (orientationLocked) ext.warnAmber else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // AI Operating Mode Selector (Auto / Cloud AI / Local Only)
                    Box {
                        IconButton(
                            onClick = { aiModeMenuOpen = true },
                            modifier = Modifier.testTag("ai_mode_selector_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloudQueue,
                                contentDescription = if (isBurmese) aiOperatingMode.labelMy else aiOperatingMode.labelEn,
                                tint = if (aiOperatingMode == AiOperatingMode.LOCAL_ONLY) {
                                    ext.safeEmerald
                                } else {
                                    ext.accentCyan
                                }
                            )
                        }
                        DropdownMenu(
                            expanded = aiModeMenuOpen,
                            onDismissRequest = { aiModeMenuOpen = false }
                        ) {
                            AiOperatingMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = if (isBurmese) mode.labelMy else mode.labelEn,
                                                fontWeight = if (mode == aiOperatingMode) FontWeight.Bold else FontWeight.Normal
                                            )
                                            Text(
                                                text = if (isBurmese) mode.descriptionMy else mode.descriptionEn,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        onSelectAiMode(mode)
                                        aiModeMenuOpen = false
                                    }
                                )
                            }
                        }
                    }

                    // Theme Selector
                    Box {
                        IconButton(
                            onClick = { themeMenuOpen = true },
                            modifier = Modifier.testTag("theme_selector_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = "Select Theme",
                                tint = ext.accentCyan
                            )
                        }
                        DropdownMenu(
                            expanded = themeMenuOpen,
                            onDismissRequest = { themeMenuOpen = false }
                        ) {
                            StudioThemeMode.entries.forEach { mode ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (isBurmese) mode.labelMy else mode.labelEn,
                                            fontWeight = if (mode == themeMode) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        onSelectTheme(mode)
                                        themeMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LiveWaveformVisualizer(
    samples: List<Float>,
    isRecording: Boolean,
    isClipping: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalStudioColors.current
    val activeColor = when {
        isClipping -> ext.recordCrimson
        isRecording -> ext.accentCyan
        else -> MaterialTheme.colorScheme.secondary
    }
    val secondaryColor = MaterialTheme.colorScheme.primaryContainer

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        val count = samples.size.coerceAtLeast(1)
        val slotWidth = size.width / count
        val barWidth = (slotWidth * 0.62f).coerceAtLeast(3f)
        val centerY = size.height / 2f

        for (i in 0 until count) {
            val amp = samples[i].coerceIn(0.05f, 1f)
            val barH = (size.height * amp).coerceAtLeast(6f)
            val left = i * slotWidth + (slotWidth - barWidth) / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(activeColor, secondaryColor)),
                topLeft = Offset(left, centerY - barH / 2f),
                size = Size(barWidth, barH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun CloudAiConsentModal(
    request: CloudAiConsentRequest,
    strings: StudioStrings,
    isBurmese: Boolean,
    onDismiss: () -> Unit
) {
    val ext = LocalStudioColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.CloudQueue,
                    contentDescription = null,
                    tint = ext.accentCyan
                )
            }
        },
        title = {
            Text(
                text = strings.consentTitle,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DisclosureRow(
                    label = strings.consentTask,
                    value = if (isBurmese) request.taskType.titleMy else request.taskType.titleEn
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                DisclosureRow(
                    label = strings.consentData,
                    value = if (isBurmese) request.taskType.dataUploadedMy else request.taskType.dataUploadedEn
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                DisclosureRow(
                    label = strings.consentCost,
                    value = if (isBurmese) request.taskType.estimatedCostMy else request.taskType.estimatedCostEn
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                DisclosureRow(
                    label = strings.consentRetention,
                    value = if (isBurmese) request.retentionPolicyMy else request.retentionPolicyEn
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onDismiss()
                        request.onApproveCloud()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("approve_cloud_ai_button")
                ) {
                    Text(strings.approveCloudAi)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        request.onUseOnDeviceFallback()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("use_on_device_ai_button")
                ) {
                    Text(strings.useOnDeviceFallback)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(strings.cancel)
                }
            }
        }
    )
}

@Composable
private fun DisclosureRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
