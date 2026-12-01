package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.IosToggleSwitch
import com.example.ui.components.MovinCard
import com.example.ui.components.StatusPill
import com.example.ui.state.AppThemeMode
import com.example.ui.state.MovinUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MovinTheme

@Composable
fun SettingsScreen(
    uiState: MovinUiState,
    onSelectTheme: (AppThemeMode) -> Unit,
    onToggleAutoStart: (Boolean) -> Unit,
    onToggleWifiAwake: (Boolean) -> Unit,
    onConfirmBatteryExemption: () -> Unit,
    onToggleMdns: (Boolean) -> Unit,
    onUpdatePorts: (httpPort: Int, sshPort: Int) -> Unit,
    onExportConfig: () -> Unit,
    onReinstallRuntime: () -> Unit,
    onFactoryReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors
    var showPortDialog by remember { mutableStateOf(false) }
    var showReinstallDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Daemon Control Status Card
        item {
            MovinCard(cornerRadius = 18.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Tune,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.settings_daemon_control),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = uiState.runtimeVersion,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }

                    val daemonColor = if (uiState.isServerOnline) colors.success else colors.error
                    val daemonTextColor = if (uiState.isServerOnline) colors.successText else colors.error
                    StatusPill(
                        label = if (uiState.isServerOnline) {
                            stringResource(R.string.settings_active)
                        } else {
                            stringResource(R.string.settings_offline)
                        },
                        dotColor = daemonColor,
                        contentColor = daemonTextColor,
                        backgroundColor = daemonColor.copy(alpha = if (colors.isDark) 0.16f else 0.13f),
                        borderColor = daemonColor.copy(alpha = 0.25f),
                        pulsing = uiState.isServerOnline,
                    )
                }
            }
        }

        // Appearance & Theme Section
        item {
            SettingsGroupSection(title = stringResource(R.string.settings_section_appearance)) {
                MovinCard(cornerRadius = 18.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingsIconBadge(icon = Icons.Filled.Palette, containerColor = colors.primary)
                        Column {
                            Text(
                                text = stringResource(R.string.settings_theme_engine),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textPrimary,
                            )
                            Text(
                                text = stringResource(R.string.settings_theme_engine_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))
                    Box(modifier = Modifier.padding(12.dp)) {
                        ThemeSegmentedControl(
                            selectedMode = uiState.themeMode,
                            onSelectMode = onSelectTheme,
                        )
                    }
                }
            }
        }

        // Background Service Section
        item {
            SettingsGroupSection(title = stringResource(R.string.settings_section_background)) {
                MovinCard(cornerRadius = 18.dp) {
                    SettingsSwitchRow(
                        icon = Icons.Filled.PowerSettingsNew,
                        title = stringResource(R.string.settings_autostart),
                        subtitle = stringResource(R.string.settings_autostart_sub),
                        checked = uiState.autoStartOnBoot,
                        onCheckedChange = onToggleAutoStart,
                        switchTag = "switch_autostart",
                    )
                    HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))
                    SettingsSwitchRow(
                        icon = Icons.Filled.Wifi,
                        title = stringResource(R.string.settings_wifi_awake),
                        subtitle = stringResource(R.string.settings_wifi_awake_sub),
                        checked = uiState.keepWifiAwake,
                        onCheckedChange = onToggleWifiAwake,
                        switchTag = "switch_wifi_awake",
                    )
                    HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsIconBadge(
                                icon = Icons.Filled.BatteryChargingFull,
                                containerColor = colors.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_battery_opt),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (uiState.batteryExempted) {
                                        stringResource(R.string.settings_battery_opt_sub)
                                    } else {
                                        stringResource(R.string.settings_battery_opt_needed)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        val pillAccent = if (uiState.batteryExempted) colors.primary else colors.warning
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(pillAccent.copy(alpha = if (colors.isDark) 0.16f else 0.11f))
                                .border(1.dp, pillAccent.copy(alpha = 0.28f), CircleShape)
                                .clickable(onClick = onConfirmBatteryExemption)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("battery_exempted_button"),
                        ) {
                            Text(
                                text = if (uiState.batteryExempted) {
                                    stringResource(R.string.settings_exempted)
                                } else {
                                    stringResource(R.string.settings_optimize)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = pillAccent,
                            )
                        }
                    }
                }
            }
        }

        // Network & Discovery Section
        item {
            SettingsGroupSection(title = stringResource(R.string.settings_section_network)) {
                MovinCard(cornerRadius = 18.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsIconBadge(icon = Icons.Filled.Lan, containerColor = colors.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_mdns),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(color = colors.textMuted)) {
                                            append("Broadcast as ")
                                        }
                                        withStyle(
                                            SpanStyle(
                                                color = colors.textPrimary,
                                                fontFamily = JetBrainsMonoFontFamily,
                                            ),
                                        ) {
                                            append(uiState.mdnsHostname)
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        IosToggleSwitch(
                            checked = uiState.mdnsDiscoveryEnabled,
                            onCheckedChange = onToggleMdns,
                            testTag = "switch_mdns",
                        )
                    }

                    HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showPortDialog = true }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .testTag("settings_custom_ports_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsIconBadge(icon = Icons.Filled.Router, containerColor = colors.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_custom_ports),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = "HTTP: ${uiState.customHttpPort} | SSH: ${uiState.customSshPort}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (colors.isDark) colors.inset else colors.segmentTrack)
                                .clickable { showPortDialog = true }
                                .testTag("edit_ports_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = stringResource(R.string.cd_edit_ports),
                                tint = colors.textPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // System Maintenance Section
        item {
            SettingsGroupSection(title = stringResource(R.string.settings_section_maintenance)) {
                MovinCard(cornerRadius = 18.dp) {
                    SettingsActionRow(
                        icon = Icons.Filled.Download,
                        iconBg = colors.primary,
                        title = stringResource(R.string.settings_export_config),
                        subtitle = stringResource(R.string.settings_export_config_sub),
                        titleColor = colors.textPrimary,
                        onClick = onExportConfig,
                        testTag = "settings_export_config",
                    )
                    HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))
                    SettingsActionRow(
                        icon = Icons.Filled.Terminal,
                        iconBg = colors.primary,
                        title = stringResource(R.string.settings_reinstall_runtime),
                        subtitle = stringResource(R.string.settings_reinstall_runtime_sub),
                        titleColor = colors.textPrimary,
                        onClick = { showReinstallDialog = true },
                        testTag = "settings_reinstall_runtime",
                    )
                    HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))
                    SettingsActionRow(
                        icon = Icons.Filled.Warning,
                        iconBg = colors.error,
                        title = stringResource(R.string.settings_factory_reset),
                        subtitle = stringResource(R.string.settings_factory_reset_sub),
                        titleColor = colors.error,
                        onClick = { showResetDialog = true },
                        testTag = "settings_factory_reset",
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(8.dp)) }
    }

    if (showPortDialog) {
        CustomPortsDialog(
            currentHttpPort = uiState.customHttpPort,
            currentSshPort = uiState.customSshPort,
            onSave = { http, ssh ->
                onUpdatePorts(http, ssh)
                showPortDialog = false
            },
            onDismiss = { showPortDialog = false },
        )
    }

    if (showReinstallDialog) {
        AlertDialog(
            onDismissRequest = { showReinstallDialog = false },
            containerColor = colors.card,
            title = {
                Text(
                    text = stringResource(R.string.settings_reinstall_runtime),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                )
            },
            text = {
                Text(
                    text = "This stops active services, refreshes the local Movin runtime workspace and bridge scripts, and returns to the Bootstrap Setup checklist.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showReinstallDialog = false
                        onReinstallRuntime()
                    },
                    modifier = Modifier.testTag("confirm_reinstall_button"),
                ) {
                    Text(stringResource(R.string.action_confirm), color = colors.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReinstallDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = colors.textMuted)
                }
            },
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = colors.card,
            title = {
                Text(
                    text = stringResource(R.string.settings_factory_reset),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.error,
                )
            },
            text = {
                Text(
                    text = "Are you sure you want to factory reset Movin Server? All persisted preferences, credentials, and runtime workspace files will be wiped.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetDialog = false
                        onFactoryReset()
                    },
                    modifier = Modifier.testTag("confirm_factory_reset_button"),
                ) {
                    Text(stringResource(R.string.action_reset), color = colors.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = colors.textMuted)
                }
            },
        )
    }
}

