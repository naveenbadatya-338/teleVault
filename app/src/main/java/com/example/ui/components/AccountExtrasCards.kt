package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhonelinkLock
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ThemeMode
import com.example.data.model.StorageStats
import com.example.data.model.UpdateInfo
import com.example.data.model.VaultBackupStats
import com.example.util.Formatters

@Composable
fun AppearanceSettingsCard(
    themeMode: ThemeMode,
    dynamicColorEnabled: Boolean,
    onThemeModeChange: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = themeMode == mode,
                        onClick = { onThemeModeChange(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onToggleDynamicColor(!dynamicColorEnabled) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Material You colors", style = MaterialTheme.typography.bodyMedium)
                    Text("Match wallpaper palette on Android 12+", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = dynamicColorEnabled, onCheckedChange = onToggleDynamicColor)
            }
        }
    }
}

@Composable
fun SecurityExtrasCard(
    autoLockTimeoutSec: Int,
    flagSecureEnabled: Boolean,
    e2eeEnabled: Boolean,
    hasE2eePassphrase: Boolean,
    onAutoLockTimeoutChange: (Int) -> Unit,
    onToggleFlagSecure: (Boolean) -> Unit,
    onToggleE2ee: (Boolean) -> Unit,
    onSaveE2eePassphrase: (String) -> Unit,
    onClearE2eePassphrase: () -> Unit
) {
    var showPassphraseDialog by remember { mutableStateOf(false) }
    val timeouts = listOf(0 to "Instant", 5 to "5s", 30 to "30s", 60 to "1m", 300 to "5m")

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.PhonelinkLock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Privacy & Encryption", style = MaterialTheme.typography.titleMedium)
            }
            Text("Auto-lock timeout", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                timeouts.forEach { (sec, label) ->
                    FilterChip(
                        selected = autoLockTimeoutSec == sec,
                        onClick = { onAutoLockTimeoutChange(sec) },
                        label = { Text(label) }
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onToggleFlagSecure(!flagSecureEnabled) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Block screenshots", style = MaterialTheme.typography.bodyMedium)
                    Text("Hides app preview in Recents (FLAG_SECURE)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = flagSecureEnabled, onCheckedChange = onToggleFlagSecure)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    if (hasE2eePassphrase) onToggleE2ee(!e2eeEnabled)
                    else showPassphraseDialog = true
                },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.EnhancedEncryption, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Client-side E2EE (AES-256)", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        when {
                            e2eeEnabled && hasE2eePassphrase -> "New uploads encrypted as .tvenc before Telegram"
                            hasE2eePassphrase -> "Paused — tap to re-enable"
                            else -> "Optional passphrase encryption for new uploads"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = e2eeEnabled && hasE2eePassphrase,
                    onCheckedChange = { enable ->
                        if (enable && !hasE2eePassphrase) showPassphraseDialog = true
                        else onToggleE2ee(enable)
                    }
                )
            }
            if (hasE2eePassphrase) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showPassphraseDialog = true }) { Text("Change passphrase") }
                    TextButton(onClick = onClearE2eePassphrase) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }

    if (showPassphraseDialog) {
        var draft by remember { mutableStateOf("") }
        var confirm by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showPassphraseDialog = false },
            icon = { Icon(Icons.Rounded.EnhancedEncryption, contentDescription = null) },
            title = { Text("Set E2EE passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Files uploaded while E2EE is ON are encrypted locally with AES-256-GCM. If you forget this passphrase, encrypted files cannot be recovered.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it; error = null },
                        label = { Text("Passphrase (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it; error = null },
                        label = { Text("Confirm passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (error != null) Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = {
                    when {
                        draft.length < 6 -> error = "Use at least 6 characters."
                        draft != confirm -> error = "Passphrases do not match."
                        else -> {
                            showPassphraseDialog = false
                            onSaveE2eePassphrase(draft)
                        }
                    }
                }) { Text("Enable E2EE") }
            },
            dismissButton = { TextButton(onClick = { showPassphraseDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CameraRollBackupCard(
    enabled: Boolean,
    wifiOnly: Boolean,
    chargingOnly: Boolean,
    isScanning: Boolean,
    stats: VaultBackupStats?,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onToggleChargingOnly: (Boolean) -> Unit,
    onScanNow: () -> Unit,
    onBackupPending: () -> Unit,
    onFreeUpSpace: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Camera-Roll Auto Backup", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = onToggleEnabled)
            }
            Text("Periodically scans device photos/videos in background via JobScheduler.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = wifiOnly, onClick = { onToggleWifiOnly(!wifiOnly) }, label = { Text("Wi-Fi only") })
                FilterChip(selected = chargingOnly, onClick = { onToggleChargingOnly(!chargingOnly) }, label = { Text("Charging only") })
            }
            if (stats != null) {
                Text(
                    "Scanned ${stats.deviceTotalCount} • ${stats.alreadyBackedUpCount} backed up • ${stats.pendingCount} pending",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onScanNow, enabled = !isScanning, modifier = Modifier.weight(1f)) {
                    if (isScanning) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Text("Scan")
                }
                Button(
                    onClick = onBackupPending,
                    enabled = (stats?.pendingCount ?: 0) > 0,
                    modifier = Modifier.weight(1f)
                ) { Text("Backup now") }
            }
            if ((stats?.alreadyBackedUpCount ?: 0) > 0) {
                TextButton(onClick = onFreeUpSpace, modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Free up space (${stats?.alreadyBackedUpCount})")
                }
            }
        }
    }
}

@Composable
fun TransferAndCacheCard(
    wifiOnlyUploads: Boolean,
    cacheLimitMb: Int,
    onToggleWifiOnlyUploads: (Boolean) -> Unit,
    onCacheLimitChange: (Int) -> Unit
) {
    val limits = listOf(0 to "Unlimited", 250 to "250 MB", 500 to "500 MB", 1024 to "1 GB", 2048 to "2 GB", 5120 to "5 GB")
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onToggleWifiOnlyUploads(!wifiOnlyUploads) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wi-Fi only uploads", style = MaterialTheme.typography.bodyMedium)
                    Text("Pause queue on metered mobile data", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = wifiOnlyUploads, onCheckedChange = onToggleWifiOnlyUploads)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Text("Cache size limit (auto-evict oldest)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                limits.forEach { (mb, label) ->
                    FilterChip(
                        selected = cacheLimitMb == mb,
                        onClick = { onCacheLimitChange(mb) },
                        label = { Text(label) }
                    )
                }
            }
        }
    }
}

