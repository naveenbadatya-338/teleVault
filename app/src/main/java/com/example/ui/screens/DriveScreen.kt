package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.ForwardToInbox
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.DriveFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.model.DownloadProgressState
import com.example.ui.viewmodel.DriveSortBy
import com.example.util.Formatters
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriveScreen(
    folders: List<DriveFolderEntity>,
    selectedFolder: DriveFolderEntity?,
    folderItems: List<MediaItemEntity>,
    searchQuery: String,
    sortBy: DriveSortBy,
    sortAsc: Boolean,
    isGridView: Boolean,
    isSyncing: Boolean,
    downloadStates: Map<Int, DownloadProgressState>,
    onSearchChange: (String) -> Unit,
    onSortChange: (DriveSortBy) -> Unit,
    onToggleGridView: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (DriveFolderEntity) -> Unit,
    onCloseFolder: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (DriveFolderEntity, String) -> Unit,
    onDeleteFolder: (DriveFolderEntity) -> Unit,
    onDownloadItem: (MediaItemEntity) -> Unit,
    onShareItem: (MediaItemEntity) -> Unit,
    onMoveItem: (MediaItemEntity) -> Unit,
    onRenameItem: (MediaItemEntity, String) -> Unit,
    onDeleteItem: (MediaItemEntity) -> Unit,
    onPreviewMedia: (MediaItemEntity) -> Unit,
    onRequestThumbnail: (MediaItemEntity) -> Unit,
    trashedCount: Int = 0,
    onOpenTrash: () -> Unit = {},
    onToggleFolderLock: (DriveFolderEntity) -> Unit = {},
    onPreviewDocument: (MediaItemEntity) -> Unit = {},
    onForwardToSaved: (List<MediaItemEntity>) -> Unit = {},
    onBatchShare: (List<MediaItemEntity>) -> Unit = {},
    onBatchMove: (List<MediaItemEntity>) -> Unit = {},
    onBatchFavorite: (List<MediaItemEntity>) -> Unit = {},
    onBatchDelete: (List<MediaItemEntity>) -> Unit = {},
    gridColumns: Int = 2,
    onGridColumnsChange: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var currentColumns by remember(gridColumns) { androidx.compose.runtime.mutableIntStateOf(gridColumns.coerceIn(2, 4)) }
    var pinchAccum by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var folderActionTarget by remember { mutableStateOf<DriveFolderEntity?>(null) }
    var renameFolderTarget by remember { mutableStateOf<DriveFolderEntity?>(null) }
    var deleteFolderTarget by remember { mutableStateOf<DriveFolderEntity?>(null) }

    var actionTargetItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var renameTargetItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var deleteTargetItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var selectedIds by remember(selectedFolder?.chatId) { mutableStateOf<Set<String>>(emptySet()) }
    val inSelectionMode = selectedFolder != null && selectedIds.isNotEmpty()

    if (inSelectionMode) {
        BackHandler { selectedIds = emptySet() }
    } else if (selectedFolder != null) {
        BackHandler(onBack = onCloseFolder)
    }

    val selectedItems = remember(folderItems, selectedIds) {
        folderItems.filter { it.id in selectedIds }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (inSelectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedIds = emptySet() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                    }
                    Text("${selectedItems.size} selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        selectedIds = if (selectedIds.size == folderItems.size) emptySet()
                        else folderItems.map { it.id }.toSet()
                    }) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                    }
                    IconButton(onClick = { onBatchFavorite(selectedItems); selectedIds = emptySet() }) {
                        Icon(Icons.Rounded.Favorite, contentDescription = "Toggle favorite")
                    }
                    IconButton(onClick = { onForwardToSaved(selectedItems); selectedIds = emptySet() }) {
                        Icon(Icons.Rounded.ForwardToInbox, contentDescription = "Forward to Saved Messages")
                    }
                    IconButton(onClick = { onBatchShare(selectedItems); selectedIds = emptySet() }) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share selected")
                    }
                    IconButton(onClick = { onBatchMove(selectedItems); selectedIds = emptySet() }) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move selected")
                    }
                    IconButton(onClick = { onBatchDelete(selectedItems); selectedIds = emptySet() }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Move selected to Trash", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        } else {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (selectedFolder != null) 4.dp else 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedFolder != null) {
                IconButton(
                    onClick = onCloseFolder,
                    modifier = Modifier.testTag("drive_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to folders")
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = selectedFolder?.title ?: "Drive",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (selectedFolder != null) {
                        "${folderItems.size} file${if (folderItems.size == 1) "" else "s"} • Private Telegram channel"
                    } else {
                        "${folders.size} folder${if (folders.size == 1) "" else "s"} backed by private channels"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selectedFolder == null) {
                IconButton(onClick = onOpenTrash) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Trash ($trashedCount)",
                        tint = if (trashedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showCreateFolderDialog = true },
                    modifier = Modifier.testTag("create_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = stringResource(R.string.create_folder),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            } else {
                IconButton(
                    onClick = onToggleGridView,
                    modifier = Modifier.testTag("drive_toggle_view_button")
                ) {
                    Icon(
                        imageVector = if (isGridView) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view"
                    )
                }
            }
            IconButton(
                onClick = onRefresh,
                enabled = !isSyncing,
                modifier = Modifier.testTag("refresh_drive_button")
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Sync Drive")
                }
            }
        }
        }

        // Search input
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    if (selectedFolder != null) "Search files in ${selectedFolder.title}…"
                    else stringResource(R.string.search_files_hint)
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = Color.Transparent,
                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("drive_search_input")
        )

        if (selectedFolder != null) {
            // Sort chips inside folder
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DriveSortBy.entries.forEach { option ->
                    val selected = sortBy == option
                    FilterChip(
                        selected = selected,
                        onClick = { onSortChange(option) },
                        label = { Text(option.label) },
                        trailingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = if (sortAsc) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                    contentDescription = if (sortAsc) "Ascending" else "Descending",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier.testTag("drive_sort_${option.name.lowercase()}")
                    )
                }
            }
        }

        if (selectedFolder == null) {
            if (folders.isEmpty()) {
                DriveEmptyState(
                    title = if (searchQuery.isNotBlank()) "No matching folders" else stringResource(R.string.drive_empty_title),
                    body = if (searchQuery.isNotBlank()) "Try another folder name." else stringResource(R.string.drive_empty_body),
                    actionLabel = if (searchQuery.isBlank()) stringResource(R.string.create_folder) else null,
                    onAction = { showCreateFolderDialog = true }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(folders, key = { it.chatId }) { folder ->
                        FolderCardRow(
                            folder = folder,
                            onClick = { onOpenFolder(folder) },
                            onMoreClick = { folderActionTarget = folder }
                        )
                    }
                }
            }
        } else {
            if (folderItems.isEmpty()) {
                DriveEmptyState(
                    title = if (searchQuery.isNotBlank()) "No matching files" else stringResource(R.string.folder_empty_title),
                    body = if (searchQuery.isNotBlank()) "Try another filename." else stringResource(R.string.folder_empty_body),
                    actionLabel = null,
                    onAction = {}
                )
            } else if (isGridView) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(currentColumns) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                pinchAccum = 1f
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.count { it.pressed } >= 2) {
                                        val zoom = event.calculateZoom()
                                        if (zoom != 1f) {
                                            pinchAccum *= zoom
                                            if (pinchAccum > 1.24f && currentColumns > 2) {
                                                currentColumns -= 1
                                                onGridColumnsChange(currentColumns)
                                                pinchAccum = 1f
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if (pinchAccum < 0.80f && currentColumns < 4) {
                                                currentColumns += 1
                                                onGridColumnsChange(currentColumns)
                                                pinchAccum = 1f
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            event.changes.forEach { if (it.pressed) it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                ) {
                    val columns = currentColumns.coerceIn(2, 4)
                    val rows = folderItems.chunked(columns)
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(rows.size) { rowIdx ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rows[rowIdx].forEach { item ->
                                    val isSelected = item.id in selectedIds
                                    DriveFileGridCard(
                                        item = item,
                                        isSelected = isSelected,
                                        onRequestThumbnail = onRequestThumbnail,
                                        onClick = {
                                            if (inSelectionMode) {
                                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                            } else when {
                                                item.isImage || item.isVideo -> onPreviewMedia(item)
                                                detectPreviewKind(item) != PreviewKind.UNSUPPORTED -> onPreviewDocument(item)
                                                else -> actionTargetItem = item
                                            }
                                        },
                                        onLongClick = {
                                            selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                        },
                                        onMoreClick = { actionTargetItem = item },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(columns - rows[rowIdx].size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(folderItems, key = { it.id }) { item ->
                        val isSelected = item.id in selectedIds
                        DriveFileRow(
                            item = item,
                            isSelected = isSelected,
                            downloadState = downloadStates[item.telegramFileId],
                            onRequestThumbnail = onRequestThumbnail,
                            onClick = {
                                if (inSelectionMode) {
                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                } else when {
                                    item.isImage || item.isVideo -> onPreviewMedia(item)
                                    detectPreviewKind(item) != PreviewKind.UNSUPPORTED -> onPreviewDocument(item)
                                    else -> actionTargetItem = item
                                }
                            },
                            onLongClick = {
                                selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                            },
                            onMoreClick = { actionTargetItem = item }
                        )
                    }
                }
            }
        }
    }

    // Create Folder Dialog
    if (showCreateFolderDialog) {
        FolderNameDialog(
            title = stringResource(R.string.create_folder),
            initialName = "",
            confirmLabel = "Create",
            onDismiss = { showCreateFolderDialog = false },
            onConfirm = { name ->
                showCreateFolderDialog = false
                onCreateFolder(name)
            }
        )
    }

    // Folder Action Sheet (Rename / Delete)
    folderActionTarget?.let { folder ->
        ModalBottomSheet(onDismissRequest = { folderActionTarget = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = folder.title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                )
                ListItem(
                    headlineContent = { Text(if (folder.isLocked) "Unlock folder" else "Lock folder with PIN") },
                    leadingContent = {
                        Icon(if (folder.isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock, contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        folderActionTarget = null
                        onToggleFolderLock(folder)
                    }
                )
                ListItem(
                    headlineContent = { Text("Rename folder") },
                    leadingContent = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    modifier = Modifier.clickable {
                        folderActionTarget = null
                        renameFolderTarget = folder
                    }
                )
                ListItem(
                    headlineContent = {
                        Text("Delete folder", color = MaterialTheme.colorScheme.error)
                    },
                    leadingContent = {
                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    },
                    modifier = Modifier.clickable {
                        folderActionTarget = null
                        deleteFolderTarget = folder
                    }
                )
            }
        }
    }

    // Rename Folder Dialog
    renameFolderTarget?.let { folder ->
        FolderNameDialog(
            title = "Rename folder",
            initialName = folder.title,
            confirmLabel = stringResource(R.string.save),
            onDismiss = { renameFolderTarget = null },
            onConfirm = { newName ->
                renameFolderTarget = null
                onRenameFolder(folder, newName)
            }
        )
    }

    // Delete Folder Confirm Dialog
    deleteFolderTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteFolderTarget = null },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete \"${folder.title}\"?") },
            text = { Text("This deletes the private Telegram channel for this folder and removes its cached files from TeleVault.") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteFolderTarget = null
                        onDeleteFolder(folder)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // File Action Sheet (Download, Share, Move, Rename, Delete)
    actionTargetItem?.let { target ->
        ModalBottomSheet(onDismissRequest = { actionTargetItem = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = target.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                )
                Text(
                    text = "${Formatters.formatBytes(target.fileSizeBytes)} • ${target.mimeType}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))

                if (detectPreviewKind(target) != PreviewKind.UNSUPPORTED) {
                    ListItem(
                        headlineContent = { Text("Preview in app") },
                        leadingContent = { Icon(Icons.Rounded.Preview, contentDescription = null) },
                        modifier = Modifier.clickable {
                            actionTargetItem = null
                            onPreviewDocument(target)
                        }
                    )
                }
                ListItem(
                    headlineContent = { Text("Forward to Saved Messages") },
                    leadingContent = { Icon(Icons.Rounded.ForwardToInbox, contentDescription = null) },
                    modifier = Modifier.clickable {
                        actionTargetItem = null
                        onForwardToSaved(listOf(target))
                    }
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.download)) },
                    leadingContent = { Icon(Icons.Rounded.Download, contentDescription = null) },
                    modifier = Modifier.clickable {
                        actionTargetItem = null
                        onDownloadItem(target)
                    }.testTag("action_download_item")
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.share)) },
                    leadingContent = { Icon(Icons.Rounded.Share, contentDescription = null) },
                    modifier = Modifier.clickable {
                        actionTargetItem = null
                        onShareItem(target)
                    }.testTag("action_share_item")
                )
                ListItem(
                    headlineContent = { Text("Move to folder") },
                    leadingContent = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = null) },
                    modifier = Modifier.clickable {
                        actionTargetItem = null
                        onMoveItem(target)
                    }.testTag("action_move_item")
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.rename)) },
                    leadingContent = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                    modifier = Modifier.clickable {
                        actionTargetItem = null
                        renameTargetItem = target
                    }.testTag("action_rename_item")
                )
                ListItem(
                    headlineContent = {
                        Text(text = stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    },
                    leadingContent = {
                        Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    },
                    modifier = Modifier.clickable {
                        actionTargetItem = null
                        deleteTargetItem = target
                    }.testTag("action_delete_item")
                )
            }
        }
    }

    renameTargetItem?.let { target ->
        RenameFileDialog(
            currentName = target.displayName,
            onDismiss = { renameTargetItem = null },
            onConfirm = { newName ->
                renameTargetItem = null
                onRenameItem(target, newName)
            }
        )
    }

    deleteTargetItem?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTargetItem = null },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete file?") },
            text = { Text("Remove \"${target.displayName}\" from this private Telegram channel?") },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTargetItem = null
                        onDeleteItem(target)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_delete_file_button")
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetItem = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun FolderCardRow(
    folder: DriveFolderEntity,
    onClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("folder_card_${folder.chatId}")
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (folder.isLocked) Icons.Rounded.Lock else Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (folder.isLocked) "Locked • PIN/biometric protected"
                    else "${folder.itemCount} item${if (folder.itemCount == 1) "" else "s"} • Private channel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.testTag("folder_more_${folder.chatId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "Folder actions for ${folder.title}"
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DriveFileGridCard(
    item: MediaItemEntity,
    isSelected: Boolean = false,
    onRequestThumbnail: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = fileIconForMime(item.mimeType, item.isImage, item.isVideo)
    val thumbPath = item.localThumbnailPath?.takeIf { File(it).exists() }
        ?: item.localFilePath?.takeIf { item.isImage && File(it).exists() }

    LaunchedEffect(item.id, thumbPath, item.localFilePath) {
        if (thumbPath == null && (item.isImage || item.isVideo)) {
            onRequestThumbnail(item)
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("drive_grid_file_${item.messageId}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (thumbPath != null && (item.isImage || item.isVideo)) {
                    AsyncImage(
                        model = File(thumbPath),
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (item.isVideo) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)))
                                )
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.Black.copy(alpha = 0.58f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = Formatters.formatBytes(item.fileSizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onMoreClick) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "File actions",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DriveFileRow(
    item: MediaItemEntity,
    isSelected: Boolean = false,
    downloadState: DownloadProgressState?,
    onRequestThumbnail: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onMoreClick: () -> Unit
) {
    val icon = fileIconForMime(item.mimeType, item.isImage, item.isVideo)
    val isDownloading = downloadState != null && !downloadState.isCompleted && downloadState.totalBytes > 0L
    val thumbPath = item.localThumbnailPath?.takeIf { File(it).exists() }
        ?: item.localFilePath?.takeIf { item.isImage && File(it).exists() }

    LaunchedEffect(item.id, thumbPath, item.localFilePath) {
        if (thumbPath == null && (item.isImage || item.isVideo)) {
            onRequestThumbnail(item)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("drive_file_${item.messageId}")
    ) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbPath != null && (item.isImage || item.isVideo)) {
                        AsyncImage(
                            model = File(thumbPath),
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (item.isVideo) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black.copy(alpha = 0.6f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "${Formatters.formatBytes(item.fileSizeBytes)} • ${Formatters.formatFullDateTime(item.dateAddedEpochSec)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier.testTag("file_more_${item.messageId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "File actions for ${item.displayName}"
                    )
                }
            }

            if (isDownloading) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { downloadState.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 12.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
            }
        }
    }
}

private fun fileIconForMime(mime: String, isImage: Boolean, isVideo: Boolean): ImageVector {
    return when {
        isImage -> Icons.Rounded.Image
        isVideo -> Icons.Rounded.Videocam
        mime.contains("pdf", ignoreCase = true) -> Icons.Rounded.PictureAsPdf
        mime.startsWith("audio/", ignoreCase = true) -> Icons.Rounded.AudioFile
        mime.contains("zip", ignoreCase = true) || mime.contains("rar", ignoreCase = true) || mime.contains("tar", ignoreCase = true) -> Icons.Rounded.FolderZip
        mime.contains("text", ignoreCase = true) || mime.contains("document", ignoreCase = true) || mime.contains("word", ignoreCase = true) -> Icons.Rounded.Description
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
    }
}

@Composable
private fun DriveEmptyState(
    title: String,
    body: String,
    actionLabel: String?,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_drive),
            contentDescription = "Empty Drive folder illustration",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(text = title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.height(48.dp).testTag("empty_create_folder_button")
            ) {
                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.folder_name_label)) },
                placeholder = { Text("e.g. Receipts, Travel Docs") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("new_folder_name_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank() && name.trim() != initialName,
                modifier = Modifier.testTag("confirm_create_folder_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun RenameFileDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
        title = { Text("Rename file") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("File name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("rename_file_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim()) },
                enabled = name.isNotBlank() && name.trim() != currentName,
                modifier = Modifier.testTag("confirm_rename_button")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
