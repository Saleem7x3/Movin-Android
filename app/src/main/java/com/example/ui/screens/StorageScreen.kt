package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.MovinCard
import com.example.ui.components.StatusPill
import com.example.ui.state.MediaLibrary
import com.example.ui.state.MovinUiState
import com.example.ui.state.ServiceKind
import com.example.ui.state.ServiceStatus
import com.example.ui.state.StorageCategory
import com.example.ui.state.StorageSegment
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MovinTheme
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun StorageScreen(
    uiState: MovinUiState,
    onPickRootFolder: () -> Unit,
    onCopyWebDavUrl: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onScanLibrary: (MediaLibrary) -> Unit,
    onAddLibrary: (name: String, isTv: Boolean) -> Unit,
    onRemoveLibrary: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors
    var showManageDialog by remember { mutableStateOf(false) }
    var copiedWebDav by remember { mutableStateOf(false) }

    LaunchedEffect(copiedWebDav) {
        if (copiedWebDav) {
            delay(1800L)
            copiedWebDav = false
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("storage_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Active Root Storage Card
        item {
            MovinCard(cornerRadius = 20.dp) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Storage,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.storage_active_root),
                                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                    color = colors.primary,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = uiState.rootStoragePath,
                                    style = MonoCodeStyle.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.primary)
                                .clickable(onClick = onPickRootFolder)
                                .padding(horizontal = 13.dp, vertical = 8.dp)
                                .testTag("storage_change_path_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(R.string.storage_change),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                        }
                    }

                    // Capacity bar & legend
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${uiState.usedSpaceFormatted} used of ${uiState.totalSpaceFormatted}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = colors.textMuted,
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f%% Capacity", uiState.capacityPercent),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.primary,
                            )
                        }

                        // Multi-segment bar
                        val sumBytes = uiState.storageSegments.sumOf { it.sizeBytes.coerceAtLeast(0L) }
                        val visibleSegments = if (sumBytes > 0L) {
                            uiState.storageSegments.filter { it.sizeBytes > 0L }
                        } else {
                            listOf(StorageSegment(StorageCategory.FREE, "Free", 1L))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(13.dp)
                                .clip(CircleShape)
                                .background(if (colors.isDark) colors.border else colors.segmentTrack)
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            visibleSegments.forEachIndexed { idx, segment ->
                                val rawFraction = if (sumBytes > 0L) {
                                    segment.sizeBytes.toFloat() / sumBytes.toFloat()
                                } else {
                                    1f
                                }
                                val weight = rawFraction.coerceAtLeast(0.03f)
                                val segShape = when {
                                    visibleSegments.size == 1 -> CircleShape
                                    idx == 0 -> RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)
                                    idx == visibleSegments.lastIndex -> RoundedCornerShape(
                                        topEnd = 8.dp,
                                        bottomEnd = 8.dp,
                                    )
                                    else -> RoundedCornerShape(2.dp)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(weight)
                                        .fillMaxHeight()
                                        .clip(segShape)
                                        .background(segmentColor(segment.category)),
                                )
                            }
                        }

                        // 2-Column Legend Grid
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            uiState.storageSegments.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    pair.forEach { segment ->
                                        LegendChip(
                                            segment = segment,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // WebDAV Server Card
        item {
            MovinCard(cornerRadius = 20.dp) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lan,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = stringResource(R.string.storage_webdav_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary,
                                )
                                Text(
                                    text = stringResource(R.string.storage_webdav_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                            }
                        }

                        val webDavRunning = uiState.services
                            .firstOrNull { it.kind == ServiceKind.COPYPARTY }
                            ?.status == ServiceStatus.RUNNING
                        val webDavDot = if (webDavRunning) colors.success else colors.error
                        val webDavText = if (webDavRunning) colors.successText else colors.error
                        StatusPill(
                            label = if (webDavRunning) {
                                stringResource(R.string.storage_webdav_active)
                            } else {
                                stringResource(R.string.dashboard_status_stopped)
                            },
                            dotColor = webDavDot,
                            contentColor = webDavText,
                            backgroundColor = webDavDot.copy(alpha = if (colors.isDark) 0.16f else 0.12f),
                            borderColor = webDavDot.copy(alpha = 0.25f),
                            pulsing = webDavRunning,
                        )
                    }

                    // Server URL Box
                    val copyBtnBg by animateColorAsState(
                        targetValue = if (copiedWebDav) colors.success else colors.primary,
                        label = "webDavCopyBg",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (colors.isDark) colors.background else colors.inset)
                            .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.storage_server_url),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = uiState.webDavUrl,
                                style = MonoCodeStyle.copy(fontSize = 13.5.sp),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(copyBtnBg)
                                .clickable {
                                    copiedWebDav = true
                                    onCopyWebDavUrl(uiState.webDavUrl)
                                }
                                .testTag("copy_webdav_button"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (copiedWebDav) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = stringResource(R.string.cd_copy_webdav),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Username & Password Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (colors.isDark) colors.background else colors.inset)
                                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.storage_username),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textMuted,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = uiState.webDavUsername,
                                style = MonoCodeStyle.copy(fontSize = 13.5.sp),
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (colors.isDark) colors.background else colors.inset)
                                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.storage_password),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textMuted,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = if (uiState.isWebDavPasswordVisible) {
                                        uiState.webDavPassword
                                    } else {
                                        "••••••••"
                                    },
                                    style = MonoCodeStyle.copy(fontSize = 13.5.sp),
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onTogglePasswordVisibility)
                                    .testTag("toggle_webdav_password_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (uiState.isWebDavPasswordVisible) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Filled.Visibility
                                    },
                                    contentDescription = stringResource(R.string.cd_toggle_password),
                                    tint = colors.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Managed Libraries Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.storage_managed_libraries),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary,
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showManageDialog = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("manage_libraries_button"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.storage_manage),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Library Cards
        items(uiState.libraries, key = { it.id }) { library ->
            LibraryItemCard(
                library = library,
                onScan = { onScanLibrary(library) },
                onRemove = { onRemoveLibrary(library.id) },
            )
        }

        // Pro-tip Banner
        item {
            MovinCard(cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.warning.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lightbulb,
                            contentDescription = null,
                            tint = colors.warning,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.storage_tip_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.textPrimary,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(R.string.storage_tip_body),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = colors.textMuted,
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }

    if (showManageDialog) {
        ManageLibrariesDialog(
            onAdd = { name, isTv ->
                onAddLibrary(name, isTv)
                showManageDialog = false
            },
            onDismiss = { showManageDialog = false },
        )
    }
}

