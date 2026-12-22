package com.example.data.model

import android.webkit.MimeTypeMap
import com.example.data.local.MediaItemEntity
import com.example.util.FileHelpers
import java.io.File
import java.util.Locale

data class SplitPartMeta(
    val groupId: String,
    val originalName: String,
    val originalMime: String,
    val partIndex: Int,
    val partCount: Int,
    val totalBytes: Long,
    val durationSec: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val isLegacyFilenameOnly: Boolean = false
) {
    companion object {
        private val TAG_REGEX = Regex("""\[tvpart\|([^\]]+)\]""")
        private val LEGACY_PART_REGEX = Regex("""^(.+)\.part(\d{2,4})$""", RegexOption.IGNORE_CASE)

        fun formatCaption(
            partDisplayName: String,
            groupId: String,
            originalName: String,
            originalMime: String,
            partIndex: Int,
            partCount: Int,
            totalBytes: Long,
            durationSec: Int,
            width: Int,
            height: Int
        ): String {
            val safeName = sanitizeValue(originalName)
            val safeMime = sanitizeValue(originalMime.ifBlank { "application/octet-stream" })
            return buildString {
                append(partDisplayName)
                append('\n')
                append("[tvpart|g=").append(groupId)
                append("|n=").append(safeName)
                append("|m=").append(safeMime)
                append("|p=").append(partIndex).append('/').append(partCount)
                append("|t=").append(totalBytes)
                if (durationSec > 0) append("|d=").append(durationSec)
                if (width > 0) append("|w=").append(width)
                if (height > 0) append("|h=").append(height)
                append(']')
            }
        }

        fun stripTagFromCaption(caption: String): String {
            return caption.replace(TAG_REGEX, "").trim()
        }

        fun parse(caption: String, fallbackFileName: String, chatId: Long = 0L): SplitPartMeta? {
            val match = TAG_REGEX.find(caption)
            if (match != null) {
                val fields = match.groupValues[1]
                    .split('|')
                    .mapNotNull { entry ->
                        val eq = entry.indexOf('=')
                        if (eq <= 0) null
                        else entry.substring(0, eq) to entry.substring(eq + 1)
                    }
                    .toMap()
                val groupId = fields["g"].orEmpty()
                val origName = fields["n"].orEmpty()
                val partPair = fields["p"]?.split('/')
                val pIdx = partPair?.getOrNull(0)?.toIntOrNull() ?: 0
                val pCnt = partPair?.getOrNull(1)?.toIntOrNull() ?: 0
                if (groupId.isNotBlank() && origName.isNotBlank() && pIdx > 0 && pCnt > 1) {
                    val mime = fields["m"]?.takeIf { it.isNotBlank() } ?: guessMime(origName)
                    return SplitPartMeta(
                        groupId = groupId,
                        originalName = origName,
                        originalMime = mime,
                        partIndex = pIdx,
                        partCount = pCnt,
                        totalBytes = fields["t"]?.toLongOrNull() ?: 0L,
                        durationSec = fields["d"]?.toIntOrNull() ?: 0,
                        width = fields["w"]?.toIntOrNull() ?: 0,
                        height = fields["h"]?.toIntOrNull() ?: 0,
                        isLegacyFilenameOnly = false
                    )
                }
            }

            // Fallback: automatically group legacy "<file>.part001" uploads lacking metadata tags
            val candidateName = stripTagFromCaption(caption).ifBlank { fallbackFileName }.trim()
            val legacy = LEGACY_PART_REGEX.matchEntire(candidateName) ?: return null
            val baseName = legacy.groupValues[1].trim()
            val partNum = legacy.groupValues[2].toIntOrNull() ?: return null
            if (baseName.isBlank() || partNum <= 0) return null

            return SplitPartMeta(
                groupId = "legacy_${chatId}_${baseName.lowercase(Locale.ROOT).hashCode()}",
                originalName = baseName,
                originalMime = guessMime(baseName),
                partIndex = partNum,
                partCount = 0, // Unknown until grouped
                totalBytes = 0L,
                isLegacyFilenameOnly = true
            )
        }

        private fun sanitizeValue(value: String): String {
            return value
                .replace("|", "_")
                .replace("[", "(")
                .replace("]", ")")
                .replace("\n", " ")
                .trim()
        }

        private fun guessMime(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: "application/octet-stream"
        }
    }
}

