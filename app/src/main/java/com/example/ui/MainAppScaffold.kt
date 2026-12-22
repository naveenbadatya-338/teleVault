package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.ui.components.ChooseTargetFolderDialog
import com.example.ui.components.DuplicateFilesDialog
import com.example.ui.components.IncomingShareDestinationSheet
import com.example.ui.components.LargeFilesDialog
import com.example.ui.components.MoveToFolderDialog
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
    onSignOut: () -> Unit,
    incomingSharedUris: List<Uri> = emptyList(),
    onConsumeIncomingSharedUris: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val currentUser by vaultViewModel.currentUser.collectAsStateWithLifecycle()
    val isSyncing by vaultViewModel.isSyncing.collectAsStateWithLifecycle()
    val photoGroups by vaultViewModel.filteredPhotoGroups.collectAsStateWithLifecycle()
    val allPhotoItems by vaultViewModel.allPhotoItems.collectAsStateWithLifecycle()
    val photoSearch by vaultViewModel.photoSearchQuery.collectAsStateWithLifecycle()
    val photoFilter by vaultViewModel.photoFilter.collectAsStateWithLifecycle()
    val driveFolders by vaultViewModel.driveFolders.collectAsStateWithLifecycle()
    val allDriveFoldersRaw by vaultViewModel.allDriveFoldersRaw.collectAsStateWithLifecycle()
    val selectedFolder by vaultViewModel.selectedFolder.collectAsStateWithLifecycle()
    val selectedFolderItems by vaultViewModel.selectedFolderItems.collectAsStateWithLifecycle()
    val driveSearch by vaultViewModel.driveSearchQuery.collectAsStateWithLifecycle()
    val driveSortBy by vaultViewModel.driveSortBy.collectAsStateWithLifecycle()
    val driveSortAsc by vaultViewModel.driveSortAsc.collectAsStateWithLifecycle()
    val isDriveGridView by vaultViewModel.isDriveGridView.collectAsStateWithLifecycle()
    val uploadTasks by vaultViewModel.uploadTasks.collectAsStateWithLifecycle()
    val downloadStates by vaultViewModel.downloadStates.collectAsStateWithLifecycle()
    val uploadAsOriginal by vaultViewModel.uploadAsOriginalDocument.collectAsStateWithLifecycle()
    val totalPhotoCount by vaultViewModel.totalPhotoCount.collectAsStateWithLifecycle()
    val totalFolderCount by vaultViewModel.totalFolderCount.collectAsStateWithLifecycle()
    val cacheSizeBytes by vaultViewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val photosVaultChatId by vaultViewModel.photosVaultChatId.collectAsStateWithLifecycle()
    val pendingDuplicatePrompt by vaultViewModel.pendingDuplicatePrompt.collectAsStateWithLifecycle()
    val pendingLargeFilePrompt by vaultViewModel.pendingLargeFilePrompt.collectAsStateWithLifecycle()
    val appLockEnabled by vaultViewModel.appLockEnabled.collectAsStateWithLifecycle()
    val biometricEnabled by vaultViewModel.biometricEnabled.collectAsStateWithLifecycle()
    val hasPin by vaultViewModel.hasPin.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(TeleVaultTab.PHOTOS) }
    var showUploadSheet by remember { mutableStateOf(false) }
    var pendingDocumentUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var showFolderPickerForUpload by remember { mutableStateOf(false) }
    var itemsPendingMove by remember { mutableStateOf<List<MediaItemEntity>>(emptyList()) }
    var requestedNotificationPermission by rememberSaveable { mutableStateOf(false) }

    // Full-screen media viewer state (kept live against Room updates)
    var viewerItem by remember { mutableStateOf<MediaItemEntity?>(null) }
    var viewerList by remember { mutableStateOf<List<MediaItemEntity>>(emptyList()) }
    var viewerSourceIsPhotos by remember { mutableStateOf(true) }

    val liveViewerList = remember(viewerItem, viewerList, viewerSourceIsPhotos, allPhotoItems, selectedFolderItems) {
        if (viewerItem == null) emptyList()
        else {
            val liveMap = (if (viewerSourceIsPhotos) allPhotoItems else selectedFolderItems)
                .associateBy { it.id }
            viewerList.map { liveMap[it.id] ?: it }
        }
    }

    // SAF Save-as pending item
    var pendingSaveItem by remember { mutableStateOf<MediaItemEntity?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Upload continues cleanly whether granted or denied */ }

    val ensureNotificationPermissionIfNeeded: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !requestedNotificationPermission) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestedNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val item = pendingSaveItem
        pendingSaveItem = null
        if (destUri != null && item != null) {
            scope.launch {
                vaultViewModel.emitMessage("Downloading \"${item.displayName}\"…")
                val ok = vaultViewModel.downloadAndMergeToSaf(context, item, destUri)
                if (ok) {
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
            ensureNotificationPermissionIfNeeded()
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
            ensureNotificationPermissionIfNeeded()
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
            val localPath = vaultViewModel.downloadAndMergeToCache(context, item)
            if (localPath != null) {
                val ok = FileHelpers.shareFile(context, localPath, item.displayName, item.mimeType)
                if (!ok) vaultViewModel.emitMessage("No app available to share this file.")
            } else {
                vaultViewModel.emitMessage("Unable to download file from Telegram.")
            }
        }
    }

    val handleBatchShare: (List<MediaItemEntity>) -> Unit = { items ->
        if (items.size == 1) {
            handleShare(items.first())
        } else if (items.isNotEmpty()) {
            scope.launch {
                vaultViewModel.emitMessage("Preparing ${items.size} items to share…")
                val shareUris = ArrayList<Uri>()
                for (item in items) {
                    val localPath = vaultViewModel.downloadAndMergeToCache(context, item)
                    if (localPath != null) {
                        FileHelpers.prepareShareUri(context, localPath, item.displayName)?.let { shareUris.add(it) }
                    }
                }
                if (shareUris.isEmpty()) {
                    vaultViewModel.emitMessage("Unable to download selected items from Telegram.")
                } else {
                    val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = "*/*"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, shareUris)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(shareIntent, "Share ${shareUris.size} items").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(chooser) }
                        .onFailure { vaultViewModel.emitMessage("No app available to share these files.") }
                }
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
                            onCancel = vaultViewModel::cancelUpload,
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
                                onCancel = vaultViewModel::cancelUpload,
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
                                activeFilter = photoFilter,
                                isSyncing = isSyncing,
                                onSearchChange = vaultViewModel::updatePhotoSearch,
                                onFilterChange = vaultViewModel::setPhotoFilter,
                                onRefresh = vaultViewModel::refreshAll,
                                onRequestThumbnail = vaultViewModel::requestThumbnailForItem,
                                onOpenMedia = { clicked ->
                                    viewerSourceIsPhotos = true
                                    viewerList = photoGroups.flatMap { it.items }.ifEmpty { allPhotoItems }
                                    viewerItem = clicked
                                },
                                onBatchFavorite = vaultViewModel::setFavoritesBatch,
                                onBatchShare = handleBatchShare,
                                onBatchMove = { items -> itemsPendingMove = items },
                                onBatchDelete = vaultViewModel::deleteItemsBatch
                            )
                            TeleVaultTab.DRIVE -> DriveScreen(
                                folders = driveFolders,
                                selectedFolder = selectedFolder,
                                folderItems = selectedFolderItems,
                                searchQuery = driveSearch,
                                sortBy = driveSortBy,
                                sortAsc = driveSortAsc,
                                isGridView = isDriveGridView,
                                isSyncing = isSyncing,
                                downloadStates = downloadStates,
                                onSearchChange = vaultViewModel::updateDriveSearch,
                                onSortChange = vaultViewModel::setDriveSort,
                                onToggleGridView = vaultViewModel::toggleDriveGridView,
                                onRefresh = {
                                    val active = selectedFolder
                                    if (active != null) vaultViewModel.refreshFolder(active.chatId)
                                    else vaultViewModel.refreshAll()
                                },
                                onOpenFolder = vaultViewModel::openFolder,
                                onCloseFolder = vaultViewModel::closeFolder,
                                onCreateFolder = vaultViewModel::createFolder,
                                onRenameFolder = vaultViewModel::renameFolder,
                                onDeleteFolder = vaultViewModel::deleteFolder,
                                onDownloadItem = handleDownload,
                                onShareItem = handleShare,
                                onMoveItem = { item -> itemsPendingMove = listOf(item) },
                                onRenameItem = vaultViewModel::renameItem,
                                onDeleteItem = vaultViewModel::deleteItem,
                                onPreviewMedia = { clicked ->
                                    viewerSourceIsPhotos = false
                                    viewerList = selectedFolderItems.filter { it.isImage || it.isVideo }
                                    viewerItem = clicked
                                },
                                onRequestThumbnail = vaultViewModel::requestThumbnailForItem
                            )
                            TeleVaultTab.ACCOUNT -> AccountScreen(
                                user = currentUser,
                                photoCount = totalPhotoCount,
                                folderCount = totalFolderCount,
                                cacheSizeBytes = cacheSizeBytes,
                                maskedApiId = vaultViewModel.maskedApiId,
                                uploadAsOriginal = uploadAsOriginal,
                                appLockEnabled = appLockEnabled,
                                biometricEnabled = biometricEnabled,
                                hasPin = hasPin,
                                onToggleUploadAsOriginal = vaultViewModel::toggleUploadAsOriginal,
                                onSavePin = vaultViewModel::savePin,
                                onDisableAppLock = vaultViewModel::disableAppLock,
                                onToggleBiometric = vaultViewModel::toggleBiometric,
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
            val itemsForViewer = if (liveViewerList.isNotEmpty()) liveViewerList else listOf(current)
            MediaViewerScreen(
                items = itemsForViewer,
                initialItem = itemsForViewer.firstOrNull { it.id == current.id } ?: current,
                downloadStates = downloadStates,
                onRequestDownload = vaultViewModel::requestDownload,
                onDownloadItem = handleDownload,
                onShareItem = handleShare,
                onToggleFavorite = vaultViewModel::toggleFavorite,
                onDeleteItem = { item ->
                    vaultViewModel.deleteItem(item)
                    val remaining = viewerList.filterNot { it.id == item.id }
                    viewerList = remaining
                    if (remaining.isEmpty()) viewerItem = null
                },
                resolveSplitParts = vaultViewModel::resolveParts,
                onReadFileRange = vaultViewModel::readFileRange,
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
                    ensureNotificationPermissionIfNeeded()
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

    pendingLargeFilePrompt?.let { prompt ->
        LargeFilesDialog(
            oversizedFiles = prompt.oversizedFiles,
            normalCount = prompt.normalUris.size,
            isPremium = prompt.isPremium,
            onSplitAndUpload = { vaultViewModel.resolveLargeFilePrompt(splitAndUpload = true) },
            onSkipOversized = { vaultViewModel.resolveLargeFilePrompt(splitAndUpload = false) },
            onDismiss = vaultViewModel::dismissLargeFilePrompt
        )
    }

    pendingDuplicatePrompt?.let { prompt ->
        DuplicateFilesDialog(
            duplicateNames = prompt.duplicateNames,
            uniqueCount = prompt.uniqueUris.size,
            onSkipDuplicates = { vaultViewModel.resolveDuplicatePrompt(skipDuplicates = true) },
            onUploadAll = { vaultViewModel.resolveDuplicatePrompt(skipDuplicates = false) },
            onDismiss = vaultViewModel::dismissDuplicatePrompt
        )
    }

    if (itemsPendingMove.isNotEmpty()) {
        MoveToFolderDialog(
            folders = allDriveFoldersRaw,
            sourceChatId = itemsPendingMove.first().chatId,
            photosVaultChatId = photosVaultChatId,
            onSelectTarget = { target ->
                val toMove = itemsPendingMove
                itemsPendingMove = emptyList()
                vaultViewModel.moveItemsToFolder(toMove, target)
            },
            onDismiss = { itemsPendingMove = emptyList() }
        )
    }

    if (incomingSharedUris.isNotEmpty()) {
        IncomingShareDestinationSheet(
            uriCount = incomingSharedUris.size,
            folders = allDriveFoldersRaw,
            onSendToPhotosVault = {
                ensureNotificationPermissionIfNeeded()
                val uris = incomingSharedUris
                onConsumeIncomingSharedUris()
                vaultViewModel.enqueuePhotosToVault(uris)
                currentTab = TeleVaultTab.PHOTOS
            },
            onSendToFolder = { folder ->
                ensureNotificationPermissionIfNeeded()
                val uris = incomingSharedUris
                onConsumeIncomingSharedUris()
                vaultViewModel.enqueueFilesToFolder(uris, folder, forceDocument = true)
                currentTab = TeleVaultTab.DRIVE
                vaultViewModel.openFolder(folder)
            },
            onDismiss = onConsumeIncomingSharedUris
        )
    }
}