@Composable
private fun SettingsGroupSection(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = MovinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.8.sp,
            ),
            color = colors.textMuted,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        content()
    }
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    containerColor: Color,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun ThemeSegmentedControl(
    selectedMode: AppThemeMode,
    onSelectMode: (AppThemeMode) -> Unit,
) {
    val colors = MovinTheme.colors
    val options = listOf(
        AppThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
        AppThemeMode.APPLE_LIGHT to stringResource(R.string.settings_theme_light),
        AppThemeMode.OLED_DARK to stringResource(R.string.settings_theme_dark),
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.segmentTrack)
            .border(1.dp, colors.border.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (mode, label) ->
            val selected = mode == selectedMode
            val bg by animateColorAsState(
                targetValue = if (selected) colors.segmentActive else Color.Transparent,
                label = "themeSegmentBg",
            )
            val textColor by animateColorAsState(
                targetValue = if (selected) colors.textPrimary else colors.textMuted,
                label = "themeSegmentText",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(bg)
                    .clickable { onSelectMode(mode) }
                    .testTag("theme_option_${mode.name.lowercase()}"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = textColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTag: String,
) {
    val colors = MovinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsIconBadge(icon = icon, containerColor = colors.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IosToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            testTag = switchTag,
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    iconBg: Color,
    title: String,
    subtitle: String,
    titleColor: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = MovinTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsIconBadge(icon = icon, containerColor = iconBg)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = titleColor,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            }
        }
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = colors.chevron,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CustomPortsDialog(
    currentHttpPort: Int,
    currentSshPort: Int,
    onSave: (httpPort: Int, sshPort: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MovinTheme.colors
    var httpText by remember { mutableStateOf(currentHttpPort.toString()) }
    var sshText by remember { mutableStateOf(currentSshPort.toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Custom Server Ports",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = httpText,
                    onValueChange = {
                        httpText = it.filter { ch -> ch.isDigit() }.take(5)
                        errorText = null
                    },
                    label = { Text("HTTP Port (1–65535)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("http_port_input"),
                )
                OutlinedTextField(
                    value = sshText,
                    onValueChange = {
                        sshText = it.filter { ch -> ch.isDigit() }.take(5)
                        errorText = null
                    },
                    label = { Text("SSH Port (1–65535)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ssh_port_input"),
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val http = httpText.toIntOrNull()
                    val ssh = sshText.toIntOrNull()
                    if (http == null || http !in 1..65535 || ssh == null || ssh !in 1..65535) {
                        errorText = "Enter valid port numbers between 1 and 65535."
                    } else {
                        onSave(http, ssh)
                    }
                },
                modifier = Modifier.testTag("save_ports_button"),
            ) {
                Text(stringResource(R.string.action_save), color = colors.primary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = colors.textMuted)
            }
        },
    )
}
