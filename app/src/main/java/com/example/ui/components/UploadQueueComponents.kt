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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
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
import com.example.util.Formatters

@Composable
fun UploadQueueBar(
    tasks: List<UploadTask>,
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
                        modifier = Modifier.padding(end = 4.dp)
                    )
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
                                    val subtitle = when (task.status) {
                                        UploadStatus.QUEUED -> "Queued • ${task.targetFolderName}"
                                        UploadStatus.UPLOADING -> "${Formatters.formatBytes(task.bytesUploaded)} / ${Formatters.formatBytes(task.totalBytes)}"
                                        UploadStatus.COMPLETED -> "Saved to ${task.targetFolderName}"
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (task.status == UploadStatus.FAILED) {
                                    IconButton(onClick = { onRetry(task.id) }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = stringResource(R.string.retry),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(onClick = { onDismiss(task.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.dismiss),
                                        modifier = Modifier.size(18.dp)
                                    )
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