data class GroupedMediaResult(
    val displayItems: List<MediaItemEntity>,
    val partsByVirtualId: Map<String, List<MediaItemEntity>>
)

object SplitFileGrouper {
    const val VIRTUAL_ID_PREFIX = "split:"

    fun isVirtualSplitItem(item: MediaItemEntity): Boolean =
        item.id.startsWith(VIRTUAL_ID_PREFIX)

    fun extractMeta(item: MediaItemEntity): SplitPartMeta? =
        SplitPartMeta.parse(item.caption, item.displayName, item.chatId)

    fun groupItems(rawItems: List<MediaItemEntity>): GroupedMediaResult {
        if (rawItems.isEmpty()) return GroupedMediaResult(emptyList(), emptyMap())

        val groups = LinkedHashMap<String, MutableList<Pair<MediaItemEntity, SplitPartMeta>>>()
        val normalItems = mutableListOf<MediaItemEntity>()

        for (item in rawItems) {
            val meta = extractMeta(item)
            if (meta == null) {
                normalItems += item
            } else {
                val key = "${item.chatId}:${meta.groupId}"
                groups.getOrPut(key) { mutableListOf() }.add(item to meta)
            }
        }

        if (groups.isEmpty()) {
            return GroupedMediaResult(rawItems, emptyMap())
        }

        val partsMap = HashMap<String, List<MediaItemEntity>>()
        val virtualItems = mutableListOf<MediaItemEntity>()

        for ((groupKey, entries) in groups) {
            val sortedEntries = entries.sortedBy { it.second.partIndex }
            val parts = sortedEntries.map { it.first }
            val firstMeta = sortedEntries.first().second

            // Single legacy ".part001" with no sibling shouldn't be disguised as multi-part unless tagged
            if (firstMeta.isLegacyFilenameOnly && parts.size < 2) {
                normalItems += parts.first()
                continue
            }

            val virtualId = "$VIRTUAL_ID_PREFIX$groupKey"
            val totalBytes = maxOf(
                firstMeta.totalBytes,
                parts.sumOf { it.fileSizeBytes }
            )
            val duration = sortedEntries.firstNotNullOfOrNull { it.second.durationSec.takeIf { d -> d > 0 } } ?: 0
            val width = sortedEntries.firstNotNullOfOrNull { it.second.width.takeIf { w -> w > 0 } } ?: 0
            val height = sortedEntries.firstNotNullOfOrNull { it.second.height.takeIf { h -> h > 0 } } ?: 0
            val bestThumb = parts.firstNotNullOfOrNull { part ->
                part.localThumbnailPath?.takeIf { File(it).exists() }
            }
            val thumbFileId = parts.firstOrNull { it.thumbnailFileId > 0 }?.thumbnailFileId ?: 0
            val isVid = FileHelpers.isVideoMime(firstMeta.originalMime, firstMeta.originalName)
            val isImg = FileHelpers.isImageMime(firstMeta.originalMime, firstMeta.originalName)
            val anchor = parts.first()
            val newestEpoch = parts.maxOf { it.dateAddedEpochSec }

            val virtual = MediaItemEntity(
                id = virtualId,
                chatId = anchor.chatId,
                messageId = anchor.messageId,
                telegramFileId = anchor.telegramFileId,
                remoteUniqueId = anchor.remoteUniqueId,
                displayName = firstMeta.originalName,
                mimeType = firstMeta.originalMime,
                fileSizeBytes = totalBytes,
                dateAddedEpochSec = newestEpoch,
                isVideo = isVid,
                isImage = isImg,
                durationSec = duration,
                width = width,
                height = height,
                isOriginalDocument = true,
                thumbnailFileId = thumbFileId,
                localThumbnailPath = bestThumb,
                localFilePath = null, // Streamed/merged transparently on play, download, or share
                caption = anchor.caption,
                isFavorite = parts.any { it.isFavorite }
            )
            virtualItems += virtual
            partsMap[virtualId] = parts
        }

        val combined = (normalItems + virtualItems).sortedByDescending { it.dateAddedEpochSec }
        return GroupedMediaResult(combined, partsMap)
    }
}
