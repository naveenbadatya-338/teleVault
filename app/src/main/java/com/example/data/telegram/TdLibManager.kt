package com.example.data.telegram

import android.content.Context
import android.util.Log
import com.example.data.local.DriveFolderEntity
import com.example.data.local.MediaItemEntity
import com.example.data.local.SecureCredentialStore
import com.example.data.local.TeleVaultDatabase
import com.example.data.model.AuthState
import com.example.data.model.DownloadProgressState
import com.example.data.model.TelegramUserProfile
import com.example.util.FileHelpers
import io.github.tdlibandroid.ktx.TdClient
import io.github.tdlibandroid.ktx.TdException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class TdLibManager(
    private val context: Context,
    private val credentialStore: SecureCredentialStore,
    private val database: TeleVaultDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tdlibDir: File
        get() = File(context.filesDir, "tdlib")

    @Volatile
    private var tdClient: TdClient? = null
    private var updatesJob: Job? = null
    private var errorsJob: Job? = null

    private val _authState = MutableStateFlow<AuthState>(AuthState.CheckingSession)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _currentUser = MutableStateFlow<TelegramUserProfile?>(null)
    val currentUser: StateFlow<TelegramUserProfile?> = _currentUser.asStateFlow()

    private val _fileUpdates = MutableSharedFlow<TdApi.File>(extraBufferCapacity = 128)
    val fileUpdates: SharedFlow<TdApi.File> = _fileUpdates.asSharedFlow()

    private val _messageSendSucceeded = MutableSharedFlow<TdApi.UpdateMessageSendSucceeded>(extraBufferCapacity = 32)
    val messageSendSucceeded: SharedFlow<TdApi.UpdateMessageSendSucceeded> = _messageSendSucceeded.asSharedFlow()

    private val _messageSendFailed = MutableSharedFlow<TdApi.UpdateMessageSendFailed>(extraBufferCapacity = 32)
    val messageSendFailed: SharedFlow<TdApi.UpdateMessageSendFailed> = _messageSendFailed.asSharedFlow()

    private val _downloadStates = MutableStateFlow<Map<Int, DownloadProgressState>>(emptyMap())
    val downloadStates: StateFlow<Map<Int, DownloadProgressState>> = _downloadStates.asStateFlow()

    private val _photosVaultChatId = MutableStateFlow(credentialStore.getPhotosVaultChatId())
    val photosVaultChatId: StateFlow<Long> = _photosVaultChatId.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val requestedThumbDownloads = ConcurrentHashMap.newKeySet<Int>()
    private var lastSubmittedPhone: String = ""

    /**
     * Checks Android Keystore encrypted storage on app launch and auto-starts TDLib if saved.
     */
    fun bootstrapSession() {
        val creds = credentialStore.getApiCredentials()
        if (creds == null) {
            _authState.value = AuthState.NeedsApiCredentials()
            return
        }
        startClient(creds.apiId, creds.apiHash)
    }

    /**
     * Saves API credentials securely in Keystore-backed storage and initializes TDLib.
     */
    fun submitApiCredentials(apiIdRaw: String, apiHashRaw: String) {
        val apiId = apiIdRaw.trim().toIntOrNull()
        val apiHash = apiHashRaw.trim()
        when {
            apiId == null || apiId <= 0 -> {
                _authState.value = AuthState.NeedsApiCredentials("Please enter a valid numeric API ID.")
                return
            }
            apiHash.length < 16 -> {
                _authState.value = AuthState.NeedsApiCredentials("Please enter a valid API Hash from my.telegram.org.")
                return
            }
        }
        credentialStore.saveApiCredentials(apiId, apiHash)
        startClient(apiId, apiHash)
    }

    fun resetApiCredentialsForEdit() {
        scope.launch {
            shutdownClientOnly()
            credentialStore.setSessionAuthenticated(false)
            _authState.value = AuthState.NeedsApiCredentials()
        }
    }

    private fun startClient(apiId: Int, apiHash: String) {
        _authState.value = AuthState.Connecting("Initializing Telegram client…")
        scope.launch {
            shutdownClientOnly()
            try {
                tdlibDir.mkdirs()
                val client = TdClient(
                    filesDir = tdlibDir.absolutePath,
                    verbosityLevel = 1,
                    apiId = apiId,
                    apiHash = apiHash
                )
                tdClient = client
                observeClient(client)
                client.init()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start TDLib client", t)
                _authState.value = AuthState.NeedsApiCredentials(
                    "Unable to initialize TDLib: ${t.message ?: "unknown error"}"
                )
            }
        }
    }

    private fun observeClient(client: TdClient) {
        updatesJob?.cancel()
        errorsJob?.cancel()

        updatesJob = scope.launch {
            client.updates.collect { update ->
                handleUpdate(update)
            }
        }
        errorsJob = scope.launch {
            client.errors.collect { err ->
                Log.w(TAG, "TDLib update error: ${err.message}")
            }
        }
    }

    private suspend fun handleUpdate(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> handleAuthState(update.authorizationState)
            is TdApi.UpdateFile -> {
                val file = update.file
                _fileUpdates.tryEmit(file)
                handleFileUpdated(file)
            }
            is TdApi.UpdateMessageSendSucceeded -> {
                _messageSendSucceeded.tryEmit(update)
                indexMessage(update.message)
                updateFolderItemCount(update.message.chatId)
            }
            is TdApi.UpdateMessageSendFailed -> {
                _messageSendFailed.tryEmit(update)
            }
            is TdApi.UpdateNewMessage -> {
                val msg = update.message
                val knownFolder = database.driveFolderDao().getFolderById(msg.chatId)
                if (knownFolder != null || msg.chatId == _photosVaultChatId.value) {
                    indexMessage(msg)
                    updateFolderItemCount(msg.chatId)
                }
            }
            is TdApi.UpdateDeleteMessages -> {
                if (!update.fromCache) {
                    database.mediaItemDao().deleteMessages(update.chatId, update.messageIds.toList())
                    updateFolderItemCount(update.chatId)
                }
            }
            else -> Unit
        }
    }

    private suspend fun handleAuthState(state: TdApi.AuthorizationState) {
        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                _authState.value = AuthState.Connecting("Setting up encrypted session…")
            }
            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                credentialStore.setSessionAuthenticated(false)
                _authState.value = AuthState.WaitingPhoneNumber()
            }
            is TdApi.AuthorizationStateWaitCode -> {
                _authState.value = AuthState.WaitingCode(phoneNumber = lastSubmittedPhone)
            }
            is TdApi.AuthorizationStateWaitPassword -> {
                _authState.value = AuthState.WaitingPassword(hint = state.passwordHint.orEmpty())
            }
            is TdApi.AuthorizationStateReady -> {
                credentialStore.setSessionAuthenticated(true)
                _authState.value = AuthState.Ready
                onAuthorizedReady()
            }
            is TdApi.AuthorizationStateLoggingOut -> {
                _authState.value = AuthState.LoggingOut
            }
            is TdApi.AuthorizationStateClosing -> {
                // Closing transition during sign-out or reset
            }
            is TdApi.AuthorizationStateClosed -> {
                if (_authState.value is AuthState.LoggingOut) {
                    finishSignOutWipe()
                }
            }
            else -> Unit
        }
    }

    private fun onAuthorizedReady() {
        scope.launch {
            loadCurrentUser()
            syncVaultAndFolders()
        }
    }

    fun submitPhoneNumber(phone: String) {
        val cleaned = phone.trim()
        if (cleaned.length < 6) {
            _authState.value = AuthState.WaitingPhoneNumber(error = "Enter a valid phone number with country code.")
            return
        }
        lastSubmittedPhone = cleaned
        _authState.value = AuthState.WaitingPhoneNumber(isSubmitting = true)
        scope.launch {
            try {
                requireClient().send(TdApi.SetAuthenticationPhoneNumber(cleaned, null))
            } catch (e: TdException) {
                _authState.value = AuthState.WaitingPhoneNumber(error = friendlyError(e))
            } catch (t: Throwable) {
                _authState.value = AuthState.WaitingPhoneNumber(error = t.message ?: "Failed to send phone number.")
            }
        }
    }

    fun submitAuthCode(code: String) {
        val cleaned = code.trim()
        if (cleaned.isEmpty()) {
            _authState.value = AuthState.WaitingCode(phoneNumber = lastSubmittedPhone, error = "Enter the verification code.")
            return
        }
        _authState.value = AuthState.WaitingCode(phoneNumber = lastSubmittedPhone, isSubmitting = true)
        scope.launch {
            try {
                requireClient().send(TdApi.CheckAuthenticationCode(cleaned))
            } catch (e: TdException) {
                _authState.value = AuthState.WaitingCode(
                    phoneNumber = lastSubmittedPhone,
                    error = friendlyError(e)
                )
            } catch (t: Throwable) {
                _authState.value = AuthState.WaitingCode(
                    phoneNumber = lastSubmittedPhone,
                    error = t.message ?: "Invalid verification code."
                )
            }
        }
    }

    fun submitPassword(password: String) {
        val currentHint = (_authState.value as? AuthState.WaitingPassword)?.hint.orEmpty()
        if (password.isEmpty()) {
            _authState.value = AuthState.WaitingPassword(hint = currentHint, error = "Enter your 2FA password.")
            return
        }
        _authState.value = AuthState.WaitingPassword(hint = currentHint, isSubmitting = true)
        scope.launch {
            try {
                requireClient().send(TdApi.CheckAuthenticationPassword(password))
            } catch (e: TdException) {
                _authState.value = AuthState.WaitingPassword(
                    hint = currentHint,
                    error = friendlyError(e)
                )
            } catch (t: Throwable) {
                _authState.value = AuthState.WaitingPassword(
                    hint = currentHint,
                    error = t.message ?: "Incorrect 2FA password."
                )
            }
        }
    }

    suspend fun loadCurrentUser() {
        val client = tdClient ?: return
        runCatching {
            val user = client.send(TdApi.GetMe())
            val smallPhoto = user.profilePhoto?.small
            val localPath = smallPhoto?.local?.path?.takeIf { it.isNotBlank() && File(it).exists() }
            val username = user.usernames?.editableUsername
                ?.takeIf { it.isNotBlank() }
                ?: user.usernames?.activeUsernames?.firstOrNull().orEmpty()

            _currentUser.value = TelegramUserProfile(
                id = user.id,
                firstName = user.firstName.orEmpty(),
                lastName = user.lastName.orEmpty(),
                username = username,
                phoneNumber = user.phoneNumber.orEmpty(),
                profilePhotoPath = localPath,
                profilePhotoFileId = smallPhoto?.id ?: 0
            )
            if (smallPhoto != null && localPath == null) {
                requestFileDownload(smallPhoto.id, priority = 8)
            }
        }.onFailure {
            Log.w(TAG, "Failed to load current user: ${it.message}")
        }
    }

    /**
     * Discovers the private TeleVault Photos vault channel and all TeleVault Drive folder channels.
     * Creates the Photos vault automatically on first sign-in if not yet present.
     */
    suspend fun syncVaultAndFolders() {
        val client = tdClient ?: return
        _isSyncing.value = true
        try {
            val chatsResult = client.send(TdApi.GetChats(TdApi.ChatListMain(), 200))
            var foundPhotosVaultId = 0L
            val discoveredFolders = mutableListOf<DriveFolderEntity>()

            for (chatId in chatsResult.chatIds) {
                val chat = runCatching { client.send(TdApi.GetChat(chatId)) }.getOrNull() ?: continue
                val supergroupType = chat.type as? TdApi.ChatTypeSupergroup ?: continue
                if (!supergroupType.isChannel) continue

                val fullInfo = runCatching {
                    client.send(TdApi.GetSupergroupFullInfo(supergroupType.supergroupId))
                }.getOrNull()
                val description = fullInfo?.description.orEmpty()

                when {
                    description.contains(TAG_PHOTOS_VAULT) || chat.title == PHOTOS_VAULT_TITLE -> {
                        foundPhotosVaultId = chat.id
                        val existing = database.driveFolderDao().getFolderById(chat.id)
                        discoveredFolders += DriveFolderEntity(
                            chatId = chat.id,
                            title = chat.title,
                            description = description,
                            isPhotosVault = true,
                            itemCount = existing?.itemCount ?: 0,
                            lastSyncedAt = System.currentTimeMillis()
                        )
                    }
                    description.contains(TAG_DRIVE_FOLDER) -> {
                        val existing = database.driveFolderDao().getFolderById(chat.id)
                        discoveredFolders += DriveFolderEntity(
                            chatId = chat.id,
                            title = chat.title,
                            description = description,
                            isPhotosVault = false,
                            itemCount = existing?.itemCount ?: 0,
                            lastSyncedAt = System.currentTimeMillis()
                        )
                    }
                }
            }

            if (foundPhotosVaultId == 0L) {
                val created = client.send(
                    TdApi.CreateNewSupergroupChat(
                        PHOTOS_VAULT_TITLE,
                        false,
                        true,
                        TAG_PHOTOS_VAULT,
                        null,
                        0,
                        false
                    )
                )
                foundPhotosVaultId = created.id
                discoveredFolders += DriveFolderEntity(
                    chatId = created.id,
                    title = created.title,
                    description = TAG_PHOTOS_VAULT,
                    isPhotosVault = true,
                    itemCount = 0,
                    lastSyncedAt = System.currentTimeMillis()
                )
            }

            if (discoveredFolders.isNotEmpty()) {
                database.driveFolderDao().upsertAll(discoveredFolders)
            }

            credentialStore.savePhotosVaultChatId(foundPhotosVaultId)
            _photosVaultChatId.value = foundPhotosVaultId

            // Sync history for the Photos vault and Drive folders
            syncChatHistory(foundPhotosVaultId)
            discoveredFolders.filter { !it.isPhotosVault }.forEach { folder ->
                syncChatHistory(folder.chatId)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to sync vault & folders", t)
        } finally {
            _isSyncing.value = false
        }
    }

    suspend fun createDriveFolder(title: String): Result<DriveFolderEntity> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Folder name cannot be empty."))
        }
        return runCatching {
            val client = requireClient()
            val chat = client.send(
                TdApi.CreateNewSupergroupChat(
                    cleanTitle,
                    false,
                    true,
                    TAG_DRIVE_FOLDER,
                    null,
                    0,
                    false
                )
            )
            val entity = DriveFolderEntity(
                chatId = chat.id,
                title = chat.title,
                description = TAG_DRIVE_FOLDER,
                isPhotosVault = false,
                itemCount = 0,
                lastSyncedAt = System.currentTimeMillis()
            )
            database.driveFolderDao().upsert(entity)
            entity
        }
    }

    suspend fun syncChatHistory(chatId: Long, maxMessages: Int = 200) {
        if (chatId == 0L) return
        val client = tdClient ?: return
        try {
            var fromMessageId = 0L
            var totalFetched = 0
            val items = mutableListOf<MediaItemEntity>()

            while (totalFetched < maxMessages) {
                val batch = client.send(
                    TdApi.GetChatHistory(chatId, fromMessageId, 0, 50, false)
                )
                val messages = batch.messages
                if (messages.isNullOrEmpty()) break

                for (msg in messages) {
                    parseMediaItem(msg)?.let { items += it }
                }

                totalFetched += messages.size
                val lastId = messages.last().id
                if (lastId == fromMessageId) break
                fromMessageId = lastId
                if (messages.size < 50) break
            }

            if (items.isNotEmpty()) {
                // Preserve already-downloaded local paths if present
                val merged = items.map { incoming ->
                    val existing = database.mediaItemDao().getById(incoming.id)
                    val existingThumb = existing?.localThumbnailPath?.takeIf { File(it).exists() }
                    val existingFile = existing?.localFilePath?.takeIf { File(it).exists() }
                    val mergedItem = incoming.copy(
                        localThumbnailPath = incoming.localThumbnailPath ?: existingThumb,
                        localFilePath = incoming.localFilePath ?: existingFile
                    )
                    if (mergedItem.localThumbnailPath == null && mergedItem.thumbnailFileId > 0) {
                        requestThumbnailDownload(mergedItem.thumbnailFileId)
                    } else if (mergedItem.localThumbnailPath == null && mergedItem.isImage && mergedItem.fileSizeBytes in 1..(8L * 1024 * 1024)) {
                        requestThumbnailDownload(mergedItem.telegramFileId)
                    }
                    mergedItem
                }
                database.mediaItemDao().upsertAll(merged)
            }
            updateFolderItemCount(chatId)
        } catch (t: Throwable) {
            Log.w(TAG, "syncChatHistory failed for $chatId: ${t.message}")
        }
    }

    suspend fun sendFileMessage(
        chatId: Long,
        localFilePath: String,
        displayName: String,
        isImage: Boolean,
        isVideo: Boolean,
        width: Int,
        height: Int,
        durationSec: Int,
        asOriginalDocument: Boolean
    ): TdApi.Message {
        val client = requireClient()
        val inputFile = TdApi.InputFileLocal(localFilePath)
        val caption = TdApi.FormattedText(displayName, emptyArray())

        val content: TdApi.InputMessageContent = when {
            asOriginalDocument || (!isImage && !isVideo) -> {
                val inputDoc = TdApi.InputDocument(
                    inputFile,
                    null,
                    false
                )
                TdApi.InputMessageDocument(inputDoc, caption)
            }
            isVideo -> {
                val inputVideo = TdApi.InputVideo(
                    inputFile,
                    null,
                    null,
                    0,
                    IntArray(0),
                    durationSec,
                    width,
                    height,
                    true
                )
                TdApi.InputMessageVideo(inputVideo, caption, false, null, false)
            }
            else -> {
                val inputPhoto = TdApi.InputPhoto(
                    inputFile,
                    null,
                    null,
                    IntArray(0),
                    width,
                    height
                )
                TdApi.InputMessagePhoto(inputPhoto, caption, false, null, false)
            }
        }

        return client.send(
            TdApi.SendMessage(
                chatId,
                null,
                null,
                null,
                null,
                content
            )
        )
    }

    suspend fun renameMediaItem(item: MediaItemEntity, newName: String): Result<Unit> {
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) return Result.failure(IllegalArgumentException("Name cannot be empty."))
        return runCatching {
            val client = requireClient()
            val formatted = TdApi.FormattedText(cleaned, emptyArray())
            client.send(
                TdApi.EditMessageCaption(
                    item.chatId,
                    item.messageId,
                    null,
                    formatted,
                    false
                )
            )
            database.mediaItemDao().updateDisplayName(item.id, cleaned, cleaned)
        }
    }

    suspend fun deleteMediaItem(item: MediaItemEntity): Result<Unit> {
        return runCatching {
            val client = requireClient()
            client.send(
                TdApi.DeleteMessages(
                    item.chatId,
                    longArrayOf(item.messageId),
                    true
                )
            )
            database.mediaItemDao().deleteById(item.id)
            updateFolderItemCount(item.chatId)
        }
    }

    fun requestFileDownload(fileId: Int, priority: Int = 16) {
        if (fileId <= 0) return
        scope.launch {
            runCatching {
                val client = requireClient()
                val file = client.send(TdApi.DownloadFile(fileId, priority, 0L, 0L, false))
                handleFileUpdated(file)
            }.onFailure {
                Log.w(TAG, "Download request failed for file $fileId: ${it.message}")
            }
        }
    }

    fun requestThumbnailDownload(fileId: Int) {
        if (fileId <= 0) return
        if (!requestedThumbDownloads.add(fileId)) return
        requestFileDownload(fileId, priority = 4)
    }

    suspend fun ensureLocalFile(fileId: Int): String? {
        if (fileId <= 0) return null
        val client = tdClient ?: return null
        return runCatching {
            val file = client.send(TdApi.DownloadFile(fileId, 32, 0L, 0L, true))
            val path = file.local?.path?.takeIf { it.isNotBlank() && File(it).exists() }
            if (path != null) {
                database.mediaItemDao().updateLocalFilePath(fileId, path)
            }
            path
        }.getOrNull()
    }

    fun getLocalCacheSizeBytes(): Long {
        val tdFilesTemp = File(tdlibDir, "thumbnails")
        val coilCache = File(context.cacheDir, "image_cache")
        val sharedCache = File(context.cacheDir, "shared")
        val stagingCache = File(context.cacheDir, "upload_staging")
        return FileHelpers.calculateDirectorySizeBytes(tdFilesTemp) +
            FileHelpers.calculateDirectorySizeBytes(coilCache) +
            FileHelpers.calculateDirectorySizeBytes(sharedCache) +
            FileHelpers.calculateDirectorySizeBytes(stagingCache)
    }

    suspend fun clearThumbnailCache(): Long = withContext(Dispatchers.IO) {
        val before = getLocalCacheSizeBytes()
        FileHelpers.deleteDirectoryContents(File(tdlibDir, "thumbnails"))
        FileHelpers.deleteDirectoryContents(File(context.cacheDir, "image_cache"))
        FileHelpers.deleteDirectoryContents(File(context.cacheDir, "shared"))
        FileHelpers.deleteDirectoryContents(File(context.cacheDir, "upload_staging"))
        requestedThumbDownloads.clear()
        database.mediaItemDao().clearThumbnailPaths()
        before
    }

    /**
     * Full destructive sign-out: calls TDLib logOut, wipes encrypted API keys,
     * removes local Room cache and TDLib session files, and resets auth state.
     */
    fun signOut() {
        _authState.value = AuthState.LoggingOut
        scope.launch {
            runCatching {
                tdClient?.send(TdApi.LogOut())
            }.onFailure {
                Log.w(TAG, "TDLib logOut error (proceeding with local wipe): ${it.message}")
            }
            finishSignOutWipe()
        }
    }

    private suspend fun finishSignOutWipe() = withContext(Dispatchers.IO) {
        shutdownClientOnly()
        requestedThumbDownloads.clear()
        lastSubmittedPhone = ""
        _currentUser.value = null
        _downloadStates.value = emptyMap()
        _photosVaultChatId.value = 0L

        runCatching { database.mediaItemDao().clearAll() }
        runCatching { database.driveFolderDao().clearAll() }

        credentialStore.clearAll()

        runCatching { tdlibDir.deleteRecursively() }
        FileHelpers.deleteDirectoryContents(File(context.cacheDir, "image_cache"))
        FileHelpers.deleteDirectoryContents(File(context.cacheDir, "shared"))
        FileHelpers.deleteDirectoryContents(File(context.cacheDir, "upload_staging"))

        _authState.value = AuthState.NeedsApiCredentials()
    }

    private fun shutdownClientOnly() {
        updatesJob?.cancel()
        errorsJob?.cancel()
        updatesJob = null
        errorsJob = null
        runCatching { tdClient?.close() }
        tdClient = null
    }

    private suspend fun handleFileUpdated(file: TdApi.File) {
        val localPath = file.local?.path?.takeIf { it.isNotBlank() && File(it).exists() }
        val isComplete = file.local?.isDownloadingCompleted == true && localPath != null
        val total = if (file.expectedSize > 0) file.expectedSize else file.size
        val downloaded = file.local?.downloadedSize ?: 0L

        _downloadStates.update { current ->
            current + (file.id to DownloadProgressState(
                fileId = file.id,
                bytesDownloaded = downloaded,
                totalBytes = total,
                localPath = if (isComplete) localPath else current[file.id]?.localPath,
                isCompleted = isComplete
            ))
        }

        if (isComplete && localPath != null) {
            // Check if this is user's profile avatar
            val user = _currentUser.value
            if (user != null && user.profilePhotoFileId == file.id) {
                _currentUser.value = user.copy(profilePhotoPath = localPath)
            }
            // Update media items referencing this file as thumbnail or full file
            val related = database.mediaItemDao().findByFileId(file.id)
            for (item in related) {
                if (item.thumbnailFileId == file.id) {
                    database.mediaItemDao().updateLocalThumbnailPath(file.id, localPath)
                }
                if (item.telegramFileId == file.id) {
                    database.mediaItemDao().updateLocalFilePath(file.id, localPath)
                    if (item.isImage && item.thumbnailFileId == 0) {
                        database.mediaItemDao().updateLocalThumbnailPath(file.id, localPath)
                    }
                }
            }
        }
    }

    private suspend fun indexMessage(message: TdApi.Message) {
        val item = parseMediaItem(message) ?: return
        val existing = database.mediaItemDao().getById(item.id)
        val merged = item.copy(
            localThumbnailPath = item.localThumbnailPath ?: existing?.localThumbnailPath?.takeIf { File(it).exists() },
            localFilePath = item.localFilePath ?: existing?.localFilePath?.takeIf { File(it).exists() }
        )
        database.mediaItemDao().upsert(merged)
        if (merged.localThumbnailPath == null && merged.thumbnailFileId > 0) {
            requestThumbnailDownload(merged.thumbnailFileId)
        }
    }

    private suspend fun updateFolderItemCount(chatId: Long) {
        val count = database.mediaItemDao().countByChat(chatId)
        database.driveFolderDao().updateStats(chatId, count, System.currentTimeMillis())
    }

    private fun parseMediaItem(message: TdApi.Message): MediaItemEntity? {
        val chatId = message.chatId
        val msgId = message.id
        val epoch = message.date.toLong()

        return when (val content = message.content) {
            is TdApi.MessageDocument -> {
                val doc = content.document
                val caption = content.caption?.text.orEmpty().trim()
                val fileName = caption.ifBlank { doc.fileName.ifBlank { "document_$msgId" } }
                val mime = doc.mimeType.orEmpty().ifBlank { "application/octet-stream" }
                val isImg = FileHelpers.isImageMime(mime, fileName)
                val isVid = FileHelpers.isVideoMime(mime, fileName)
                val thumbFile = doc.thumbnail?.file
                val docFile = doc.document
                MediaItemEntity(
                    id = MediaItemEntity.buildId(chatId, msgId),
                    chatId = chatId,
                    messageId = msgId,
                    telegramFileId = docFile.id,
                    remoteUniqueId = docFile.remote?.uniqueId.orEmpty(),
                    displayName = fileName,
                    mimeType = mime,
                    fileSizeBytes = if (docFile.size > 0) docFile.size else docFile.expectedSize,
                    dateAddedEpochSec = epoch,
                    isVideo = isVid,
                    isImage = isImg,
                    width = doc.thumbnail?.width ?: 0,
                    height = doc.thumbnail?.height ?: 0,
                    isOriginalDocument = true,
                    thumbnailFileId = thumbFile?.id ?: 0,
                    localThumbnailPath = thumbFile?.local?.path?.takeIf { it.isNotBlank() && File(it).exists() },
                    localFilePath = docFile.local?.path?.takeIf { it.isNotBlank() && File(it).exists() },
                    caption = caption
                )
            }
            is TdApi.MessagePhoto -> {
                val sizes = content.photo.sizes
                val best = sizes.maxByOrNull { it.width * it.height } ?: return null
                val thumb = sizes.minByOrNull { kotlin.math.abs(it.width - 360) } ?: best
                val caption = content.caption?.text.orEmpty().trim()
                val fileName = caption.ifBlank { "IMG_$msgId.jpg" }
                MediaItemEntity(
                    id = MediaItemEntity.buildId(chatId, msgId),
                    chatId = chatId,
                    messageId = msgId,
                    telegramFileId = best.photo.id,
                    remoteUniqueId = best.photo.remote?.uniqueId.orEmpty(),
                    displayName = fileName,
                    mimeType = "image/jpeg",
                    fileSizeBytes = if (best.photo.size > 0) best.photo.size else best.photo.expectedSize,
                    dateAddedEpochSec = epoch,
                    isVideo = false,
                    isImage = true,
                    width = best.width,
                    height = best.height,
                    isOriginalDocument = false,
                    thumbnailFileId = thumb.photo.id,
                    localThumbnailPath = thumb.photo.local?.path?.takeIf { it.isNotBlank() && File(it).exists() },
                    localFilePath = best.photo.local?.path?.takeIf { it.isNotBlank() && File(it).exists() },
                    caption = caption
                )
            }
            is TdApi.MessageVideo -> {
                val video = content.video
                val caption = content.caption?.text.orEmpty().trim()
                val fileName = caption.ifBlank { video.fileName.ifBlank { "VID_$msgId.mp4" } }
                val mime = video.mimeType.orEmpty().ifBlank { "video/mp4" }
                val thumbFile = video.thumbnail?.file
                val vidFile = video.video
                MediaItemEntity(
                    id = MediaItemEntity.buildId(chatId, msgId),
                    chatId = chatId,
                    messageId = msgId,
                    telegramFileId = vidFile.id,
                    remoteUniqueId = vidFile.remote?.uniqueId.orEmpty(),
                    displayName = fileName,
                    mimeType = mime,
                    fileSizeBytes = if (vidFile.size > 0) vidFile.size else vidFile.expectedSize,
                    dateAddedEpochSec = epoch,
                    isVideo = true,
                    isImage = false,
                    durationSec = video.duration,
                    width = video.width,
                    height = video.height,
                    isOriginalDocument = false,
                    thumbnailFileId = thumbFile?.id ?: 0,
                    localThumbnailPath = thumbFile?.local?.path?.takeIf { it.isNotBlank() && File(it).exists() },
                    localFilePath = vidFile.local?.path?.takeIf { it.isNotBlank() && File(it).exists() },
                    caption = caption
                )
            }
            else -> null
        }
    }

    private fun requireClient(): TdClient =
        tdClient ?: error("Telegram client is not initialized.")

    private fun friendlyError(e: TdException): String {
        return when {
            e.isFloodWait -> "Too many attempts. Please wait ${e.floodWaitSeconds} seconds and try again."
            else -> e.message?.replaceFirstChar { it.uppercaseChar() } ?: "Telegram error (${e.code})."
        }
    }

    companion object {
        private const val TAG = "TdLibManager"
        const val PHOTOS_VAULT_TITLE = "TeleVault Photos"
        const val TAG_PHOTOS_VAULT = "televault:photos_vault"
        const val TAG_DRIVE_FOLDER = "televault:folder"
    }
}
