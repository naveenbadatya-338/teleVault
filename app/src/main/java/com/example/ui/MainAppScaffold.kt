package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.ui.components.ChooseTargetFolderDialog
import com.example.ui.components.UploadPickerBottomSheet
import com.example.ui.components.UploadQueueBar
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.DriveScreen
import com.example.ui.screens.MediaViewerScreen
import com.example.ui.screens.PhotosScreen
import com.example.ui.viewmodel.VaultViewModel
import com.example.util.FileHelpers
import kotlinx.coroutines.launch

enum class TeleVaultTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    PHOTOS("photos", R.string.tab_photos, Icons.Rounded.PhotoLibrary, Icons.Outlined.PhotoLibrary, "nav_tab_photos"),
    DRIVE("drive", R.string.tab_drive, Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_tab_drive"),
    ACCOUNT("account", R.string.tab_account, Icons.Rounded.AccountCircle, Icons.Outlined.AccountCircle, "nav_tab_account")
}

@Composable
fun MainAppScaffold(
    vaultViewModel: VaultViewModel,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val currentUser by vaultViewModel.currentUser.collectAsStateWithLifecycle()
    val isSyncing by vaultViewModel.isSyncing.collectAsStateWithLifecycle()
    val photoGroups by vaultViewModel.filteredPhotoGroups.collectAsStateWithLifecycle()
    val allPhotoItems by vaultViewModel.allPhotoItems.collectAsStateWithLifecycle()
    val photoSearch by vaultViewModel.photoSearchQuery.collectAsStateWithLifecycle()
    val driveFolders by vaultViewModel.driveFolders.collectAsStateWithLifecycle()
    val allDriveFoldersRaw by vaultViewModel.allDriveFoldersRaw.collectAsStateWithLifecycle()
    val selectedFolder by vaultViewModel.selectedFolder.collectAsStateWithLifecycle()
    val selectedFolderItems by vaultViewModel.selectedFolderItems.collectAsStateWithLifecycle()
    val driveSearch by vaultViewModel.driveSearchQuery.collectAsStateWithLifecycle()
    val uploadTasks by vaultViewModel.uploadTasks.collectAsStateWithLifecycle()
    val downloadStates by vaultViewModel.downloadStates.collectAsStateWithLifecycle()
    val uploadAsOriginal by vaultViewModel.uploadAsOriginalDocument.collectAsStateWithLifecycle()
    val totalPhotoCount by vaultViewModel.totalPhotoCount.collectAsStateWithLifecycle()
    val totalFolderCount by vaultViewModel.totalFolderCount.collectAsStateWithLifecycle()
    val cacheSizeBytes by vaultViewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(TeleVaultTab.PHOTOS) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var pendingDocumentUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showFolderPickerForUpload by remember { mutableStateOf(false) }

    // Full-screen media viewer state
    var viewerItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var viewerList by remember { mutableStateOf<List<MediaItemEntity>>(emptyList()) }

    // SAF Save-as pending item
    var pendingSaveItem by remember { mutableStateOf<MediaItemEntity?>(null) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val item = pendingSaveItem
        pendingSaveItem = null
        if (destUri != null && item != null) {
            scope.launch {
                vaultViewModel.emitMessage("Downloading \"${item.displayName}\"…")
                val localPath = item.localFilePath ?: vaultViewModel.ensureLocalFile(item.telegramFileId)
                if (localPath != null && FileHelpers.copyToSafUri(context, localPath, destUri)) {
                    vaultViewModel.emitMessage("Saved \"${item.displayName}\"")
                } else {
                    vaultViewModel.emitMessage("Could not save file. Please try again.")
                }
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val activeFolder = if (currentTab == TeleVaultTab.DRIVE) selectedFolder else null
            if (activeFolder != null) {
                vaultViewModel.enqueueFilesToFolder(
                    uris = uris,
                    folder = activeFolder,
                    forceDocument = false
                )
            } else {
                vaultViewModel.enqueuePhotosToVault(uris)
            }
        }
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val activeFolder = if (currentTab == TeleVaultTab.DRIVE) selectedFolder else null
            if (activeFolder != null) {
                vaultViewModel.enqueueFilesToFolder(uris, activeFolder, forceDocument = true)
            } else {
                pendingDocumentUris = uris
                showFolderPickerForUpload = true
            }
        }
    }

    LaunchedEffect(Unit) {
        vaultViewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val handleDownload: (MediaItemEntity) -> Unit = { item ->
        pendingSaveItem = item
        saveDocumentLauncher.launch(item.displayName)
    }

    val handleShare: (MediaItemEntity) -> Unit = { item ->
        scope.launch {
            vaultViewModel.emitMessage("Preparing \"${item.displayName}\" to share…")
            val localPath = item.localFilePath ?: vaultViewModel.ensureLocalFile(item.telegramFileId)
            if (localPath != null) {
                val ok = FileHelpers.shareFile(context, localPath, item.displayName, item.mimeType)
                if (!ok) vaultViewModel.emitMessage("No app available to share this file.")
            } else {
                vaultViewModel.emitMessage("Unable to download file from Telegram.")
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (currentTab != TeleVaultTab.ACCOUNT && viewerItem == null) {
                    FloatingActionButton(
                        onClick = { showUploadSheet = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("upload_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Upload photos, videos, or documents"
                        )
                    }
                }
            },
            bottomBar = {
                if (!useNavRail && viewerItem == null) {
                    Column {
                        UploadQueueBar(
                            tasks = uploadTasks,
                            onRetry = vaultViewModel::retryUpload,
                            onDismiss = vaultViewModel::dismissUpload,
                            onClearCompleted = vaultViewModel::clearCompletedUploads
                        )
                        NavigationBar(
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            TeleVaultTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        currentTab = tab
                                        if (tab == TeleVaultTab.ACCOUNT) vaultViewModel.refreshCacheSize()
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.padding(top = 12.dp))
                        TeleVaultTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    currentTab = tab
                                    if (tab == TeleVaultTab.ACCOUNT) vaultViewModel.refreshCacheSize()
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (useNavRail) {
                            UploadQueueBar(
                                tasks = uploadTasks,
                                onRetry = vaultViewModel::retryUpload,
                                onDismiss = vaultViewModel::dismissUpload,
                                onClearCompleted = vaultViewModel::clearCompletedUploads
                            )
                        }

                        when (currentTab) {
                            TeleVaultTab.PHOTOS -> PhotosScreen(
                                photoGroups = photoGroups,
                                allPhotoItems = allPhotoItems,
                                searchQuery = photoSearch,
                                isSyncing = isSyncing,
                                onSearchChange = vaultViewModel::updatePhotoSearch,
                                onRefresh = vaultViewModel::refreshAll,
                                onRequestThumbnail = vaultViewModel::requestThumbnail,
                                onOpenMedia = { clicked ->
                                    viewerList = allPhotoItems
                                    viewerItem = clicked
                                }
                            )
                            TeleVaultTab.DRIVE -> DriveScreen(
                                folders = driveFolders,
                                selectedFolder = selectedFolder,
                                folderItems = selectedFolderItems,
                                searchQuery = driveSearch,
                                isSyncing = isSyncing,
                                downloadStates = downloadStates,
                                onSearchChange = vaultViewModel::updateDriveSearch,
                                onRefresh = {
                                    val active = selectedFolder
                                    if (active != null) vaultViewModel.refreshFolder(active.chatId)
                                    else vaultViewModel.refreshAll()
                                },
                                onOpenFolder = vaultViewModel::openFolder,
                                onCloseFolder = vaultViewModel::closeFolder,
                                onCreateFolder = vaultViewModel::createFolder,
                                onDownloadItem = handleDownload,
                                onShareItem = handleShare,
                                onRenameItem = vaultViewModel::renameItem,
                                onDeleteItem = vaultViewModel::deleteItem,
                                onPreviewMedia = { clicked ->
                                    viewerList = selectedFolderItems.filter { it.isImage || it.isVideo }
                                    viewerItem = clicked
                                }
                            )
                            TeleVaultTab.ACCOUNT -> AccountScreen(
                                user = currentUser,
                                photoCount = totalPhotoCount,
                                folderCount = totalFolderCount,
                                cacheSizeBytes = cacheSizeBytes,
                                maskedApiId = vaultViewModel.maskedApiId,
                                uploadAsOriginal = uploadAsOriginal,
                                onToggleUploadAsOriginal = vaultViewModel::toggleUploadAsOriginal,
                                onClearCache = vaultViewModel::clearThumbnailCache,
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }

        // Full-screen Media Viewer overlay
        viewerItem?.let { current ->
            MediaViewerScreen(
                items = if (viewerList.isNotEmpty()) viewerList else listOf(current),
                initialItem = current,
                downloadStates = downloadStates,
                onRequestDownload = vaultViewModel::requestDownload,
                onDownloadItem = handleDownload,
                onShareItem = handleShare,
                onDeleteItem = { item ->
                    vaultViewModel.deleteItem(item)
                    val remaining = viewerList.filterNot { it.id == item.id }
                    viewerList = remaining
                    if (remaining.isEmpty()) viewerItem = null
                },
                onClose = { viewerItem = null }
            )
        }
    }

    if (showUploadSheet) {
        val activeDriveFolderName = if (currentTab == TeleVaultTab.DRIVE) selectedFolder?.title else null
        UploadPickerBottomSheet(
            uploadAsOriginal = uploadAsOriginal,
            selectedFolderName = activeDriveFolderName,
            onPickPhotosAndVideos = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
            },
            onPickDocuments = {
                documentPickerLauncher.launch(arrayOf("*/*"))
            },
            onDismiss = { showUploadSheet = false }
        )
    }

    if (showFolderPickerForUpload) {
        ChooseTargetFolderDialog(
            folders = allDriveFoldersRaw,
            onSelectFolder = { folder ->
                showFolderPickerForUpload = false
                if (pendingDocumentUris.isNotEmpty()) {
                    vaultViewModel.enqueueFilesToFolder(pendingDocumentUris, folder)
                    pendingDocumentUris = emptyList()
                }
            },
            onCreateNewFolder = {
                currentTab = TeleVaultTab.DRIVE
                vaultViewModel.closeFolder()
                vaultViewModel.emitMessage("Tap the folder icon in Drive to create your first folder.")
            },
            onDismiss = {
                showFolderPickerForUpload = false
                pendingDocumentUris = emptyList()
            }
        )
    }
}
