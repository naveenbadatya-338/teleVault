package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.DriveFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.SecureCredentialStore
import com.example.data.local.TeleVaultDatabase
import com.example.data.local.ThemeMode
import com.example.data.backup.CameraRollBackupManager
import com.example.data.model.DownloadProgressState
import com.example.data.model.FolderStorageStat
import com.example.data.model.SplitFileGrouper
import com.example.data.model.StorageStats
import com.example.data.model.TelegramUserProfile
import com.example.data.model.UpdateInfo
import com.example.data.model.UploadTask
import com.example.data.model.VaultBackupStats
import com.example.data.telegram.LargeFileInfo
import com.example.data.telegram.TdLibManager
import com.example.data.telegram.UploadQueueManager
import com.example.util.FileHelpers
import com.example.util.Formatters
import com.example.util.UpdateChecker
import com.example.util.VaultCrypto
import com.example.util.VaultIndexBackup
import com.example.util.VaultLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class PhotoDateGroup(
    val label: String,
    val items: List<MediaItemEntity>
)

enum class PhotoFilter(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    FAVORITES("Favorites"),
    SCREENSHOTS("Screenshots"),
    LARGE_VIDEOS("Large Videos"),
    RECENT("Recent"),
    ENCRYPTED("Encrypted")
}

enum class DriveSortBy(val label: String) {
    DATE("Date"),
    NAME("Name"),
    SIZE("Size")
}

data class PendingDuplicatePrompt(
    val duplicateNames: List<String>,
    val uniqueUris: List<Uri>,
    val allUris: List<Uri>,
    val targetChatId: Long,
    val targetFolderName: String,
    val forceDocument: Boolean
)

