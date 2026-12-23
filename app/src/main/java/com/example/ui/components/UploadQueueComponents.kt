package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.DriveFolderEntity
import com.example.data.model.UploadStatus
import com.example.data.model.UploadTask
import com.example.data.telegram.LargeFileInfo
import com.example.data.telegram.TdLibManager
import com.example.util.Formatters
import com.example.util.NetworkUtils

@Composable
fun UploadQueueBar(
    tasks: List<UploadTask>,
    isPaused: Boolean = false,
    onPauseAll: () -> Unit = {},
    onResumeAll: () -> Unit = {},
    onTogglePauseTask: (String) -> Unit = {},
    onMoveTaskNext: (String) -> Unit = {},
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onDismiss: (String) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = tasks.isNotEmpty(),
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        val activeCount = tasks.count { it.status == UploadStatus.UPLOADING || it.status == UploadStatus.QUEUED }
        val failedCount = tasks.count { it.status == UploadStatus.FAILED }
        val currentTask = tasks.firstOrNull { it.status == UploadStatus.UPLOADING }
            ?: tasks.firstOrNull { it.status == UploadStatus.QUEUED }
            ?: tasks.firstOrNull()

        LaunchedEffect(failedCount) {
            if (failedCount > 0) expanded = true
        }

        val overallProgress = if (tasks.isNotEmpty()) {
            tasks.sumOf { it.progress.toDouble() }.toFloat() / tasks.size.toFloat()
        } else 0f

        Surface(
            color = if (failedCount > 0 && activeCount == 0) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("upload_queue_bar")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                ) {
                    Icon(
                        imageVector = when {
                            failedCount > 0 && activeCount == 0 -> Icons.Rounded.ErrorOutline
                            activeCount == 0 -> Icons.Rounded.CheckCircle
                            else -> Icons.Rounded.CloudUpload
                        },
                        contentDescription = null,
                        tint = if (failedCount > 0 && activeCount == 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                activeCount > 0 -> "Uploading $activeCount file${if (activeCount == 1) "" else "s"}…"
                                failedCount > 0 -> "$failedCount upload${if (failedCount == 1) "" else "s"} failed"
                                else -> "Upload complete"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        currentTask?.let {
                            Text(
                                text = it.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        text = "${(overallProgress * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(end = 2.dp)
                    )
                    if (activeCount > 0) {
                        IconButton(onClick = { if (isPaused) onResumeAll() else onPauseAll() }) {
                            Icon(
                                imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = if (isPaused) "Resume uploads" else "Pause uploads"
                            )
                        }
                    }
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = if (expanded) "Collapse upload queue" else "Expand upload queue"
                        )
                    }
                }

                if (activeCount > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { overallProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tasks.forEach { task ->
                            val isActive = task.status == UploadStatus.QUEUED || task.status == UploadStatus.UPLOADING
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = task.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val speedLabel = NetworkUtils.formatSpeed(task.speedBytesPerSec)
                                    val etaLabel = NetworkUtils.formatEta(task.etaSeconds)
                                    val extra = listOf(speedLabel, etaLabel).filter { it.isNotBlank() }.joinToString(" • ")
                                    val subtitle = when (task.status) {
                                        UploadStatus.QUEUED -> when {
                                            task.waitingForWifi -> "Waiting for Wi-Fi • ${task.targetFolderName}"
                                            task.isPaused -> "Paused • ${task.targetFolderName}"
                                            task.isSplitPart -> "Queued • Part ${task.partIndex}/${task.partCount}"
                                            else -> "Queued • ${task.targetFolderName}"
                                        }
                                        UploadStatus.UPLOADING -> when {
                                            task.isStaging && task.isSplitPart -> "Preparing part ${task.partIndex}/${task.partCount} (${Formatters.formatBytes(task.totalBytes)})…"
                                            task.isStaging -> "Preparing file (${Formatters.formatBytes(task.totalBytes)})…"
                                            task.isSplitPart -> "Part ${task.partIndex}/${task.partCount} • ${Formatters.formatBytes(task.bytesUploaded)} / ${Formatters.formatBytes(task.totalBytes)}${if (extra.isNotBlank()) " • $extra" else ""}"
                                            else -> "${Formatters.formatBytes(task.bytesUploaded)} / ${Formatters.formatBytes(task.totalBytes)}${if (extra.isNotBlank()) " • $extra" else ""}"
                                        }
                                        UploadStatus.COMPLETED -> "Saved to ${task.targetFolderName}${if (task.isEncryptedUpload) " (Encrypted)" else ""}"
                                        UploadStatus.FAILED -> task.errorMessage ?: "Upload failed"
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (task.status == UploadStatus.FAILED) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = if (task.status == UploadStatus.FAILED) 3 else 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (task.status == UploadStatus.FAILED) {
                                    IconButton(
                                        onClick = { onRetry(task.id) },
                                        modifier = Modifier.testTag("retry_upload_${task.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = stringResource(R.string.retry),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (task.status == UploadStatus.QUEUED) {
                                    IconButton(onClick = { onMoveTaskNext(task.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.VerticalAlignTop,
                                            contentDescription = "Upload next",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(onClick = { onTogglePauseTask(task.id) }) {
                                        Icon(
                                            imageVector = if (task.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            contentDescription = if (task.isPaused) "Resume file" else "Pause file",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (isActive) {
                                    IconButton(
                                        onClick = { onCancel(task.id) },
                                        modifier = Modifier.testTag("cancel_upload_${task.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Cancel upload",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    IconButton(
                                        onClick = { onDismiss(task.id) },
                                        modifier = Modifier.testTag("dismiss_upload_${task.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.dismiss),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                        if (tasks.any { it.status == UploadStatus.COMPLETED }) {
                            TextButton(
                                onClick = onClearCompleted,
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text("Clear completed")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UploadPickerBottomSheet(
    uploadAsOriginal: Boolean,
    selectedFolderName: String?,
    onPickPhotosAndVideos: () -> Unit,
    onPickDocuments: () -> Unit,
    onCapturePhoto: () -> Unit = {},
    onCaptureVideo: () -> Unit = {},
    onUploadFolder: () -> Unit = {},
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = 28.dp)) {
            Text(
                text = stringResource(R.string.upload_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
            )
            Text(
                text = if (uploadAsOriginal) {
                    "Original Document mode ON — full quality & EXIF preserved"
                } else {
                    "Compressed Telegram media mode"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))

            ListItem(
                headlineContent = { Text(stringResource(R.string.upload_photos_videos)) },
                supportingContent = {
                    Text(
                        if (!selectedFolderName.isNullOrBlank()) "Upload into \"$selectedFolderName\""
                        else stringResource(R.string.upload_photos_videos_desc)
                    )
                },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                modifier = Modifier
                    .clickable {
                        onDismiss()
                        onPickPhotosAndVideos()
                    }
                    .testTag("pick_photos_videos_option")
            )

            ListItem(
                headlineContent = { Text(stringResource(R.string.upload_documents)) },
                supportingContent = {
                    Text(
                        if (!selectedFolderName.isNullOrBlank()) "Upload into \"$selectedFolderName\""
                        else stringResource(R.string.upload_documents_desc)
                    )
                },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                },
                modifier = Modifier
                    .clickable {
                        onDismiss()
                        onPickDocuments()
                    }
                    .testTag("pick_documents_option")
            )

            ListItem(
                headlineContent = { Text("Upload entire folder") },
                supportingContent = { Text("Creates a Drive folder and uploads all files inside") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                },
                modifier = Modifier.clickable {
                    onDismiss()
                    onUploadFolder()
                }
            )

            ListItem(
                headlineContent = { Text("Take photo to Vault") },
                supportingContent = { Text("Captures straight to Telegram without cluttering gallery") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                modifier = Modifier.clickable {
                    onDismiss()
                    onCapturePhoto()
                }
            )

            ListItem(
                headlineContent = { Text("Record video to Vault") },
                supportingContent = { Text("Uploads directly to your vault") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                },
                modifier = Modifier.clickable {
                    onDismiss()
                    onCaptureVideo()
                }
            )
        }
    }
}

@Composable
fun ChooseTargetFolderDialog(
    folders: List<DriveFolderEntity>,
    onSelectFolder: (DriveFolderEntity) -> Unit,
    onCreateNewFolder: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose Drive folder") },
        text = {
            if (folders.isEmpty()) {
                Text("Create a private Drive folder first to store uploaded documents.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(folders, key = { it.chatId }) { folder ->
                        ListItem(
                            headlineContent = { Text(folder.title) },
                            supportingContent = { Text("${folder.itemCount} items") },
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            modifier = Modifier.clickable { onSelectFolder(folder) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (folders.isEmpty()) {
                TextButton(onClick = {
                    onDismiss()
                    onCreateNewFolder()
                }) {
                    Text(stringResource(R.string.create_folder))
                }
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
fun DuplicateFilesDialog(
    duplicateNames: List<String>,
    uniqueCount: Int,
    onSkipDuplicates: () -> Unit,
    onUploadAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val previewNames = duplicateNames.take(5)
    val overflow = (duplicateNames.size - previewNames.size).coerceAtLeast(0)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary
            )
        },
        title = {
            Text(
                if (duplicateNames.size == 1) "Duplicate file detected"
                else "${duplicateNames.size} duplicate files detected"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "These files already exist in this destination with the same name and size:",
                    style = MaterialTheme.typography.bodyMedium
                )
                previewNames.forEach { name ->
                    Text(
                        text = "• $name",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (overflow > 0) {
                    Text(
                        text = "• and $overflow more…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSkipDuplicates,
                modifier = Modifier.testTag("duplicate_skip_button")
            ) {
                Text(if (uniqueCount > 0) "Skip duplicates ($uniqueCount)" else "Skip all")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("duplicate_cancel_button")
                ) {
                    Text(stringResource(R.string.cancel))
                }
                TextButton(
                    onClick = onUploadAll,
                    modifier = Modifier.testTag("duplicate_upload_all_button")
                ) {
                    Text("Upload anyway")
                }
            }
        }
    )
}

@Composable
fun MoveToFolderDialog(
    folders: List<DriveFolderEntity>,
    sourceChatId: Long,
    photosVaultChatId: Long,
    onSelectTarget: (DriveFolderEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val targets = remember(folders, sourceChatId, photosVaultChatId) {
        buildList {
            if (photosVaultChatId != 0L && photosVaultChatId != sourceChatId) {
                add(
                    DriveFolderEntity(
                        chatId = photosVaultChatId,
                        title = TdLibManager.PHOTOS_VAULT_TITLE,
                        isPhotosVault = true
                    )
                )
            }
            addAll(folders.filter { it.chatId != sourceChatId })
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to…") },
        text = {
            if (targets.isEmpty()) {
                Text("Create another Drive folder first to move items.")
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(targets, key = { it.chatId }) { target ->
                        ListItem(
                            headlineContent = { Text(target.title) },
                            supportingContent = {
                                Text(
                                    if (target.isPhotosVault) "Photos & videos timeline"
                                    else "${target.itemCount} items"
                                )
                            },
                            leadingContent = {
                                Icon(
                                    imageVector = if (target.isPhotosVault) Icons.Rounded.PhotoLibrary else Icons.Rounded.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            modifier = Modifier
                                .clickable { onSelectTarget(target) }
                                .testTag("move_target_${target.chatId}")
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncomingShareDestinationSheet(
    uriCount: Int,
    folders: List<DriveFolderEntity>,
    onSendToPhotosVault: () -> Unit,
    onSendToFolder: (DriveFolderEntity) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = 28.dp)) {
            Text(
                text = "Save $uriCount shared item${if (uriCount == 1) "" else "s"} to TeleVault",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp)
            )
            Text(
                text = "Choose where to upload",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))

            ListItem(
                headlineContent = { Text(TdLibManager.PHOTOS_VAULT_TITLE) },
                supportingContent = { Text("Save to your Photos timeline") },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                modifier = Modifier
                    .clickable {
                        onDismiss()
                        onSendToPhotosVault()
                    }
                    .testTag("incoming_share_photos_vault")
            )

            folders.forEach { folder ->
                ListItem(
                    headlineContent = { Text(folder.title) },
                    supportingContent = { Text("${folder.itemCount} items") },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    },
                    modifier = Modifier
                        .clickable {
                            onDismiss()
                            onSendToFolder(folder)
                        }
                        .testTag("incoming_share_folder_${folder.chatId}")
                )
            }
        }
    }
}

@Composable
fun LargeFilesDialog(
    oversizedFiles: List<LargeFileInfo>,
    normalCount: Int,
    isPremium: Boolean,
    onSplitAndUpload: () -> Unit,
    onSkipOversized: () -> Unit,
    onDismiss: () -> Unit
) {
    val limitLabel = if (isPremium) "4 GB (Telegram Premium)" else "2 GB (standard Telegram)"
    val previewFiles = oversizedFiles.take(4)
    val overflow = (oversizedFiles.size - previewFiles.size).coerceAtLeast(0)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary
            )
        },
        title = {
            Text(
                if (oversizedFiles.size == 1) "File exceeds Telegram's limit"
                else "${oversizedFiles.size} files exceed Telegram's limit"
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Telegram allows up to $limitLabel per file. Split oversized files into 1.9 GB parts (.part001, .part002…) to upload safely one part at a time?",
                    style = MaterialTheme.typography.bodyMedium
                )
                previewFiles.forEach { info ->
                    Text(
                        text = "• ${info.displayName} (${Formatters.formatBytes(info.sizeBytes)} → ${info.partCount} parts)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (overflow > 0) {
                    Text(
                        text = "• and $overflow more…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "You can recombine parts later with 7-Zip or cat file.part* > file.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onSplitAndUpload,
                modifier = Modifier.testTag("large_file_split_button")
            ) {
                Text("Split & Upload")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("large_file_cancel_button")
                ) {
                    Text(stringResource(R.string.cancel))
                }
                if (normalCount > 0) {
                    TextButton(
                        onClick = onSkipOversized,
                        modifier = Modifier.testTag("large_file_skip_button")
                    ) {
                        Text("Skip large ($normalCount)")
                    }
                }
            }
        }
    )
}
