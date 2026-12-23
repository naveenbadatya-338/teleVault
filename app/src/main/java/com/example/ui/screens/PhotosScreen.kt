package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.ui.viewmodel.PhotoDateGroup
import com.example.ui.viewmodel.PhotoFilter
import com.example.util.Formatters
import java.io.File

@Composable
fun PhotosScreen(
    photoGroups: List<PhotoDateGroup>,
    allPhotoItems: List<MediaItemEntity>,
    searchQuery: String,
    activeFilter: PhotoFilter,
    isSyncing: Boolean,
    onSearchChange: (String) -> Unit,
    onFilterChange: (PhotoFilter) -> Unit,
    onRefresh: () -> Unit,
    onRequestThumbnail: (MediaItemEntity) -> Unit,
    onOpenMedia: (MediaItemEntity) -> Unit,
    onBatchFavorite: (List<MediaItemEntity>, Boolean) -> Unit,
    onBatchShare: (List<MediaItemEntity>) -> Unit,
    onBatchMove: (List<MediaItemEntity>) -> Unit,
    onBatchDelete: (List<MediaItemEntity>) -> Unit,
    gridColumns: Int = 3,
    onGridColumnsChange: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var currentColumns by remember(gridColumns) { androidx.compose.runtime.mutableIntStateOf(gridColumns.coerceIn(2, 6)) }
    var pinchZoomAccum by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }
    val inSelectionMode = selectedIds.isNotEmpty()

    if (inSelectionMode) {
        BackHandler { selectedIds = emptySet() }
    }

    val visibleItems = remember(photoGroups) { photoGroups.flatMap { it.items } }
    val selectedItems = remember(visibleItems, selectedIds) {
        visibleItems.filter { it.id in selectedIds }
    }

    LaunchedEffect(visibleItems) {
        val valid = visibleItems.map { it.id }.toSet()
        if (selectedIds.any { it !in valid }) {
            selectedIds = selectedIds.intersect(valid)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (inSelectionMode) {
            // Multi-select contextual top action bar
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { selectedIds = emptySet() },
                        modifier = Modifier.testTag("selection_clear_button")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
                    }
                    Text(
                        text = "${selectedItems.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            selectedIds = if (selectedIds.size == visibleItems.size) {
                                emptySet()
                            } else {
                                visibleItems.map { it.id }.toSet()
                            }
                        },
                        modifier = Modifier.testTag("selection_select_all_button")
                    ) {
                        Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                    }
                    val allFav = selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite }
                    IconButton(
                        onClick = {
                            onBatchFavorite(selectedItems, !allFav)
                            selectedIds = emptySet()
                        },
                        modifier = Modifier.testTag("selection_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (allFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Toggle favorite",
                            tint = if (allFav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = {
                            onBatchShare(selectedItems)
                            selectedIds = emptySet()
                        },
                        modifier = Modifier.testTag("selection_share_button")
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share selected")
                    }
                    IconButton(
                        onClick = {
                            onBatchMove(selectedItems)
                            selectedIds = emptySet()
                        },
                        modifier = Modifier.testTag("selection_move_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, contentDescription = "Move to Drive folder")
                    }
                    IconButton(
                        onClick = { showBatchDeleteConfirm = true },
                        modifier = Modifier.testTag("selection_delete_button")
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete selected",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        } else {
            // Standard header with title + sync
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${allPhotoItems.size} item${if (allPhotoItems.size == 1) "" else "s"} in Photos Vault",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    enabled = !isSyncing,
                    modifier = Modifier.testTag("refresh_photos_button")
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Sync Photos Vault"
                        )
                    }
                }
            }

            // Compact pill search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text(stringResource(R.string.search_photos_hint)) },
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
                    .testTag("photos_search_input")
            )

            // Filter Chips (All / Photos / Videos / Favorites)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PhotoFilter.entries.forEach { filter ->
                    val selected = activeFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { onFilterChange(filter) },
                        label = { Text(filter.label) },
                        leadingIcon = if (filter == PhotoFilter.FAVORITES) {
                            {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier.testTag("photo_filter_${filter.name.lowercase()}")
                    )
                }
            }
        }

        if (photoGroups.isEmpty()) {
            PhotosEmptyState(
                isSearching = searchQuery.isNotBlank() || activeFilter != PhotoFilter.ALL,
                activeFilter = activeFilter,
                isSyncing = isSyncing
            )
        } else {
            val listState = rememberLazyListState()
            val coroutineScope = rememberCoroutineScope()

            // Quick-jump date scrubber chips for large timelines
            if (photoGroups.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    photoGroups.forEachIndexed { idx, group ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = {
                                coroutineScope.launch { listState.animateScrollToItem(idx) }
                            }
                        ) {
                            Text(
                                text = group.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Ahead-of-viewport thumbnail prefetching
            LaunchedEffect(listState.firstVisibleItemIndex, photoGroups) {
                val upcoming = photoGroups
                    .drop(listState.firstVisibleItemIndex)
                    .take(3)
                    .flatMap { it.items }
                    .filter { it.localThumbnailPath == null || !File(it.localThumbnailPath).exists() }
                    .take(18)
                upcoming.forEach { onRequestThumbnail(it) }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentColumns) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            pinchZoomAccum = 1f
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        pinchZoomAccum *= zoom
                                        if (pinchZoomAccum > 1.24f && currentColumns > 2) {
                                            currentColumns -= 1
                                            onGridColumnsChange(currentColumns)
                                            pinchZoomAccum = 1f
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        } else if (pinchZoomAccum < 0.80f && currentColumns < 6) {
                                            currentColumns += 1
                                            onGridColumnsChange(currentColumns)
                                            pinchZoomAccum = 1f
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        event.changes.forEach { if (it.pressed) it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
            ) {
                val columns = currentColumns.coerceIn(2, 6)
                val compactMode = columns >= 5

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = if (compactMode) 4.dp else 12.dp, end = if (compactMode) 4.dp else 12.dp, top = 4.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(if (compactMode) 8.dp else 16.dp)
                ) {
                    items(photoGroups, key = { it.label }) { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(if (compactMode) 2.dp else 6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (inSelectionMode) {
                                        val groupIds = group.items.map { it.id }.toSet()
                                        val allGroupSelected = groupIds.isNotEmpty() && groupIds.all { it in selectedIds }
                                        IconButton(
                                            onClick = {
                                                selectedIds = if (allGroupSelected) selectedIds - groupIds else selectedIds + groupIds
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (allGroupSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                contentDescription = "Select date group",
                                                tint = if (allGroupSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        text = group.label,
                                        style = if (compactMode) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                                Text(
                                    text = "${group.items.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            val rows = group.items.chunked(columns)
                            val spacing = if (compactMode) 2.dp else 4.dp
                            Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                                rows.forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(spacing)
                                    ) {
                                        rowItems.forEach { item ->
                                            val isSelected = item.id in selectedIds
                                            PhotoGridTile(
                                                item = item,
                                                inSelectionMode = inSelectionMode,
                                                isSelected = isSelected,
                                                compactMode = compactMode,
                                                onRequestThumbnail = onRequestThumbnail,
                                                onClick = {
                                                    if (inSelectionMode) {
                                                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                                    } else {
                                                        onOpenMedia(item)
                                                    }
                                                },
                                                onLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        repeat(columns - rowItems.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBatchDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Delete ${selectedItems.size} item(s)?") },
            text = { Text("These items will be permanently removed from your private Telegram Photos Vault.") },
            confirmButton = {
                Button(
                    onClick = {
                        showBatchDeleteConfirm = false
                        val toDelete = selectedItems
                        selectedIds = emptySet()
                        onBatchDelete(toDelete)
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
                TextButton(onClick = { showBatchDeleteConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoGridTile(
    item: MediaItemEntity,
    inSelectionMode: Boolean,
    isSelected: Boolean,
    compactMode: Boolean = false,
    onRequestThumbnail: (MediaItemEntity) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbPath = item.localThumbnailPath?.takeIf { File(it).exists() }
        ?: item.localFilePath?.takeIf { item.isImage && File(it).exists() }

    LaunchedEffect(item.id, thumbPath, item.localFilePath) {
        if (thumbPath == null) {
            onRequestThumbnail(item)
        }
    }

    val corner = if (isSelected) 14.dp else if (compactMode) 3.dp else 10.dp
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(corner))
            .then(
                if (isSelected) {
                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(corner))
                } else Modifier
            )
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("photo_tile_${item.messageId}")
    ) {
        if (thumbPath != null) {
            AsyncImage(
                model = File(thumbPath),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val shimmer = rememberInfiniteTransition(label = "shimmer")
            val alpha by shimmer.animateFloat(
                initialValue = 0.25f,
                targetValue = 0.55f,
                animationSpec = infiniteRepeatable(
                    animation = tween(850, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "shimmerAlpha"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = alpha)),
                contentAlignment = Alignment.Center
            ) {
                if (!compactMode) {
                    Icon(
                        imageVector = if (item.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Image,
                        contentDescription = item.displayName,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        if (isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
            )
        }

        if (inSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else Color.Black.copy(alpha = 0.45f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Subtle scrim for readable badges
        if (item.isVideo || item.isOriginalDocument || item.isFavorite) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f))
                        )
                    )
            )
        }

        if (item.isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Video",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
                if (item.durationSec > 0) {
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = Formatters.formatDuration(item.durationSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        if (item.isFavorite) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = "Favorite",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(15.dp)
            )
        }

        if (item.isOriginalDocument) {
            Surface(
                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.88f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "ORIG",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotosEmptyState(
    isSearching: Boolean,
    activeFilter: PhotoFilter,
    isSyncing: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_empty_photos),
            contentDescription = "Empty Photos Vault illustration",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = when {
                isSyncing -> "Syncing your Photos Vault…"
                activeFilter == PhotoFilter.FAVORITES -> "No favorites yet"
                isSearching -> "No matching items"
                else -> stringResource(R.string.photos_empty_title)
            },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = when {
                isSyncing -> "Checking your private Telegram channel for backed-up media."
                activeFilter == PhotoFilter.FAVORITES -> "Tap the heart icon while viewing or selecting photos to pin them here."
                isSearching -> "Try a different filter or search keyword."
                else -> stringResource(R.string.photos_empty_body)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
