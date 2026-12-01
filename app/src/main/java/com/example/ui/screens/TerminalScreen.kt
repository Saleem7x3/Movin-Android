package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.MovinCard
import com.example.ui.components.PulsingStatusDot
import com.example.ui.state.LogEntry
import com.example.ui.state.LogFilter
import com.example.ui.state.LogLevel
import com.example.ui.state.MovinUiState
import com.example.ui.state.ShellEntry
import com.example.ui.state.TerminalMode
import com.example.ui.theme.MonoConsoleStyle
import com.example.ui.theme.MovinTheme
import kotlinx.coroutines.delay

@Composable
fun TerminalScreen(
    uiState: MovinUiState,
    onSelectMode: (TerminalMode) -> Unit,
    onSelectFilter: (LogFilter) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onCopyLogs: (String) -> Unit,
    onShellInputChange: (String) -> Unit,
    onSubmitShellCommand: () -> Unit,
    onQuickKey: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("terminal_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Segmented Control (Service Logs | Linux Shell)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.segmentTrack)
                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TerminalSegmentButton(
                label = stringResource(R.string.terminal_tab_logs),
                selected = uiState.terminalMode == TerminalMode.LOGS,
                onClick = { onSelectMode(TerminalMode.LOGS) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_segment_logs"),
            )
            TerminalSegmentButton(
                label = stringResource(R.string.terminal_tab_shell),
                selected = uiState.terminalMode == TerminalMode.SHELL,
                onClick = { onSelectMode(TerminalMode.SHELL) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("terminal_segment_shell"),
            )
        }

        AnimatedContent(
            targetState = uiState.terminalMode,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "terminalModeSwitch",
            modifier = Modifier.weight(1f),
        ) { mode ->
            when (mode) {
                TerminalMode.LOGS -> ServiceLogsPane(
                    uiState = uiState,
                    onSelectFilter = onSelectFilter,
                    onToggleAutoScroll = onToggleAutoScroll,
                    onCopyLogs = onCopyLogs,
                )
                TerminalMode.SHELL -> LinuxShellPane(
                    uiState = uiState,
                    onShellInputChange = onShellInputChange,
                    onSubmitShellCommand = onSubmitShellCommand,
                    onQuickKey = onQuickKey,
                )
            }
        }
    }
}

@Composable
private fun TerminalSegmentButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors
    val bg by animateColorAsState(
        targetValue = if (selected) colors.segmentActive else Color.Transparent,
        label = "segmentBg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.textPrimary else colors.textMuted,
        label = "segmentText",
    )

    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = textColor,
        )
    }
}