data class PendingLargeFilePrompt(
    val oversizedFiles: List<LargeFileInfo>,
    val normalUris: List<Uri>,
    val targetChatId: Long,
    val targetFolderName: String,
    val forceDocument: Boolean,
    val isPremium: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
class VaultViewModel(
    private val tdLibManager: TdLibManager,
    private val uploadQueueManager: UploadQueueManager,
    private val database: TeleVaultDatabase,
    private val credentialStore: SecureCredentialStore
) : ViewModel() {

    val currentUser: StateFlow<TelegramUserProfile?> = tdLibManager.currentUser
    val isSyncing: StateFlow<Boolean> = tdLibManager.isSyncing
    val uploadTasks: StateFlow<List<UploadTask>> = uploadQueueManager.tasks
    val downloadStates: StateFlow<Map<Int, DownloadProgressState>> = tdLibManager.downloadStates
    val uploadAsOriginalDocument: StateFlow<Boolean> = credentialStore.uploadAsOriginalDocument
    val photosVaultChatId: StateFlow<Long> = tdLibManager.photosVaultChatId

    // App Lock & Security preferences
    val appLockEnabled: StateFlow<Boolean> = credentialStore.appLockEnabled
    val biometricEnabled: StateFlow<Boolean> = credentialStore.biometricEnabled
    val hasPin: StateFlow<Boolean> = credentialStore.hasPinFlow
    val autoLockTimeoutSec: StateFlow<Int> = credentialStore.autoLockTimeoutSec
    val flagSecureEnabled: StateFlow<Boolean> = credentialStore.flagSecureEnabled
    val e2eeEnabled: StateFlow<Boolean> = credentialStore.e2eeEnabled
    val hasE2eePassphrase: StateFlow<Boolean> = credentialStore.hasE2eePassphrase

    // Theme preferences
    val themeMode: StateFlow<ThemeMode> = credentialStore.themeMode
    val dynamicColorEnabled: StateFlow<Boolean> = credentialStore.dynamicColorEnabled

    // Transfer & Backup preferences
    val wifiOnlyUploads: StateFlow<Boolean> = credentialStore.wifiOnlyUploads
    val cacheLimitMb: StateFlow<Int> = credentialStore.cacheLimitMb
    val autoBackupEnabled: StateFlow<Boolean> = credentialStore.autoBackupEnabled
    val autoBackupWifiOnly: StateFlow<Boolean> = credentialStore.autoBackupWifiOnly
    val autoBackupChargingOnly: StateFlow<Boolean> = credentialStore.autoBackupChargingOnly
    val isUploadPaused: StateFlow<Boolean> = uploadQueueManager.isPaused
    val photosGridColumns: StateFlow<Int> = credentialStore.photosGridColumns
    val driveGridColumns: StateFlow<Int> = credentialStore.driveGridColumns
    val allActiveItems: StateFlow<List<MediaItemEntity>> = database.mediaItemDao().observeAllActiveItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val debugLogs: StateFlow<List<String>> = VaultLogger.entries

    private val _updateInfo = MutableStateFlow<UpdateInfo?>(null)
    val updateInfo: StateFlow<UpdateInfo?> = _updateInfo.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _backupStats = MutableStateFlow<VaultBackupStats?>(null)
    val backupStats: StateFlow<VaultBackupStats?> = _backupStats.asStateFlow()

    private val _isScanningBackup = MutableStateFlow(false)
    val isScanningBackup: StateFlow<Boolean> = _isScanningBackup.asStateFlow()

    val trashedItems: StateFlow<List<MediaItemEntity>> = database.mediaItemDao().observeTrashedItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trashedCount: StateFlow<Int> = database.mediaItemDao().observeTrashedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _selectedFolder = MutableStateFlow<DriveFolderEntity?>(null)
    val selectedFolder: StateFlow<DriveFolderEntity?> = _selectedFolder.asStateFlow()

    private val _photoSearchQuery = MutableStateFlow("")
    val photoSearchQuery: StateFlow<String> = _photoSearchQuery.asStateFlow()

    private val _photoFilter = MutableStateFlow(PhotoFilter.ALL)
    val photoFilter: StateFlow<PhotoFilter> = _photoFilter.asStateFlow()

    private val _driveSearchQuery = MutableStateFlow("")
    val driveSearchQuery: StateFlow<String> = _driveSearchQuery.asStateFlow()

    private val _driveSortBy = MutableStateFlow(DriveSortBy.DATE)
    val driveSortBy: StateFlow<DriveSortBy> = _driveSortBy.asStateFlow()

    private val _driveSortAsc = MutableStateFlow(false)
    val driveSortAsc: StateFlow<Boolean> = _driveSortAsc.asStateFlow()

    private val _isDriveGridView = MutableStateFlow(false)
    val isDriveGridView: StateFlow<Boolean> = _isDriveGridView.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    private val _pendingDuplicatePrompt = MutableStateFlow<PendingDuplicatePrompt?>(null)
    val pendingDuplicatePrompt: StateFlow<PendingDuplicatePrompt?> = _pendingDuplicatePrompt.asStateFlow()

    private val _pendingLargeFilePrompt = MutableStateFlow<PendingLargeFilePrompt?>(null)
    val pendingLargeFilePrompt: StateFlow<PendingLargeFilePrompt?> = _pendingLargeFilePrompt.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    val totalPhotoCount: StateFlow<Int> = database.mediaItemDao().observeTotalMediaCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalFolderCount: StateFlow<Int> = database.driveFolderDao().observeFolderCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val rawPhotoItems: StateFlow<List<MediaItemEntity>> = tdLibManager.photosVaultChatId
        .flatMapLatest { chatId ->
            if (chatId == 0L) flowOf(emptyList())
            else database.mediaItemDao().observeGalleryItems(chatId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val groupedPhotos = rawPhotoItems
        .map { SplitFileGrouper.groupItems(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.example.data.model.GroupedMediaResult(emptyList(), emptyMap())
        )

    val allPhotoItems: StateFlow<List<MediaItemEntity>> = groupedPhotos
        .map { it.displayItems }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredPhotoGroups: StateFlow<List<PhotoDateGroup>> = combine(
        allPhotoItems,
        _photoSearchQuery,
        _photoFilter
    ) { items, query, filter ->
        val sevenDaysAgo = (System.currentTimeMillis() / 1000L) - (7L * 24L * 3600L)
        val byFilter = when (filter) {
            PhotoFilter.ALL -> items
            PhotoFilter.PHOTOS -> items.filter { it.isImage && !it.isVideo }
            PhotoFilter.VIDEOS -> items.filter { it.isVideo }
            PhotoFilter.FAVORITES -> items.filter { it.isFavorite }
            PhotoFilter.SCREENSHOTS -> items.filter {
                it.displayName.contains("screenshot", ignoreCase = true) ||
                    it.displayName.contains("screen_", ignoreCase = true)
            }
            PhotoFilter.LARGE_VIDEOS -> items.filter { it.isVideo && it.fileSizeBytes >= 50L * 1024L * 1024L }
            PhotoFilter.RECENT -> items.filter { it.dateAddedEpochSec >= sevenDaysAgo }
            PhotoFilter.ENCRYPTED -> items.filter { it.isEncrypted || VaultCrypto.isEncryptedFileName(it.displayName) }
        }
        val filtered = if (query.isBlank()) byFilter else {
            byFilter.filter {
                it.displayName.contains(query, ignoreCase = true) ||
                    it.caption.contains(query, ignoreCase = true)
            }
        }
        val grouped = LinkedHashMap<String, MutableList<MediaItemEntity>>()
        for (item in filtered) {
            val header = Formatters.formatDateHeader(item.dateAddedEpochSec)
            grouped.getOrPut(header) { mutableListOf() }.add(item)
        }
        grouped.map { (label, list) -> PhotoDateGroup(label = label, items = list) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val driveFolders: StateFlow<List<DriveFolderEntity>> = combine(
        database.driveFolderDao().observeDriveFolders(),
        _driveSearchQuery
    ) { folders, query ->
        if (query.isBlank()) folders else {
            folders.filter { it.title.contains(query, ignoreCase = true) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allDriveFoldersRaw: StateFlow<List<DriveFolderEntity>> =
        database.driveFolderDao().observeDriveFolders()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val storageStats: StateFlow<StorageStats> = combine(
        database.mediaItemDao().observeAllActiveItems(),
        database.driveFolderDao().observeDriveFolders(),
        database.driveFolderDao().observePhotosVault(),
        trashedCount
    ) { allItems, driveFoldersList, photosVault, trashCnt ->
        val folderNames = mutableMapOf<Long, Pair<String, Boolean>>()
        if (photosVault != null) folderNames[photosVault.chatId] = photosVault.title to true
        driveFoldersList.forEach { folderNames[it.chatId] = it.title to false }

        var photosBytes = 0L
        var videosBytes = 0L
        var docsBytes = 0L
        allItems.forEach { item ->
            when {
                item.isVideo -> videosBytes += item.fileSizeBytes
                item.isImage -> photosBytes += item.fileSizeBytes
                else -> docsBytes += item.fileSizeBytes
            }
        }
        val byChat = allItems.groupBy { it.chatId }.map { (chatId, list) ->
            val meta = folderNames[chatId]
            FolderStorageStat(
                chatId = chatId,
                title = meta?.first ?: "Vault Channel",
                isPhotosVault = meta?.second ?: false,
                itemCount = list.size,
                totalBytes = list.sumOf { it.fileSizeBytes }
            )
        }.sortedByDescending { it.totalBytes }

        StorageStats(
            totalBytes = photosBytes + videosBytes + docsBytes,
            photosBytes = photosBytes,
            videosBytes = videosBytes,
            docsBytes = docsBytes,
            totalItems = allItems.size,
            trashedCount = trashCnt,
            folderStats = byChat
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageStats())

    val existingDuplicates: StateFlow<List<List<MediaItemEntity>>> =
        database.mediaItemDao().observeAllActiveItems()
            .map { items ->
                items.groupBy {
                    if (it.remoteUniqueId.isNotBlank()) "ru:${it.remoteUniqueId}"
                    else "ns:${it.chatId}|${it.displayName.lowercase()}|${it.fileSizeBytes}"
                }.values.filter { it.size > 1 }.toList()
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val rawSelectedFolderItems: StateFlow<List<MediaItemEntity>> = _selectedFolder
        .flatMapLatest { folder ->
            if (folder == null) flowOf(emptyList())
            else database.mediaItemDao().observeItemsByChat(folder.chatId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val groupedFolder = rawSelectedFolderItems
        .map { SplitFileGrouper.groupItems(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            com.example.data.model.GroupedMediaResult(emptyList(), emptyMap())
        )

    private val allSplitPartsMap: StateFlow<Map<String, List<MediaItemEntity>>> = combine(
        groupedPhotos,
        groupedFolder
    ) { photos, folder ->
        photos.partsByVirtualId + folder.partsByVirtualId
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val selectedFolderItems: StateFlow<List<MediaItemEntity>> = combine(
        groupedFolder.map { it.displayItems },
        _driveSearchQuery,
        _driveSortBy,
        _driveSortAsc
    ) { items, query, sortBy, asc ->
        val filtered = if (query.isBlank()) items else {
            items.filter {
                it.displayName.contains(query, ignoreCase = true) ||
                    it.caption.contains(query, ignoreCase = true)
            }
        }
        val sorted = when (sortBy) {
            DriveSortBy.NAME -> filtered.sortedBy { it.displayName.lowercase() }
            DriveSortBy.DATE -> filtered.sortedBy { it.dateAddedEpochSec }
            DriveSortBy.SIZE -> filtered.sortedBy { it.fileSizeBytes }
        }
        if (asc) sorted else sorted.reversed()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val maskedApiId: String
        get() = Formatters.maskApiId(credentialStore.getApiCredentials()?.apiId)

    fun resolveParts(item: MediaItemEntity): List<MediaItemEntity> {
        if (!SplitFileGrouper.isVirtualSplitItem(item)) return listOf(item)
        return allSplitPartsMap.value[item.id] ?: listOf(item)
    }

    suspend fun readFileRange(
        fileId: Int,
        offset: Long,
        length: Int,
        isCancelled: () -> Boolean
    ): ByteArray? = tdLibManager.readFileRange(fileId, offset, length, isCancelled)

    init {
        refreshCacheSize()
        viewModelScope.launch {
            uploadQueueManager.errors.collect { err ->
                _messages.tryEmit(err)
            }
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            uploadQueueManager.restorePendingIfNeeded()
            tdLibManager.syncVaultAndFolders()
            purgeExpiredTrash()
            enforceCacheLimit()
            refreshCacheSize()
        }
    }

    fun refreshFolder(chatId: Long) {
        viewModelScope.launch {
            tdLibManager.syncChatHistory(chatId)
            refreshCacheSize()
        }
    }

    fun updatePhotoSearch(query: String) {
        _photoSearchQuery.value = query
    }

    fun setPhotoFilter(filter: PhotoFilter) {
        _photoFilter.value = filter
    }

    fun updateDriveSearch(query: String) {
        _driveSearchQuery.value = query
    }

    fun setDriveSort(sortBy: DriveSortBy) {
        if (_driveSortBy.value == sortBy) {
            _driveSortAsc.value = !_driveSortAsc.value
        } else {
            _driveSortBy.value = sortBy
            _driveSortAsc.value = (sortBy == DriveSortBy.NAME)
        }
    }

    fun toggleDriveGridView() {
        _isDriveGridView.value = !_isDriveGridView.value
    }

    fun openFolder(folder: DriveFolderEntity) {
        _selectedFolder.value = folder
        _driveSearchQuery.value = ""
        refreshFolder(folder.chatId)
    }

    fun closeFolder() {
        _selectedFolder.value = null
        _driveSearchQuery.value = ""
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            tdLibManager.createDriveFolder(name)
                .onSuccess { folder -> _messages.tryEmit("Created folder \"${folder.title}\"") }
                .onFailure { err -> _messages.tryEmit(err.message ?: "Could not create folder.") }
        }
    }

    fun renameFolder(folder: DriveFolderEntity, newName: String) {
        viewModelScope.launch {
            tdLibManager.renameDriveFolder(folder.chatId, newName)
                .onSuccess {
                    if (_selectedFolder.value?.chatId == folder.chatId) {
                        _selectedFolder.value = folder.copy(title = newName.trim())
                    }
                    _messages.tryEmit("Renamed folder to \"${newName.trim()}\"")
                }
                .onFailure { err -> _messages.tryEmit(err.message ?: "Could not rename folder.") }
        }
    }

    fun deleteFolder(folder: DriveFolderEntity) {
        viewModelScope.launch {
            tdLibManager.deleteDriveFolder(folder.chatId)
                .onSuccess {
                    if (_selectedFolder.value?.chatId == folder.chatId) {
                        _selectedFolder.value = null
                    }
                    _messages.tryEmit("Deleted folder \"${folder.title}\"")
                }
                .onFailure { err -> _messages.tryEmit(err.message ?: "Could not delete folder.") }
        }
    }

    fun enqueuePhotosToVault(uris: List<Uri>) {
        val vaultId = tdLibManager.photosVaultChatId.value
        if (vaultId == 0L) {
            _messages.tryEmit("Setting up your Photos Vault… please try again in a moment.")
            refreshAll()
            return
        }
        checkAndEnqueue(
            uris = uris,
            targetChatId = vaultId,
            targetFolderName = TdLibManager.PHOTOS_VAULT_TITLE,
            forceDocument = false
        )
    }

    fun enqueueFilesToFolder(
        uris: List<Uri>,
        folder: DriveFolderEntity,
        forceDocument: Boolean = true
    ) {
        checkAndEnqueue(
            uris = uris,
            targetChatId = folder.chatId,
            targetFolderName = folder.title,
            forceDocument = forceDocument
        )
    }

    private fun checkAndEnqueue(
        uris: List<Uri>,
        targetChatId: Long,
        targetFolderName: String,
        forceDocument: Boolean
    ) {
        viewModelScope.launch {
            val oversized = uploadQueueManager.findOversizedFiles(uris)
            if (oversized.isNotEmpty()) {
                val oversizedSet = oversized.map { it.uri }.toSet()
                val normalUris = uris.filterNot { it in oversizedSet }
                _pendingLargeFilePrompt.value = PendingLargeFilePrompt(
                    oversizedFiles = oversized,
                    normalUris = normalUris,
                    targetChatId = targetChatId,
                    targetFolderName = targetFolderName,
                    forceDocument = forceDocument,
                    isPremium = tdLibManager.currentUser.value?.isPremium == true
                )
                return@launch
            }
            checkDuplicatesAndEnqueue(uris, targetChatId, targetFolderName, forceDocument)
        }
    }

    private suspend fun checkDuplicatesAndEnqueue(
        uris: List<Uri>,
        targetChatId: Long,
        targetFolderName: String,
        forceDocument: Boolean
    ) {
        if (uris.isEmpty()) return
        val check = uploadQueueManager.checkDuplicates(uris, targetChatId)
        if (check.duplicateNames.isNotEmpty()) {
            _pendingDuplicatePrompt.value = PendingDuplicatePrompt(
                duplicateNames = check.duplicateNames,
                uniqueUris = check.uniqueUris,
                allUris = uris,
                targetChatId = targetChatId,
                targetFolderName = targetFolderName,
                forceDocument = forceDocument
            )
        } else {
            uploadQueueManager.enqueueUris(
                uris = uris,
                targetChatId = targetChatId,
                targetFolderName = targetFolderName,
                forceDocument = forceDocument
            )
            _messages.tryEmit("Queued ${uris.size} item(s) for \"$targetFolderName\"")
        }
    }

    fun resolveLargeFilePrompt(splitAndUpload: Boolean) {
        val prompt = _pendingLargeFilePrompt.value ?: return
        _pendingLargeFilePrompt.value = null
        viewModelScope.launch {
            if (splitAndUpload) {
                if (prompt.normalUris.isNotEmpty()) {
                    checkDuplicatesAndEnqueue(
                        prompt.normalUris,
                        prompt.targetChatId,
                        prompt.targetFolderName,
                        prompt.forceDocument
                    )
                }
                prompt.oversizedFiles.forEach { info ->
                    uploadQueueManager.enqueueSplitFile(
                        info = info,
                        targetChatId = prompt.targetChatId,
                        targetFolderName = prompt.targetFolderName
                    )
                }
                val totalParts = prompt.oversizedFiles.sumOf { it.partCount }
                _messages.tryEmit(
                    "Splitting ${prompt.oversizedFiles.size} large file(s) into $totalParts parts for \"${prompt.targetFolderName}\""
                )
            } else {
                if (prompt.normalUris.isNotEmpty()) {
                    checkDuplicatesAndEnqueue(
                        prompt.normalUris,
                        prompt.targetChatId,
                        prompt.targetFolderName,
                        prompt.forceDocument
                    )
                } else {
                    _messages.tryEmit("Skipped ${prompt.oversizedFiles.size} file(s) exceeding Telegram's limit.")
                }
            }
        }
    }

    fun dismissLargeFilePrompt() {
        _pendingLargeFilePrompt.value = null
    }

    fun resolveDuplicatePrompt(skipDuplicates: Boolean) {
        val prompt = _pendingDuplicatePrompt.value ?: return
        _pendingDuplicatePrompt.value = null
        val urisToUpload = if (skipDuplicates) prompt.uniqueUris else prompt.allUris
        if (urisToUpload.isEmpty()) {
            _messages.tryEmit("Skipped ${prompt.duplicateNames.size} duplicate file(s)")
            return
        }
        uploadQueueManager.enqueueUris(
            uris = urisToUpload,
            targetChatId = prompt.targetChatId,
            targetFolderName = prompt.targetFolderName,
            forceDocument = prompt.forceDocument
        )
        _messages.tryEmit("Queued ${urisToUpload.size} item(s) for \"${prompt.targetFolderName}\"")
    }

    fun dismissDuplicatePrompt() {
        _pendingDuplicatePrompt.value = null
    }

    fun cancelUpload(taskId: String) = uploadQueueManager.cancelTask(taskId)
    fun retryUpload(taskId: String) = uploadQueueManager.retryTask(taskId)
    fun dismissUpload(taskId: String) = uploadQueueManager.dismissTask(taskId)
    fun clearCompletedUploads() = uploadQueueManager.clearCompleted()
    fun pauseUploads() = uploadQueueManager.pauseAll()
    fun resumeUploads() = uploadQueueManager.resumeAll()
    fun togglePauseUpload(taskId: String) = uploadQueueManager.togglePauseTask(taskId)
    fun moveUploadNext(taskId: String) = uploadQueueManager.moveTaskNext(taskId)
    fun restorePendingUploads() = uploadQueueManager.restorePendingIfNeeded()
    fun setPhotosGridColumns(cols: Int) = credentialStore.setPhotosGridColumns(cols)
    fun setDriveGridColumns(cols: Int) = credentialStore.setDriveGridColumns(cols)
    fun cancelDownload(fileId: Int) = tdLibManager.cancelFileDownload(fileId)
    fun removeCachedFile(item: MediaItemEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val path = item.localFilePath ?: return@launch
            runCatching { File(path).delete() }
            database.mediaItemDao().upsert(item.copy(localFilePath = null))
            refreshCacheSize()
            _messages.tryEmit("Removed local copy of \"${item.displayName}\"")
        }
    }
    fun exportDebugLog(context: Context, destUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            VaultLogger.exportToUri(context, destUri)
                .onSuccess { count -> _messages.tryEmit("Exported $count log entries") }
                .onFailure { _messages.tryEmit("Log export failed: ${it.message}") }
        }
    }
    fun clearDebugLog() {
        VaultLogger.clear()
        _messages.tryEmit("Diagnostic log cleared")
    }

    fun renameItem(item: MediaItemEntity, newName: String) {
        viewModelScope.launch {
            val parts = resolveParts(item)
            val result = if (SplitFileGrouper.isVirtualSplitItem(item) && parts.size > 1) {
                tdLibManager.renameSplitGroup(parts, newName)
            } else {
                tdLibManager.renameMediaItem(item, newName)
            }
            result
                .onSuccess { _messages.tryEmit("Renamed to \"$newName\"") }
                .onFailure { _messages.tryEmit(it.message ?: "Rename failed.") }
        }
    }

    fun updateCaption(item: MediaItemEntity, newCaption: String) {
        viewModelScope.launch {
            tdLibManager.updateCaption(item, newCaption)
                .onSuccess { _messages.tryEmit("Caption updated") }
                .onFailure { _messages.tryEmit(it.message ?: "Could not update caption.") }
        }
    }

    fun forwardToSavedMessages(items: List<MediaItemEntity>) {
        if (items.isEmpty()) return
        val expanded = items.flatMap { resolveParts(it) }.distinctBy { it.id }
        viewModelScope.launch {
            tdLibManager.forwardToSavedMessages(expanded)
                .onSuccess { _messages.tryEmit("Forwarded ${items.size} item(s) to Saved Messages") }
                .onFailure { _messages.tryEmit(it.message ?: "Could not forward item.") }
        }
    }

    // Soft-delete (30-day Trash) & permanent delete
    fun deleteItem(item: MediaItemEntity) {
        moveItemsToTrash(listOf(item))
    }

    fun deleteItemsBatch(items: List<MediaItemEntity>) {
        moveItemsToTrash(items)
    }

    fun moveItemsToTrash(items: List<MediaItemEntity>) {
        if (items.isEmpty()) return
        val expanded = items.flatMap { resolveParts(it) }.distinctBy { it.id }
        val nowSec = System.currentTimeMillis() / 1000L
        viewModelScope.launch {
            database.mediaItemDao().setTrashed(expanded.map { it.id }, true, nowSec)
            _messages.tryEmit("Moved ${items.size} item(s) to Trash (30 days)")
        }
    }

    fun restoreFromTrash(items: List<MediaItemEntity>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            database.mediaItemDao().setTrashed(items.map { it.id }, false, 0L)
            _messages.tryEmit("Restored ${items.size} item(s)")
        }
    }

    fun permanentlyDeleteItems(items: List<MediaItemEntity>) {
        if (items.isEmpty()) return
        val expanded = items.flatMap { resolveParts(it) }.distinctBy { it.id }
        viewModelScope.launch {
            tdLibManager.deleteMediaItemsBatch(expanded)
                .onSuccess { _messages.tryEmit("Permanently deleted ${items.size} item(s)") }
                .onFailure { _messages.tryEmit(it.message ?: "Permanent delete failed.") }
        }
    }

    fun emptyTrash() {
        val allTrashed = trashedItems.value
        if (allTrashed.isEmpty()) return
        permanentlyDeleteItems(allTrashed)
    }

    private suspend fun purgeExpiredTrash() {
        val cutoffSec = (System.currentTimeMillis() / 1000L) - (30L * 24L * 3600L)
        val expired = database.mediaItemDao().getExpiredTrashedItems(cutoffSec)
        if (expired.isNotEmpty()) {
            tdLibManager.deleteMediaItemsBatch(expired)
        }
    }

    fun toggleFolderLock(folder: DriveFolderEntity) {
        viewModelScope.launch {
            val next = !folder.isLocked
            database.driveFolderDao().setLocked(folder.chatId, next)
            _messages.tryEmit(
                if (next) "Locked folder \"${folder.title}\""
                else "Unlocked folder \"${folder.title}\""
            )
        }
    }

    fun cleanUpDuplicates() {
        val groups = existingDuplicates.value
        val toTrash = groups.flatMap { group ->
            group.sortedByDescending { it.dateAddedEpochSec }.drop(1)
        }
        if (toTrash.isEmpty()) {
            _messages.tryEmit("No duplicate files found")
            return
        }
        moveItemsToTrash(toTrash)
    }

    fun moveItemsToFolder(items: List<MediaItemEntity>, targetFolder: DriveFolderEntity) {
        if (items.isEmpty()) return
        val expanded = items.flatMap { resolveParts(it) }.distinctBy { it.id }
        viewModelScope.launch {
            tdLibManager.moveMediaItems(expanded, targetFolder.chatId)
                .onSuccess {
                    _messages.tryEmit("Moved ${items.size} item(s) to \"${targetFolder.title}\"")
                }
                .onFailure { _messages.tryEmit(it.message ?: "Move failed.") }
        }
    }

    fun toggleFavorite(item: MediaItemEntity) {
        val parts = resolveParts(item)
        val newValue = !item.isFavorite
        viewModelScope.launch {
            database.mediaItemDao().setFavorites(parts.map { it.id }, newValue)
            _messages.tryEmit(if (newValue) "Added to Favorites" else "Removed from Favorites")
        }
    }

    fun setFavoritesBatch(items: List<MediaItemEntity>, favorite: Boolean) {
        if (items.isEmpty()) return
        val ids = items.flatMap { resolveParts(it) }.map { it.id }.distinct()
        viewModelScope.launch {
            database.mediaItemDao().setFavorites(ids, favorite)
            _messages.tryEmit(
                if (favorite) "Added ${items.size} item(s) to Favorites"
                else "Removed ${items.size} item(s) from Favorites"
            )
        }
    }

    suspend fun downloadAndMergeToSaf(
        context: Context,
        item: MediaItemEntity,
        destinationUri: Uri
    ): Boolean = withContext(Dispatchers.IO) {
        val parts = resolveParts(item)
        if (parts.size <= 1) {
            val localPath = item.localFilePath?.takeIf { File(it).exists() }
                ?: ensureLocalFile(item.telegramFileId)
                ?: return@withContext false
            val finalPath = maybeDecryptToCache(context, item, localPath) ?: return@withContext false
            return@withContext FileHelpers.copyToSafUri(context, finalPath, destinationUri)
        }
        runCatching {
            context.contentResolver.openOutputStream(destinationUri)?.use { output ->
                val buffer = ByteArray(256 * 1024)
                parts.forEachIndexed { idx, part ->
                    emitMessage("Downloading part ${idx + 1}/${parts.size} of \"${item.displayName}\"…")
                    val path = part.localFilePath?.takeIf { File(it).exists() }
                        ?: ensureLocalFile(part.telegramFileId)
                        ?: error("Could not download part ${idx + 1}")
                    File(path).inputStream().use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
            } != null
        }.getOrDefault(false)
    }

    suspend fun downloadAndMergeToCache(
        context: Context,
        item: MediaItemEntity
    ): String? = withContext(Dispatchers.IO) {
        val parts = resolveParts(item)
        if (parts.size <= 1) {
            val path = item.localFilePath?.takeIf { File(it).exists() }
                ?: ensureLocalFile(item.telegramFileId)
                ?: return@withContext null
            return@withContext maybeDecryptToCache(context, item, path)
        }
        val shareDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val safeName = item.displayName.replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        val dest = File(shareDir, safeName.ifBlank { "merged_${System.currentTimeMillis()}" })
        val totalNeeded = parts.sumOf { it.fileSizeBytes }
        if (FileHelpers.getAvailableBytes(shareDir) < totalNeeded + 64L * 1024L * 1024L) {
            emitMessage("Not enough free storage to combine \"${item.displayName}\" (${Formatters.formatBytes(totalNeeded)}).")
            return@withContext null
        }
        runCatching {
            FileOutputStream(dest).use { output ->
                val buffer = ByteArray(256 * 1024)
                parts.forEachIndexed { idx, part ->
                    emitMessage("Combining part ${idx + 1}/${parts.size}…")
                    val path = part.localFilePath?.takeIf { File(it).exists() }
                        ?: ensureLocalFile(part.telegramFileId)
                        ?: error("Could not download part ${idx + 1}")
                    File(path).inputStream().use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
            dest.absolutePath
        }.onFailure {
            runCatching { dest.delete() }
        }.getOrNull()
    }

    fun requestDownload(fileId: Int) {
        tdLibManager.requestFileDownload(fileId, priority = 32)
    }

    fun requestThumbnail(fileId: Int) {
        tdLibManager.requestThumbnailDownload(fileId)
    }

    fun requestThumbnailForItem(item: MediaItemEntity) {
        tdLibManager.ensureThumbnailForItem(item)
    }

    suspend fun ensureLocalFile(fileId: Int): String? {
        return tdLibManager.ensureLocalFile(fileId)
    }

    private fun maybeDecryptToCache(
        context: Context,
        item: MediaItemEntity,
        localPath: String
    ): String? {
        val src = File(localPath)
        val shouldDecrypt = item.isEncrypted || VaultCrypto.isEncryptedFileName(item.displayName) || VaultCrypto.hasMagicHeader(src)
        if (!shouldDecrypt) return localPath
        val pass = credentialStore.getE2eePassphrase()
        if (pass.isNullOrBlank()) {
            emitMessage("Set your E2EE passphrase in Account to decrypt \"${item.displayName}\".")
            return null
        }
        val outDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val decryptedName = VaultCrypto.toDecryptedFileName(item.displayName)
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        val dest = File(outDir, decryptedName.ifBlank { "decrypted_${System.currentTimeMillis()}" })
        return runCatching {
            VaultCrypto.decryptFile(src, dest, pass).absolutePath
        }.onFailure {
            runCatching { dest.delete() }
            emitMessage("Decryption failed: wrong passphrase or corrupted file.")
        }.getOrNull()
    }

    fun toggleUploadAsOriginal(enabled: Boolean) {
        credentialStore.setUploadAsOriginalDocument(enabled)
    }

    // Theme & Display Controls
    fun setThemeMode(mode: ThemeMode) = credentialStore.setThemeMode(mode)
    fun toggleDynamicColor(enabled: Boolean) = credentialStore.setDynamicColorEnabled(enabled)

    // Transfer & Cache Controls
    fun toggleWifiOnlyUploads(enabled: Boolean) = credentialStore.setWifiOnlyUploads(enabled)

    fun setCacheLimitMb(limitMb: Int) {
        credentialStore.setCacheLimitMb(limitMb)
        viewModelScope.launch {
            if (limitMb > 0) enforceCacheLimit()
        }
    }

    private suspend fun enforceCacheLimit() {
        val limit = credentialStore.cacheLimitMb.value
        if (limit > 0) {
            tdLibManager.pruneLocalCache(limit)
            refreshCacheSize()
        }
    }

    // App Lock & E2EE Controls
    fun savePin(pin: String) {
        credentialStore.savePin(pin)
        _messages.tryEmit("App lock enabled")
    }

    fun verifyPin(pin: String): Boolean = credentialStore.verifyPin(pin)

    fun disableAppLock() {
        credentialStore.disableAppLockAndClearPin()
        _messages.tryEmit("App lock disabled")
    }

    fun toggleBiometric(enabled: Boolean) {
        credentialStore.setBiometricEnabled(enabled)
    }

    fun setAutoLockTimeoutSec(seconds: Int) {
        credentialStore.setAutoLockTimeoutSec(seconds)
    }

    fun toggleFlagSecure(enabled: Boolean) {
        credentialStore.setFlagSecureEnabled(enabled)
    }

    fun saveE2eePassphrase(passphrase: String) {
        credentialStore.saveE2eePassphrase(passphrase)
        _messages.tryEmit("Client-side E2EE enabled for new uploads")
    }

    fun toggleE2ee(enabled: Boolean) {
        credentialStore.setE2eeEnabled(enabled)
        _messages.tryEmit(if (enabled) "E2EE enabled" else "E2EE paused for new uploads")
    }

    fun clearE2eePassphrase() {
        credentialStore.clearE2eePassphrase()
        _messages.tryEmit("E2EE passphrase removed")
    }

    // Camera-Roll Auto Backup
    fun toggleAutoBackup(context: Context, enabled: Boolean) {
        credentialStore.setAutoBackupEnabled(enabled)
        CameraRollBackupManager.schedulePeriodicBackup(
            context = context,
            enabled = enabled,
            wifiOnly = credentialStore.autoBackupWifiOnly.value,
            chargingOnly = credentialStore.autoBackupChargingOnly.value
        )
        _messages.tryEmit(if (enabled) "Auto camera-roll backup scheduled" else "Auto camera-roll backup paused")
    }

    fun toggleAutoBackupWifiOnly(context: Context, enabled: Boolean) {
        credentialStore.setAutoBackupWifiOnly(enabled)
        CameraRollBackupManager.schedulePeriodicBackup(
            context = context,
            enabled = credentialStore.autoBackupEnabled.value,
            wifiOnly = enabled,
            chargingOnly = credentialStore.autoBackupChargingOnly.value
        )
    }

    fun toggleAutoBackupChargingOnly(context: Context, enabled: Boolean) {
        credentialStore.setAutoBackupChargingOnly(enabled)
        CameraRollBackupManager.schedulePeriodicBackup(
            context = context,
            enabled = credentialStore.autoBackupEnabled.value,
            wifiOnly = credentialStore.autoBackupWifiOnly.value,
            chargingOnly = enabled
        )
    }

    fun scanCameraRoll(context: Context) {
        viewModelScope.launch {
            _isScanningBackup.value = true
            val stats = CameraRollBackupManager.scanDeviceMedia(context, database)
            _backupStats.value = stats
            _isScanningBackup.value = false
        }
    }

    fun backupPendingCameraRoll(context: Context) {
        val stats = _backupStats.value
        if (stats == null || stats.pendingUris.isEmpty()) {
            _messages.tryEmit("Everything scanned is already backed up!")
            return
        }
        enqueuePhotosToVault(stats.pendingUris.take(30))
    }

    // Folder Upload (SAF tree)
    fun enqueueFolderTree(uris: List<Uri>, folderName: String) {
        if (uris.isEmpty()) {
            _messages.tryEmit("No files found in selected folder.")
            return
        }
        viewModelScope.launch {
            val clean = folderName.ifBlank { "Uploaded Folder" }
            val existing = allDriveFoldersRaw.value.firstOrNull { it.title.equals(clean, ignoreCase = true) }
            val target = existing ?: tdLibManager.createDriveFolder(clean).getOrNull()
            if (target == null) {
                _messages.tryEmit("Could not create destination Drive folder.")
                return@launch
            }
            enqueueFilesToFolder(uris, target, forceDocument = true)
        }
    }

    // Export / Import Vault Index
    fun exportVaultIndex(context: Context, destUri: Uri) {
        viewModelScope.launch {
            VaultIndexBackup.exportToUri(context, database, destUri)
                .onSuccess { count -> _messages.tryEmit("Exported vault index ($count records)") }
                .onFailure { _messages.tryEmit("Export failed: ${it.message}") }
        }
    }

    fun importVaultIndex(context: Context, srcUri: Uri) {
        viewModelScope.launch {
            VaultIndexBackup.importFromUri(context, database, srcUri)
                .onSuccess { sum ->
                    _messages.tryEmit("Imported ${sum.foldersUpdated} folder(s) and ${sum.itemsUpdated} item(s)")
                }
                .onFailure { _messages.tryEmit("Import failed: ${it.message}") }
        }
    }

    // GitHub Releases Update Checker
    fun checkForUpdates(currentVersion: String, silentIfLatest: Boolean = false) {
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            UpdateChecker.checkForUpdate(currentVersion)
                .onSuccess { info ->
                    if (info != null) {
                        _updateInfo.value = info
                    } else if (!silentIfLatest) {
                        _messages.tryEmit("You're on the latest version (v$currentVersion)")
                    }
                }
                .onFailure { err ->
                    if (!silentIfLatest) {
                        _messages.tryEmit("Update check failed: ${err.message}")
                    }
                }
            _isCheckingUpdate.value = false
        }
    }

    fun dismissUpdateDialog() {
        _updateInfo.value = null
    }

    fun refreshCacheSize() {
        _cacheSizeBytes.value = tdLibManager.getLocalCacheSizeBytes()
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            val freed = tdLibManager.clearThumbnailCache()
            _cacheSizeBytes.value = tdLibManager.getLocalCacheSizeBytes()
            _messages.tryEmit("Cleared ${Formatters.formatBytes(freed)} of local cache")
        }
    }

    fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    class Factory(
        private val tdLibManager: TdLibManager,
        private val uploadQueueManager: UploadQueueManager,
        private val database: TeleVaultDatabase,
        private val credentialStore: SecureCredentialStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VaultViewModel(tdLibManager, uploadQueueManager, database, credentialStore) as T
        }
    }
}