@Composable
fun StorageAndToolsCard(
    stats: StorageStats,
    duplicateGroupCount: Int,
    onOpenTrash: () -> Unit,
    onCleanDuplicates: () -> Unit,
    onExportIndex: () -> Unit,
    onImportIndex: () -> Unit
) {
    val denom = stats.totalBytes.coerceAtLeast(1L).toFloat()
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Cloud Storage (${Formatters.formatBytes(stats.totalBytes)})", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "Photos: ${Formatters.formatBytes(stats.photosBytes)} • Videos: ${Formatters.formatBytes(stats.videosBytes)} • Docs: ${Formatters.formatBytes(stats.docsBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            stats.folderStats.take(5).forEach { folder ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(folder.title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text("${Formatters.formatBytes(folder.totalBytes)} (${folder.itemCount})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LinearProgressIndicator(
                        progress = { (folder.totalBytes.toFloat() / denom).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp))
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenTrash, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Trash (${stats.trashedCount})")
                }
                OutlinedButton(onClick = onCleanDuplicates, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.FindReplace, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Dupes ($duplicateGroupCount)")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onExportIndex, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export JSON")
                }
                OutlinedButton(onClick = onImportIndex, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import JSON")
                }
            }
        }
    }
}

@Composable
fun AppUpdateCard(
    currentVersion: String,
    isChecking: Boolean,
    onCheckUpdates: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("TeleVault v$currentVersion", style = MaterialTheme.typography.titleMedium)
                Text("Check GitHub Releases for updates", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = onCheckUpdates, enabled = !isChecking) {
                if (isChecking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Text("Check")
            }
        }
    }
}

@Composable
fun UpdateAvailableDialog(
    info: UpdateInfo,
    onDownload: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.SystemUpdate, contentDescription = null) },
        title = { Text("Update available: ${info.latestVersion}") },
        text = { Text(info.notes.take(600), style = MaterialTheme.typography.bodySmall) },
        confirmButton = {
            Button(onClick = {
                onDownload(info.apkDownloadUrl ?: info.releaseUrl)
                onDismiss()
            }) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Download")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Later") } }
    )
}

@Composable
fun ReliabilityAndToolsCard(
    notificationsGranted: Boolean,
    isIgnoringBatteryOpt: Boolean,
    onRequestNotifications: () -> Unit,
    onRequestBatteryUnrestricted: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenDebugLog: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BatterySaver, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Background Uploads & Tools", style = MaterialTheme.typography.titleMedium)
            }
            if (!notificationsGranted) {
                OutlinedButton(onClick = onRequestNotifications, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Enable upload notifications")
                }
            }
            if (!isIgnoringBatteryOpt) {
                OutlinedButton(onClick = onRequestBatteryUnrestricted, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.BatterySaver, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Allow unrestricted background battery")
                }
            } else {
                Text(
                    "Unrestricted battery is ON for reliable background uploads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onOpenDownloads, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.DownloadDone, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Downloads")
                }
                OutlinedButton(onClick = onOpenDebugLog, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Debug Log")
                }
            }
        }
    }
}