@Composable
private fun ServiceLogsPane(
    uiState: MovinUiState,
    onSelectFilter: (LogFilter) -> Unit,
    onToggleAutoScroll: () -> Unit,
    onCopyLogs: (String) -> Unit,
) {
    val colors = MovinTheme.colors
    val logListState = rememberLazyListState()
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1500L)
            copiedFeedback = false
        }
    }

    val lastLogKey = uiState.filteredLogs.lastOrNull()?.let { "${it.id}:${it.timestamp}:${it.message}" }
    LaunchedEffect(uiState.filteredLogs.size, lastLogKey, uiState.autoScrollLogs) {
        if (uiState.autoScrollLogs && uiState.filteredLogs.isNotEmpty()) {
            logListState.animateScrollToItem(uiState.filteredLogs.lastIndex)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Horizontal Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LogFilter.entries.forEach { filter ->
                val selected = filter == uiState.selectedLogFilter
                Surface(
                    shape = CircleShape,
                    color = if (selected) colors.primary else colors.card,
                    border = BorderStroke(
                        1.dp,
                        if (selected) colors.primary else colors.border,
                    ),
                    modifier = Modifier
                        .clickable { onSelectFilter(filter) }
                        .testTag("log_filter_${filter.name.lowercase()}"),
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) Color.White else colors.textMuted,
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Live Streaming Status Bar
        MovinCard(cornerRadius = 16.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    PulsingStatusDot(
                        color = if (uiState.isServerOnline) colors.success else colors.warning,
                        size = 9.dp,
                        pulsing = uiState.isServerOnline,
                    )
                    Text(
                        text = stringResource(R.string.terminal_live_streaming),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.textPrimary,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.inset)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .clickable(onClick = onToggleAutoScroll)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("logs_auto_scroll_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerticalAlignBottom,
                            contentDescription = null,
                            tint = if (uiState.autoScrollLogs) colors.primary else colors.textMuted,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.terminal_auto_scroll),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (uiState.autoScrollLogs) colors.primary else colors.textMuted,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.inset)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .clickable {
                                val text = uiState.filteredLogs.joinToString("\n") {
                                    "${it.timestamp} ${it.level.tag} ${it.serviceLabel} ${it.message}"
                                }
                                copiedFeedback = true
                                onCopyLogs(text)
                            }
                            .testTag("logs_copy_button"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (copiedFeedback) Icons.Filled.Check else Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_logs),
                            tint = if (copiedFeedback) colors.success else colors.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // High-Contrast Console Log Output
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(18.dp),
            color = colors.terminalBg,
            border = BorderStroke(1.dp, colors.terminalBorder),
        ) {
            LazyColumn(
                state = logListState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (uiState.filteredLogs.isEmpty()) {
                    item {
                        Text(
                            text = "Waiting for daemon log events…",
                            style = MonoConsoleStyle,
                            color = colors.terminalMuted,
                        )
                    }
                } else {
                    items(uiState.filteredLogs, key = { it.id }) { entry ->
                        LogEntryRow(entry = entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogEntryRow(entry: LogEntry) {
    val colors = MovinTheme.colors
    val levelColor = when (entry.level) {
        LogLevel.INFO -> Color(0xFF3898FF)
        LogLevel.OK -> Color(0xFF30D158)
        LogLevel.WARN -> Color(0xFFFF9F0A)
        LogLevel.ERR -> Color(0xFFFF453A)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = entry.timestamp,
            style = MonoConsoleStyle,
            color = colors.terminalMuted,
        )
        Text(
            text = entry.level.tag,
            style = MonoConsoleStyle.copy(fontWeight = FontWeight.Bold),
            color = levelColor,
        )
        Text(
            text = "${entry.serviceLabel} ${entry.message}",
            style = MonoConsoleStyle,
            color = colors.terminalText,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LinuxShellPane(
    uiState: MovinUiState,
    onShellInputChange: (String) -> Unit,
    onSubmitShellCommand: () -> Unit,
    onQuickKey: (String) -> Unit,
) {
    val colors = MovinTheme.colors
    val shellListState = rememberLazyListState()
    val quickKeys = listOf("ESC", "TAB", "CTRL", "/", "-", "↑", "↓")

    val lastShellLineCount = uiState.shellHistory.lastOrNull()?.outputLines?.size ?: 0
    LaunchedEffect(uiState.shellHistory.size, lastShellLineCount) {
        if (uiState.shellHistory.isNotEmpty()) {
            shellListState.animateScrollToItem(uiState.shellHistory.size + 1)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Dark Console Shell Container
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(18.dp),
            color = colors.terminalBg,
            border = BorderStroke(1.dp, colors.terminalBorder),
        ) {
            LazyColumn(
                state = shellListState,
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.terminal_shell_banner),
                            style = MonoConsoleStyle,
                            color = colors.terminalMuted,
                        )
                        Text(
                            text = stringResource(R.string.terminal_shell_hint),
                            style = MonoConsoleStyle,
                            color = Color(0xFF3898FF),
                        )
                    }
                }

                items(uiState.shellHistory, key = { it.id }) { entry ->
                    ShellEntryBlock(entry = entry, promptUser = uiState.sshUser)
                }

                // Active Prompt Input Row
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${uiState.sshUser}@movin:~$",
                            style = MonoConsoleStyle.copy(fontWeight = FontWeight.SemiBold),
                            color = Color(0xFF30D158),
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (uiState.shellInput.isEmpty()) {
                                Text(
                                    text = if (uiState.isShellRunning) {
                                        "Send stdin (or tap CTRL to stop)…"
                                    } else {
                                        stringResource(R.string.terminal_shell_placeholder)
                                    },
                                    style = MonoConsoleStyle,
                                    color = colors.terminalMuted.copy(alpha = 0.7f),
                                )
                            }
                            BasicTextField(
                                value = uiState.shellInput,
                                onValueChange = onShellInputChange,
                                singleLine = true,
                                textStyle = MonoConsoleStyle.copy(color = colors.terminalText),
                                cursorBrush = SolidColor(Color(0xFF0A84FF)),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { onSubmitShellCommand() }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("shell_command_input"),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primary.copy(alpha = 0.22f))
                                .clickable(onClick = onSubmitShellCommand)
                                .testTag("shell_send_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Run command",
                                tint = Color(0xFF3898FF),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }

        // Quick-Key Bar (ESC, TAB, CTRL, /, -, ↑, ↓)
        MovinCard(cornerRadius = 14.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickKeys.forEach { key ->
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = colors.inset,
                        border = BorderStroke(1.dp, colors.borderSubtle.copy(alpha = 0.8f)),
                        modifier = Modifier
                            .clickable { onQuickKey(key) }
                            .testTag("shell_key_$key"),
                    ) {
                        Text(
                            text = key,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShellEntryBlock(
    entry: ShellEntry,
    promptUser: String,
) {
    val colors = MovinTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "$promptUser@movin:~$",
                style = MonoConsoleStyle.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFF30D158),
            )
            Text(
                text = entry.command,
                style = MonoConsoleStyle,
                color = colors.terminalText,
            )
        }
        val outColor = when {
            entry.isError -> Color(0xFFFF453A)
            entry.isAccent -> Color(0xFF3898FF)
            else -> colors.terminalMuted
        }
        entry.outputLines.forEach { line ->
            Text(
                text = line,
                style = MonoConsoleStyle,
                color = outColor,
            )
        }
    }
}