@Composable
private fun segmentColor(category: StorageCategory): Color {
    val colors = MovinTheme.colors
    return when (category) {
        StorageCategory.MOVIES -> colors.primary
        StorageCategory.TV_SHOWS -> colors.indigo
        StorageCategory.MUSIC -> colors.warning
        StorageCategory.BACKUPS -> colors.chevron
        StorageCategory.FREE -> if (colors.isDark) colors.border else colors.card
    }
}

@Composable
private fun LegendChip(
    segment: StorageSegment,
    modifier: Modifier = Modifier,
) {
    val colors = MovinTheme.colors
    val dotColor = segmentColor(segment.category)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor)
                .then(
                    if (segment.category == StorageCategory.FREE) {
                        Modifier.border(1.dp, colors.borderSubtle, CircleShape)
                    } else {
                        Modifier
                    },
                ),
        )
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = colors.textMuted)) {
                    append("${segment.label} ")
                }
                withStyle(SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.SemiBold)) {
                    append(segment.formattedSize)
                }
            },
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibraryItemCard(
    library: MediaLibrary,
    onScan: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MovinTheme.colors
    val accent = if (library.isTv) colors.indigo else colors.primary
    var menuExpanded by remember { mutableStateOf(false) }

    MovinCard(
        modifier = Modifier.testTag("library_card_${library.id}"),
        cornerRadius = 20.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (library.isTv) Icons.Filled.Tv else Icons.Filled.Movie,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column {
                    Text(
                        text = library.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${library.formattedSize} • ${library.fileCount} files",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textMuted,
                    )
                }
            }

            Box {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(colors.inset)
                        .clickable { menuExpanded = true }
                        .testTag("library_menu_${library.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.cd_library_options),
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = colors.card,
                ) {
                    DropdownMenuItem(
                        text = { Text("Rescan Library", color = colors.textPrimary) },
                        leadingIcon = {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = colors.primary)
                        },
                        onClick = {
                            menuExpanded = false
                            onScan()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove Library", color = colors.error) },
                        leadingIcon = {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = colors.error)
                        },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ManageLibrariesDialog(
    onAdd: (name: String, isTv: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MovinTheme.colors
    var name by remember { mutableStateOf("") }
    var isTv by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Add Media Library",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Library Name (e.g. Anime, Documentaries)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_library_name_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "Movies", true to "TV / Series").forEach { (tvFlag, label) ->
                        val selected = isTv == tvFlag
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) colors.primary else colors.inset,
                            border = BorderStroke(1.dp, if (selected) colors.primary else colors.border),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { isTv = tvFlag },
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (tvFlag) Icons.Filled.Tv else Icons.Filled.Movie,
                                    contentDescription = null,
                                    tint = if (selected) Color.White else colors.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color.White else colors.textPrimary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onAdd(name, isTv) },
                modifier = Modifier.testTag("confirm_add_library_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add", color = colors.primary, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = colors.textMuted)
            }
        },
    )
}
