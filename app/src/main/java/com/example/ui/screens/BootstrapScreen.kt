package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.MovinCard
import com.example.ui.state.AppThemeMode
import com.example.ui.state.BootstrapStep
import com.example.ui.state.BootstrapStepIcon
import com.example.ui.state.BootstrapStepStatus
import com.example.ui.state.MovinUiState
import com.example.ui.theme.MonoBadgeStyle
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MovinTheme

@Composable
fun BootstrapScreen(
    uiState: MovinUiState,
    onSelectTheme: (AppThemeMode) -> Unit,
    onGrantStorage: () -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onInitializeServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors
    val progressTarget = uiState.bootstrapProgressPercent / 100f
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "bootstrapProgress",
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("bootstrap_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Large Title & Sun/Moon Pill Switcher
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 30.sp),
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.app_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )
                }
                ThemeSunMoonToggle(
                    isDark = colors.isDark,
                    onSelectLight = { onSelectTheme(AppThemeMode.APPLE_LIGHT) },
                    onSelectDark = { onSelectTheme(AppThemeMode.OLED_DARK) },
                )
            }
        }

        // Bootstrap Progress Card
        item {
            MovinCard(cornerRadius = 18.dp) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.bootstrap_progress_label),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            ),
                            color = colors.textMuted,
                        )
                        Text(
                            text = "${uiState.bootstrapProgressPercent}%",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                            ),
                            color = colors.primary,
                        )
                    }

                    // Progress track
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(if (colors.isDark) colors.border else colors.segmentTrack),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedProgress)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(colors.primary),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val verifiedText = when {
                            uiState.isBootstrapRunning && !uiState.bootstrapStatusMessage.isNullOrBlank() ->
                                uiState.bootstrapStatusMessage
                            uiState.completedBootstrapCount >= uiState.bootstrapSteps.size ->
                                "All ${uiState.bootstrapSteps.size} tasks verified"
                            else ->
                                "${uiState.completedBootstrapCount} of ${uiState.bootstrapSteps.size} tasks verified"
                        }
                        Text(
                            text = verifiedText,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        Text(
                            text = when {
                                uiState.isBootstrapRunning -> stringResource(R.string.bootstrap_initializing)
                                uiState.bootstrapProgressPercent == 100 -> stringResource(R.string.bootstrap_ready)
                                else -> stringResource(R.string.bootstrap_almost_ready)
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.primary,
                        )
                    }
                }
            }
        }

        // Grouped Step Checklist Card
        item {
            MovinCard(cornerRadius = 18.dp) {
                uiState.bootstrapSteps.forEachIndexed { index, step ->
                    BootstrapStepRow(
                        step = step,
                        onActionClick = {
                            when (step.id) {
                                "storage_access" -> onGrantStorage()
                                "battery_opt" -> onRequestBatteryExemption()
                            }
                        },
                    )
                    if (index < uiState.bootstrapSteps.lastIndex) {
                        HorizontalDivider(thickness = 1.dp, color = colors.border)
                    }
                }
            }
        }

        // Initialize Server CTA Button
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = onInitializeServer,
                enabled = !uiState.isBootstrapRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .shadow(
                        elevation = if (colors.isDark) 14.dp else 10.dp,
                        shape = RoundedCornerShape(14.dp),
                        ambientColor = colors.primary.copy(alpha = 0.45f),
                        spotColor = colors.primary.copy(alpha = 0.45f),
                    )
                    .testTag("initialize_server_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = Color.White,
                    disabledContainerColor = colors.primary.copy(alpha = 0.72f),
                    disabledContentColor = Color.White,
                ),
            ) {
                if (uiState.isBootstrapRunning) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (uiState.isBootstrapRunning) {
                        stringResource(R.string.bootstrap_initializing)
                    } else {
                        stringResource(R.string.bootstrap_initialize_cta)
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ThemeSunMoonToggle(
    isDark: Boolean,
    onSelectLight: () -> Unit,
    onSelectDark: () -> Unit,
) {
    val colors = MovinTheme.colors
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (colors.isDark) colors.inset else colors.segmentTrack)
            .border(1.dp, colors.border, CircleShape)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val lightBg by animateColorAsState(
            targetValue = if (!isDark) Color.White else Color.Transparent,
            label = "lightPill",
        )
        val darkBg by animateColorAsState(
            targetValue = if (isDark) colors.border else Color.Transparent,
            label = "darkPill",
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(32.dp)
                .clip(CircleShape)
                .background(lightBg)
                .clickable(onClick = onSelectLight)
                .testTag("bootstrap_light_toggle"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.LightMode,
                contentDescription = stringResource(R.string.cd_light_mode),
                tint = if (!isDark) Color.Black else colors.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(32.dp)
                .clip(CircleShape)
                .background(darkBg)
                .clickable(onClick = onSelectDark)
                .testTag("bootstrap_dark_toggle"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.DarkMode,
                contentDescription = stringResource(R.string.cd_dark_mode),
                tint = if (isDark) Color.White else colors.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun BootstrapStepRow(
    step: BootstrapStep,
    onActionClick: () -> Unit,
) {
    val colors = MovinTheme.colors
    val rowBg = when (step.status) {
        BootstrapStepStatus.PENDING_ACTION -> colors.primary.copy(alpha = if (colors.isDark) 0.12f else 0.06f)
        else -> Color.Transparent
    }
    val rowAlpha = if (step.status == BootstrapStepStatus.QUEUED) 0.72f else 1f
    val isInteractiveStep = step.status != BootstrapStepStatus.DONE &&
        (step.id == "storage_access" || step.id == "battery_opt")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .then(
                if (isInteractiveStep) Modifier.clickable(onClick = onActionClick) else Modifier,
            )
            .alpha(rowAlpha)
            .padding(horizontal = 14.dp, vertical = 14.dp),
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
            val circleBg = when (step.status) {
                BootstrapStepStatus.DONE -> colors.success.copy(alpha = 0.16f)
                BootstrapStepStatus.PENDING_ACTION -> colors.primary
                BootstrapStepStatus.QUEUED -> if (colors.isDark) colors.border else colors.segmentTrack
            }
            val iconTint = when (step.status) {
                BootstrapStepStatus.DONE -> colors.success
                BootstrapStepStatus.PENDING_ACTION -> Color.White
                BootstrapStepStatus.QUEUED -> colors.textMuted
            }
            val iconVector = when (step.icon) {
                BootstrapStepIcon.CHECK -> Icons.Filled.Check
                BootstrapStepIcon.STORAGE -> Icons.Filled.FolderOpen
                BootstrapStepIcon.BATTERY -> Icons.Filled.BatteryAlert
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(circleBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = iconVector,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = step.subtitle,
                    style = MonoCodeStyle.copy(fontSize = 11.5.sp),
                    color = if (step.status == BootstrapStepStatus.PENDING_ACTION) colors.primary else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        when (step.status) {
            BootstrapStepStatus.DONE -> {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.success.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bootstrap_status_done),
                        style = MonoBadgeStyle,
                        color = colors.success,
                    )
                }
            }
            BootstrapStepStatus.PENDING_ACTION -> {
                val buttonTag = if (step.id == "battery_opt") {
                    "grant_battery_button"
                } else {
                    "grant_storage_button"
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary)
                        .clickable(onClick = onActionClick)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(buttonTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bootstrap_grant),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            BootstrapStepStatus.QUEUED -> {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (colors.isDark) colors.border else colors.segmentTrack)
                        .then(
                            if (isInteractiveStep) Modifier.clickable(onClick = onActionClick) else Modifier,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bootstrap_status_queued),
                        style = MonoBadgeStyle,
                        color = colors.textMuted,
                    )
                }
            }
        }
    }
}
