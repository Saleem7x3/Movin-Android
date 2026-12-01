package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.MovinCard
import com.example.ui.components.StatusPill
import com.example.ui.state.MovinUiState
import com.example.ui.state.ServerService
import com.example.ui.state.ServiceKind
import com.example.ui.state.ServiceStatus
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MovinTheme

@Composable
fun DashboardScreen(
    uiState: MovinUiState,
    onCopyIp: () -> Unit,
    onOpenQr: () -> Unit,
    onServiceAction: (serviceId: String, action: String) -> Unit,
    onLaunchService: (ServerService) -> Unit,
    onCopySsh: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors
    var animateRings by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { animateRings = true }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Top Status & LAN Address Card
        item {
            MovinCard(cornerRadius = 20.dp) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val statusColor = if (uiState.isServerOnline) colors.success else colors.error
                        val statusTextColor = if (uiState.isServerOnline) colors.successText else colors.error
                        StatusPill(
                            label = if (uiState.isServerOnline) {
                                stringResource(R.string.dashboard_server_online)
                            } else {
                                stringResource(R.string.dashboard_server_offline)
                            },
                            dotColor = statusColor,
                            contentColor = statusTextColor,
                            backgroundColor = statusColor.copy(alpha = if (colors.isDark) 0.16f else 0.12f),
                            borderColor = statusColor.copy(alpha = 0.28f),
                            pulsing = uiState.isServerOnline,
                        )
                        val wakeColor = if (uiState.isWakeLockActive) colors.primary else colors.textMuted
                        StatusPill(
                            label = stringResource(R.string.dashboard_wake_lock),
                            icon = Icons.Filled.Bolt,
                            contentColor = wakeColor,
                            backgroundColor = wakeColor.copy(alpha = if (colors.isDark) 0.16f else 0.10f),
                            borderColor = wakeColor.copy(alpha = 0.25f),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.inset)
                            .border(1.dp, colors.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.dashboard_lan_address),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = uiState.lanIp,
                                    style = MonoCodeStyle.copy(
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = colors.textPrimary,
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClick = onCopyIp)
                                        .testTag("copy_ip_button"),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = stringResource(R.string.cd_copy_ip),
                                        tint = colors.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.primary)
                                .clickable(onClick = onOpenQr)
                                .testTag("card_qr_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCode2,
                                contentDescription = stringResource(R.string.cd_open_qr),
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

        // 3-Column Circular Telemetry Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TelemetryGaugeCard(
                    valueText = "${uiState.cpuLoadPercent}%",
                    label = stringResource(R.string.dashboard_cpu_load),
                    fraction = if (animateRings) uiState.cpuLoadPercent / 100f else 0f,
                    ringColor = colors.primary,
                    modifier = Modifier.weight(1f),
                )
                TelemetryGaugeCard(
                    valueText = "${uiState.ramLoadPercent}%",
                    label = uiState.ramLabel,
                    fraction = if (animateRings) uiState.ramLoadPercent / 100f else 0f,
                    ringColor = colors.ramAccent,
                    modifier = Modifier.weight(1f),
                )
                TelemetryGaugeCard(
                    valueText = uiState.freeSpaceCompactLabel,
                    label = stringResource(R.string.dashboard_free_space),
                    fraction = if (animateRings) uiState.freeSpaceFraction else 0f,
                    ringColor = colors.warning,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Active Services Section Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.dashboard_active_services),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                )
                Text(
                    text = "${uiState.runningServicesCount} running",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                    modifier = Modifier.testTag("running_services_count"),
                )
            }
        }

        // Active Service Cards
        items(uiState.services, key = { it.id }) { service ->
            ServiceControlCard(
                service = service,
                onAction = { action -> onServiceAction(service.id, action) },
                onLaunch = { onLaunchService(service) },
                onCopySsh = { cmd -> onCopySsh(cmd) },
            )
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
private fun TelemetryGaugeCard(
    valueText: String,
    label: String,
    fraction: Float,
    ringColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors
    val animatedFraction by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "gaugeSweep",
    )

    MovinCard(modifier = modifier, cornerRadius = 18.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.size(56.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 5.dp.toPx()
                    drawArc(
                        color = colors.border,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = animatedFraction * 360f,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                    maxLines = 1,
                )
            }
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ServiceControlCard(
    service: ServerService,
    onAction: (String) -> Unit,
    onLaunch: () -> Unit,
    onCopySsh: (String) -> Unit,
) {
    val colors = MovinTheme.colors

    val (badgeIcon, iconTint) = when (service.kind) {
        ServiceKind.JELLYFIN -> Icons.Filled.Movie to colors.primary
        ServiceKind.COPYPARTY -> Icons.Filled.FolderShared to colors.primary
        ServiceKind.OPENSSH -> Icons.Filled.Terminal to colors.warning
    }

    val (statusLabel, statusColor, statusTextColor) = when (service.status) {
        ServiceStatus.RUNNING -> Triple(
            stringResource(R.string.dashboard_status_running),
            colors.success,
            colors.successText,
        )
        ServiceStatus.INITIALIZING -> Triple(
            stringResource(R.string.dashboard_status_initializing),
            colors.warning,
            colors.warning,
        )
        ServiceStatus.STOPPED -> Triple(
            stringResource(R.string.dashboard_status_stopped),
            colors.error,
            colors.error,
        )
        ServiceStatus.RESTARTING -> Triple(
            stringResource(R.string.dashboard_status_restarting),
            colors.warning,
            colors.warning,
        )
    }

    MovinCard(
        modifier = Modifier.testTag("service_card_${service.id}"),
        cornerRadius = 18.dp,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(iconTint.copy(alpha = if (colors.isDark) 0.16f else 0.11f))
                            .border(
                                width = 1.dp,
                                color = iconTint.copy(alpha = if (colors.isDark) 0.25f else 0.14f),
                                shape = RoundedCornerShape(14.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column {
                        Text(
                            text = service.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Port ${service.port}",
                            style = MonoCodeStyle.copy(fontSize = 12.5.sp),
                            color = colors.textMuted,
                        )
                    }
                }

                StatusPill(
                    label = statusLabel,
                    dotColor = statusColor,
                    contentColor = statusTextColor,
                    backgroundColor = statusColor.copy(alpha = if (colors.isDark) 0.16f else 0.11f),
                    borderColor = statusColor.copy(alpha = 0.28f),
                    pulsing = service.status == ServiceStatus.RESTARTING || service.status == ServiceStatus.INITIALIZING,
                )
            }

            if (service.sshCommand != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.inset)
                        .border(1.dp, colors.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            tint = colors.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = service.sshCommand,
                            style = MonoCodeStyle.copy(fontSize = 12.5.sp),
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.card)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onCopySsh(service.sshCommand) }
                            .testTag("copy_ssh_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_ssh),
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            } else {
                HorizontalDivider(thickness = 1.dp, color = colors.border.copy(alpha = 0.7f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ServiceIconActionButton(
                            icon = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.cd_service_start),
                            tint = if (service.status == ServiceStatus.RUNNING) colors.primary else colors.textPrimary,
                            onClick = { onAction("start") },
                            testTag = "service_${service.id}_start",
                        )
                        ServiceIconActionButton(
                            icon = Icons.Filled.Stop,
                            contentDescription = stringResource(R.string.cd_service_stop),
                            tint = if (service.status == ServiceStatus.STOPPED) colors.error else colors.textPrimary,
                            onClick = { onAction("stop") },
                            testTag = "service_${service.id}_stop",
                        )
                        ServiceIconActionButton(
                            icon = Icons.Filled.RestartAlt,
                            contentDescription = stringResource(R.string.cd_service_restart),
                            tint = colors.textPrimary,
                            onClick = { onAction("restart") },
                            testTag = "service_${service.id}_restart",
                        )
                    }

                    val launchIcon = if (service.kind == ServiceKind.COPYPARTY) {
                        Icons.Filled.FolderOpen
                    } else {
                        Icons.AutoMirrored.Filled.OpenInNew
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.primary)
                            .clickable(onClick = onLaunch)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("service_${service.id}_open"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = service.primaryActionLabel ?: stringResource(R.string.dashboard_open_web_ui),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                            color = Color.White,
                        )
                        Icon(
                            imageVector = launchIcon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServiceIconActionButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    val colors = MovinTheme.colors
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.inset)
            .border(1.dp, colors.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}
