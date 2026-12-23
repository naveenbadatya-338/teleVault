package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.ForwardToInbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.model.DownloadProgressState
import com.example.data.telegram.TelegramSplitDataSource
import com.example.util.Formatters
import java.io.File

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    items: List<MediaItemEntity>,
    initialItem: MediaItemEntity,
    downloadStates: Map<Int, DownloadProgressState>,
    onRequestDownload: (Int) -> Unit,
    onDownloadItem: (MediaItemEntity) -> Unit,
    onShareItem: (MediaItemEntity) -> Unit,
    onToggleFavorite: (MediaItemEntity) -> Unit,
    onDeleteItem: (MediaItemEntity) -> Unit,
    onForwardToSaved: (MediaItemEntity) -> Unit = {},
    onUpdateCaption: (MediaItemEntity, String) -> Unit = { _, _ -> },
    resolveSplitParts: (MediaItemEntity) -> List<MediaItemEntity> = { listOf(it) },
    onReadFileRange: suspend (Int, Long, Int, () -> Boolean) -> ByteArray? = { _, _, _, _ -> null },
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val initialIndex = remember(initialItem.id) {
        items.indexOfFirst { it.id == initialItem.id }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { items.size.coerceAtLeast(1) })
    val currentItem = items.getOrNull(pagerState.currentPage) ?: initialItem
    val currentParts = remember(currentItem.id) { resolveSplitParts(currentItem) }

    var showInfoSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var slideshowPlaying by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    LaunchedEffect(slideshowPlaying, pagerState.currentPage, items.size) {
        if (slideshowPlaying && items.size > 1) {
            delay(3500L)
            val next = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(next)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val media = items.getOrNull(page) ?: return@HorizontalPager
            val parts = remember(media.id) { resolveSplitParts(media) }
            val isMultiPart = parts.size > 1
            val dlState = downloadStates[media.telegramFileId]
            val localPath = if (isMultiPart) null else {
                media.localFilePath?.takeIf { File(it).exists() }
                    ?: dlState?.localPath?.takeIf { File(it).exists() }
            }
            val thumbPath = media.localThumbnailPath?.takeIf { File(it).exists() }

            LaunchedEffect(media.telegramFileId, localPath, isMultiPart) {
                if (!isMultiPart && localPath == null && media.telegramFileId > 0) {
                    onRequestDownload(media.telegramFileId)
                }
            }

            if (media.isVideo) {
                VideoViewerPage(
                    mediaId = media.id,
                    displayName = media.displayName,
                    localVideoPath = localPath,
                    splitParts = if (isMultiPart) parts else emptyList(),
                    onReadFileRange = onReadFileRange,
                    thumbnailPath = thumbPath,
                    downloadState = dlState,
                    isActive = page == pagerState.currentPage,
                    playbackSpeed = playbackSpeed
                )
            } else {
                ZoomableImagePage(
                    displayName = media.displayName,
                    fullPath = localPath,
                    thumbPath = thumbPath,
                    downloadState = dlState
                )
            }
        }

        // Top Bar
        Surface(
            color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("viewer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Close viewer",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentItem.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = Formatters.formatFullDateTime(currentItem.dateAddedEpochSec),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                }
                if (currentItem.isVideo) {
                    val pipContext = LocalContext.current
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        IconButton(onClick = {
                            val activity = pipContext as? Activity ?: return@IconButton
                            val params = PictureInPictureParams.Builder()
                                .setAspectRatio(Rational(16, 9))
                                .build()
                            runCatching { activity.enterPictureInPictureMode(params) }
                        }) {
                            Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture-in-Picture", tint = Color.White)
                        }
                    }
                    Box {
                        IconButton(onClick = { showSpeedMenu = true }) {
                            Icon(Icons.Rounded.Speed, contentDescription = "Playback speed", tint = Color.White)
                        }
                        DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                                DropdownMenuItem(
                                    text = { Text("${speed}x${if (playbackSpeed == speed) " ✓" else ""}") },
                                    onClick = {
                                        playbackSpeed = speed
                                        showSpeedMenu = false
                                    }
                                )
                            }
                        }
                    }
                } else if (items.size > 1) {
                    IconButton(onClick = { slideshowPlaying = !slideshowPlaying }) {
                        Icon(
                            imageVector = if (slideshowPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (slideshowPlaying) "Pause slideshow" else "Start slideshow",
                            tint = if (slideshowPlaying) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                }
                IconButton(
                    onClick = { onToggleFavorite(currentItem) },
                    modifier = Modifier.testTag("viewer_favorite_button")
                ) {
                    Icon(
                        imageVector = if (currentItem.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = if (currentItem.isFavorite) "Remove from favorites" else "Add to favorites",
                        tint = if (currentItem.isFavorite) MaterialTheme.colorScheme.error else Color.White
                    )
                }
                IconButton(
                    onClick = { showInfoSheet = true },
                    modifier = Modifier.testTag("viewer_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "File details",
                        tint = Color.White
                    )
                }
            }
        }

        // Bottom Action Bar
        Surface(
            color = Color.Black.copy(alpha = 0.52f),
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerActionButton(
                    icon = Icons.Rounded.Share,
                    label = stringResource(R.string.share),
                    onClick = { onShareItem(currentItem) },
                    testTag = "viewer_share_button"
                )
                ViewerActionButton(
                    icon = Icons.Rounded.ForwardToInbox,
                    label = "Saved",
                    onClick = { onForwardToSaved(currentItem) },
                    testTag = "viewer_forward_button"
                )
                ViewerActionButton(
                    icon = Icons.Rounded.Download,
                    label = stringResource(R.string.download),
                    onClick = { onDownloadItem(currentItem) },
                    testTag = "viewer_download_button"
                )
                ViewerActionButton(
                    icon = Icons.Rounded.Delete,
                    label = stringResource(R.string.delete),
                    onClick = { showDeleteConfirm = true },
                    testTag = "viewer_delete_button"
                )
            }
        }
    }

    if (showInfoSheet) {
        var captionDraft by remember(currentItem.id) { mutableStateOf(currentItem.caption) }
        val exifInfo = remember(currentItem.localFilePath) {
            val path = currentItem.localFilePath?.takeIf { File(it).exists() }
            if (path != null && currentItem.isImage) {
                runCatching {
                    val exif = android.media.ExifInterface(path)
                    buildList {
                        exif.getAttribute(android.media.ExifInterface.TAG_MAKE)?.let { make ->
                            val model = exif.getAttribute(android.media.ExifInterface.TAG_MODEL).orEmpty()
                            add("Camera" to "$make $model".trim())
                        }
                        exif.getAttribute(android.media.ExifInterface.TAG_F_NUMBER)?.let { add("Aperture" to "f/$it") }
                        exif.getAttribute(android.media.ExifInterface.TAG_EXPOSURE_TIME)?.let { add("Exposure" to "${it}s") }
                        exif.getAttribute(android.media.ExifInterface.TAG_ISO_SPEED_RATINGS)?.let { add("ISO" to it) }
                        val latLong = FloatArray(2)
                        if (exif.getLatLong(latLong)) {
                            add("GPS" to String.format(java.util.Locale.US, "%.5f, %.5f", latLong[0], latLong[1]))
                        }
                    }
                }.getOrDefault(emptyList())
            } else emptyList()
        }
        ModalBottomSheet(onDismissRequest = { showInfoSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "File details",
                    style = MaterialTheme.typography.titleLarge
                )
                InfoRow("Name", currentItem.displayName)
                InfoRow("Size", Formatters.formatBytes(currentItem.fileSizeBytes))
                InfoRow("Type", currentItem.mimeType)
                if (currentItem.width > 0 && currentItem.height > 0) {
                    InfoRow("Dimensions", "${currentItem.width} × ${currentItem.height}")
                }
                if (currentItem.isVideo && currentItem.durationSec > 0) {
                    InfoRow("Duration", Formatters.formatDuration(currentItem.durationSec))
                }
                InfoRow("Uploaded", Formatters.formatFullDateTime(currentItem.dateAddedEpochSec))
                InfoRow(
                    "Storage mode",
                    when {
                        currentItem.isEncrypted -> "End-to-end encrypted (.tvenc)"
                        currentParts.size > 1 -> "Seamless multi-part stream (${currentParts.size} Telegram parts)"
                        currentItem.isOriginalDocument -> "Original uncompressed Document"
                        else -> "Standard Telegram media"
                    }
                )
                exifInfo.forEach { (k, v) -> InfoRow(k, v) }
                OutlinedTextField(
                    value = captionDraft,
                    onValueChange = { captionDraft = it },
                    label = { Text("Caption / Search tag") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3
                )
                Button(
                    onClick = {
                        onUpdateCaption(currentItem, captionDraft)
                        showInfoSheet = false
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Save caption")
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete item?") },
            text = { Text("Delete \"${currentItem.displayName}\" from your private Telegram channel?") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteItem(currentItem)
                        if (items.size <= 1) onClose()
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
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun ZoomableImagePage(
    displayName: String,
    fullPath: String?,
    thumbPath: String?,
    downloadState: DownloadProgressState?
) {
    var scale by remember(displayName, fullPath) { mutableFloatStateOf(1f) }
    var offsetX by remember(displayName, fullPath) { mutableFloatStateOf(0f) }
    var offsetY by remember(displayName, fullPath) { mutableFloatStateOf(0f) }

    val modelPath = fullPath ?: thumbPath

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(displayName, fullPath) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.01f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            scale = 2.5f
                        }
                    }
                )
            }
            .pointerInput(displayName, fullPath) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val isZoomed = scale > 1.01f

                        if (pointerCount >= 2 || isZoomed) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()

                            if (pointerCount >= 2 || zoomChange != 1f) {
                                val newScale = (scale * zoomChange).coerceIn(1f, 4f)
                                scale = newScale
                                if (newScale <= 1.01f) {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    val maxX = (size.width * (newScale - 1f)) / 2f
                                    val maxY = (size.height * (newScale - 1f)) / 2f
                                    offsetX = (offsetX + panChange.x).coerceIn(-maxX, maxX)
                                    offsetY = (offsetY + panChange.y).coerceIn(-maxY, maxY)
                                }
                                event.changes.forEach { if (it.pressed) it.consume() }
                            } else if (isZoomed) {
                                val maxX = (size.width * (scale - 1f)) / 2f
                                val maxY = (size.height * (scale - 1f)) / 2f
                                val nextX = offsetX + panChange.x
                                val nextY = offsetY + panChange.y
                                val atHorizontalEdge = (nextX <= -maxX && panChange.x < 0f) ||
                                    (nextX >= maxX && panChange.x > 0f)
                                offsetX = nextX.coerceIn(-maxX, maxX)
                                offsetY = nextY.coerceIn(-maxY, maxY)
                                // Allow pager swipe when panning hits horizontal edge
                                if (!atHorizontalEdge) {
                                    event.changes.forEach { if (it.pressed) it.consume() }
                                }
                            }
                        }
                        // When scale == 1f and single finger, DO NOT consume so HorizontalPager swipes cleanly!
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (modelPath != null) {
            AsyncImage(
                model = File(modelPath),
                contentDescription = displayName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )
        }
        if (fullPath == null) {
            Surface(
                color = Color.Black.copy(alpha = 0.55f),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    val pct = ((downloadState?.progress ?: 0f) * 100).toInt()
                    Text(
                        text = if (pct > 0) "Loading original… $pct%" else "Loading original…",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoViewerPage(
    mediaId: String,
    displayName: String,
    localVideoPath: String?,
    splitParts: List<MediaItemEntity>,
    onReadFileRange: suspend (Int, Long, Int, () -> Boolean) -> ByteArray?,
    thumbnailPath: String?,
    downloadState: DownloadProgressState?,
    isActive: Boolean,
    playbackSpeed: Float = 1f
) {
    val context = LocalContext.current
    val isStreamingSplit = splitParts.size > 1

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val activePlayerRef = remember { mutableStateOf<ExoPlayer?>(null) }
        val gestureFeedback = remember { mutableStateOf<String?>(null) }
        val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
        val activity = context as? Activity

        LaunchedEffect(gestureFeedback.value) {
            if (gestureFeedback.value != null) {
                delay(900L)
                gestureFeedback.value = null
            }
        }

        if (isStreamingSplit) {
            val partFileIds = remember(mediaId, splitParts) { splitParts.map { it.telegramFileId } }
            val exoPlayer = remember(mediaId, partFileIds) {
                val (sources, totalSize) = TelegramSplitDataSource.buildParts(splitParts)
                val factory = TelegramSplitDataSource.Factory(
                    parts = sources,
                    totalSize = totalSize,
                    readRange = onReadFileRange
                )
                val virtualUri = Uri.parse("televault://split/$mediaId/${Uri.encode(displayName)}")
                val mediaSource = ProgressiveMediaSource.Factory(factory)
                    .createMediaSource(MediaItem.fromUri(virtualUri))
                ExoPlayer.Builder(context).build().apply {
                    setMediaSource(mediaSource)
                    prepare()
                    playWhenReady = isActive
                }
            }
            activePlayerRef.value = exoPlayer
            LaunchedEffect(isActive) {
                exoPlayer.playWhenReady = isActive
            }
            LaunchedEffect(playbackSpeed) {
                exoPlayer.setPlaybackSpeed(playbackSpeed)
            }
            DisposableEffect(exoPlayer) {
                onDispose { exoPlayer.release() }
            }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                color = Color.Black.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 16.dp, bottom = 92.dp)
            ) {
                Text(
                    text = "Streaming ${splitParts.size} parts seamlessly",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        } else if (localVideoPath != null) {
            val exoPlayer = remember(localVideoPath) {
                ExoPlayer.Builder(context).build().apply {
                    setMediaItem(MediaItem.fromUri(Uri.fromFile(File(localVideoPath))))
                    prepare()
                    playWhenReady = isActive
                }
            }
            activePlayerRef.value = exoPlayer
            LaunchedEffect(isActive) {
                exoPlayer.playWhenReady = isActive
            }
            LaunchedEffect(playbackSpeed) {
                exoPlayer.setPlaybackSpeed(playbackSpeed)
            }
            DisposableEffect(exoPlayer) {
                onDispose { exoPlayer.release() }
            }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = true
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            if (thumbnailPath != null) {
                AsyncImage(
                    model = File(thumbnailPath),
                    contentDescription = "Video thumbnail",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(28.dp))
                    val pct = ((downloadState?.progress ?: 0f) * 100).toInt()
                    Text(
                        text = if (pct > 0) "Downloading video… $pct%" else "Preparing video from Telegram…",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }

        // Gesture overlay: double-tap left/right for ±10s seek, vertical swipe on left=brightness / right=volume
        if (activePlayerRef.value != null) {
            Row(modifier = Modifier.fillMaxSize().padding(vertical = 96.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                val p = activePlayerRef.value ?: return@detectTapGestures
                                p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L))
                                gestureFeedback.value = "⏪ -10s"
                            })
                        }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { _, dragAmount ->
                                val w = activity?.window ?: return@detectVerticalDragGestures
                                val attrs = w.attributes
                                val cur = if (attrs.screenBrightness < 0f) 0.5f else attrs.screenBrightness
                                val next = (cur - dragAmount / 600f).coerceIn(0.05f, 1f)
                                attrs.screenBrightness = next
                                w.attributes = attrs
                                gestureFeedback.value = "Brightness ${(next * 100).toInt()}%"
                            }
                        }
                )
                Box(modifier = Modifier.weight(1f).fillMaxSize())
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                val p = activePlayerRef.value ?: return@detectTapGestures
                                val dur = p.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                p.seekTo((p.currentPosition + 10_000L).coerceAtMost(dur))
                                gestureFeedback.value = "⏩ +10s"
                            })
                        }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { _, dragAmount ->
                                val am = audioManager ?: return@detectVerticalDragGestures
                                val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                                val delta = if (dragAmount < -18f) 1 else if (dragAmount > 18f) -1 else 0
                                if (delta != 0) {
                                    val next = (cur + delta).coerceIn(0, maxVol)
                                    am.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                                    gestureFeedback.value = "Volume ${(next * 100) / maxVol}%"
                                }
                            }
                        }
                )
            }
        }

        gestureFeedback.value?.let { badge ->
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    text = badge,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun ViewerActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.testTag(testTag)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.size(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
