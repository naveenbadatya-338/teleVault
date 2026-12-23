package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.example.R
import com.example.data.local.ThemeMode
import com.example.data.model.StorageStats
import com.example.data.model.TelegramUserProfile
import com.example.data.model.VaultBackupStats
import com.example.ui.components.AppUpdateCard
import com.example.ui.components.AppearanceSettingsCard
import com.example.ui.components.CameraRollBackupCard
import com.example.ui.components.ReliabilityAndToolsCard
import com.example.ui.components.SecurityExtrasCard
import com.example.ui.components.StorageAndToolsCard
import com.example.ui.components.TransferAndCacheCard
import com.example.util.FileHelpers
import com.example.util.Formatters
import java.io.File

@Composable
fun AccountScreen(
    user: TelegramUserProfile?,
    photoCount: Int,
    folderCount: Int,
    cacheSizeBytes: Long,
    maskedApiId: String,
    uploadAsOriginal: Boolean,
    appLockEnabled: Boolean,
    biometricEnabled: Boolean,
    hasPin: Boolean,
    onToggleUploadAsOriginal: (Boolean) -> Unit,
    onSavePin: (String) -> Unit,
    onDisableAppLock: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onSignOut: () -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColorEnabled: Boolean = true,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onToggleDynamicColor: (Boolean) -> Unit = {},
    autoLockTimeoutSec: Int = 5,
    flagSecureEnabled: Boolean = false,
    e2eeEnabled: Boolean = false,
    hasE2eePassphrase: Boolean = false,
    onAutoLockTimeoutChange: (Int) -> Unit = {},
    onToggleFlagSecure: (Boolean) -> Unit = {},
    onToggleE2ee: (Boolean) -> Unit = {},
    onSaveE2eePassphrase: (String) -> Unit = {},
    onClearE2eePassphrase: () -> Unit = {},
    wifiOnlyUploads: Boolean = false,
    cacheLimitMb: Int = 0,
    onToggleWifiOnlyUploads: (Boolean) -> Unit = {},
    onCacheLimitChange: (Int) -> Unit = {},
    autoBackupEnabled: Boolean = false,
    autoBackupWifiOnly: Boolean = true,
    autoBackupChargingOnly: Boolean = false,
    isScanningBackup: Boolean = false,
    backupStats: VaultBackupStats? = null,
    onToggleAutoBackup: (Boolean) -> Unit = {},
    onToggleAutoBackupWifiOnly: (Boolean) -> Unit = {},
    onToggleAutoBackupChargingOnly: (Boolean) -> Unit = {},
    onScanCameraRoll: () -> Unit = {},
    onBackupPending: () -> Unit = {},
    onFreeUpSpace: () -> Unit = {},
    storageStats: StorageStats = StorageStats(),
    duplicateGroupCount: Int = 0,
    onOpenTrash: () -> Unit = {},
    onCleanDuplicates: () -> Unit = {},
    onExportIndex: () -> Unit = {},
    onImportIndex: () -> Unit = {},
    isCheckingUpdate: Boolean = false,
    onCheckUpdates: () -> Unit = {},
    notificationsGranted: Boolean = true,
    isIgnoringBatteryOpt: Boolean = false,
    onRequestNotifications: () -> Unit = {},
    onRequestBatteryUnrestricted: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenDebugLog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val primaryArgb = MaterialTheme.colorScheme.primary.toArgb()
    val biometricsSupported = remember(context) { canUseBiometrics(context) }

    var showSignOutDialog by remember { mutableStateOf(false) }
    var showClearCacheDialog by remember { mutableStateOf(false) }
    var showSetPinDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.tab_account),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        // User Profile Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val photoPath = user?.profilePhotoPath?.takeIf { File(it).exists() }
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (photoPath != null) {
                            AsyncImage(
                                model = File(photoPath),
                                contentDescription = "Telegram profile avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = user?.initials ?: "TV",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = user?.displayName ?: "Telegram Account",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!user?.username.isNullOrBlank()) {
                            Text(
                                text = "@${user.username}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (!user?.phoneNumber.isNullOrBlank()) {
                            Text(
                                text = if (user.phoneNumber.startsWith("+")) user.phoneNumber else "+${user.phoneNumber}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (user != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (user.isPremium) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                }
                            ) {
                                Text(
                                    text = if (user.isPremium) {
                                        "Telegram Premium • 4 GB max/file"
                                    } else {
                                        "Standard • 2 GB max/file (auto-split available)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (user.isPremium) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Vault Stats Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatChipCard(Icons.Rounded.PhotoLibrary, "Photos", photoCount.toString(), Modifier.weight(1f))
                StatChipCard(Icons.Rounded.Folder, "Folders", folderCount.toString(), Modifier.weight(1f))
                StatChipCard(Icons.Rounded.Storage, "Cache", Formatters.formatBytes(cacheSizeBytes), Modifier.weight(1f))
            }
        }

        // Security & App Lock Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (appLockEnabled) onDisableAppLock()
                                else showSetPinDialog = true
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("App Lock", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (appLockEnabled) "Protected with 4-digit PIN${if (biometricEnabled && biometricsSupported) " & fingerprint" else ""}"
                                else "Require fingerprint or PIN when opening TeleVault",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = appLockEnabled,
                            onCheckedChange = { enable ->
                                if (enable) showSetPinDialog = true else onDisableAppLock()
                            },
                            modifier = Modifier.testTag("toggle_app_lock_switch")
                        )
                    }

                    if (appLockEnabled && biometricsSupported) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleBiometric(!biometricEnabled) }
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Fingerprint, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(22.dp))
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Fingerprint unlock", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Use biometrics with PIN fallback",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = biometricEnabled,
                                onCheckedChange = onToggleBiometric,
                                modifier = Modifier.testTag("toggle_biometric_switch")
                            )
                        }
                    }

                    if (appLockEnabled || hasPin) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSetPinDialog = true }
                                .padding(horizontal = 20.dp, vertical = 14.dp)
                                .testTag("change_pin_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Password, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Change 4-digit PIN", style = MaterialTheme.typography.titleMedium)
                                Text("Update your fallback unlock PIN", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Upload & Cache Settings Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleUploadAsOriginal(!uploadAsOriginal) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.tertiaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.upload_as_original_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.upload_as_original_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = uploadAsOriginal,
                            onCheckedChange = onToggleUploadAsOriginal,
                            modifier = Modifier.testTag("toggle_original_document_switch")
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showClearCacheDialog = true }
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .testTag("clear_cache_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.clear_cache_title), style = MaterialTheme.typography.titleMedium)
                            Text("Currently using ${Formatters.formatBytes(cacheSizeBytes)} on device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Appearance (Theme & Material You)
        item {
            AppearanceSettingsCard(
                themeMode = themeMode,
                dynamicColorEnabled = dynamicColorEnabled,
                onThemeModeChange = onThemeModeChange,
                onToggleDynamicColor = onToggleDynamicColor
            )
        }

        // Privacy, Auto-lock Timeout & Optional E2EE
        item {
            SecurityExtrasCard(
                autoLockTimeoutSec = autoLockTimeoutSec,
                flagSecureEnabled = flagSecureEnabled,
                e2eeEnabled = e2eeEnabled,
                hasE2eePassphrase = hasE2eePassphrase,
                onAutoLockTimeoutChange = onAutoLockTimeoutChange,
                onToggleFlagSecure = onToggleFlagSecure,
                onToggleE2ee = onToggleE2ee,
                onSaveE2eePassphrase = onSaveE2eePassphrase,
                onClearE2eePassphrase = onClearE2eePassphrase
            )
        }

        // Camera-Roll Auto Backup
        item {
            CameraRollBackupCard(
                enabled = autoBackupEnabled,
                wifiOnly = autoBackupWifiOnly,
                chargingOnly = autoBackupChargingOnly,
                isScanning = isScanningBackup,
                stats = backupStats,
                onToggleEnabled = onToggleAutoBackup,
                onToggleWifiOnly = onToggleAutoBackupWifiOnly,
                onToggleChargingOnly = onToggleAutoBackupChargingOnly,
                onScanNow = onScanCameraRoll,
                onBackupPending = onBackupPending,
                onFreeUpSpace = onFreeUpSpace
            )
        }

        // Wi-Fi Only & Cache Limit
        item {
            TransferAndCacheCard(
                wifiOnlyUploads = wifiOnlyUploads,
                cacheLimitMb = cacheLimitMb,
                onToggleWifiOnlyUploads = onToggleWifiOnlyUploads,
                onCacheLimitChange = onCacheLimitChange
            )
        }

        // Storage Analyzer, Trash, Duplicate Cleanup & JSON Export/Import
        item {
            StorageAndToolsCard(
                stats = storageStats,
                duplicateGroupCount = duplicateGroupCount,
                onOpenTrash = onOpenTrash,
                onCleanDuplicates = onCleanDuplicates,
                onExportIndex = onExportIndex,
                onImportIndex = onImportIndex
            )
        }

        // Background Reliability, Download Manager & Debug Log
        item {
            ReliabilityAndToolsCard(
                notificationsGranted = notificationsGranted,
                isIgnoringBatteryOpt = isIgnoringBatteryOpt,
                onRequestNotifications = onRequestNotifications,
                onRequestBatteryUnrestricted = onRequestBatteryUnrestricted,
                onOpenDownloads = onOpenDownloads,
                onOpenDebugLog = onOpenDebugLog
            )
        }

        // GitHub Releases Update Checker
        item {
            AppUpdateCard(
                currentVersion = BuildConfig.VERSION_NAME,
                isChecking = isCheckingUpdate,
                onCheckUpdates = onCheckUpdates
            )
        }

        // API Credentials Reference Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Encrypted API Session", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = "API ID: $maskedApiId • Secured with Android Keystore AES-256-GCM encryption.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { FileHelpers.openUrlInCustomTab(context, "https://my.telegram.org", primaryArgb) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("account_open_portal_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Manage keys at my.telegram.org")
                    }
                }
            }
        }

        // Sign Out Button
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = { showSignOutDialog = true },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth().height(54.dp).testTag("sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(stringResource(R.string.sign_out_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showSetPinDialog) {
        SetPinDialog(
            onDismiss = { showSetPinDialog = false },
            onSavePin = { pin ->
                showSetPinDialog = false
                onSavePin(pin)
            }
        )
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            icon = { Icon(Icons.Rounded.CleaningServices, contentDescription = null) },
            title = { Text("Clear local thumbnail cache?") },
            text = { Text("Frees up ${Formatters.formatBytes(cacheSizeBytes)} of cached thumbnails and staged files.") },
            confirmButton = {
                Button(onClick = {
                    showClearCacheDialog = false
                    onClearCache()
                }, modifier = Modifier.testTag("confirm_clear_cache_button")) {
                    Text("Clear cache")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    if (showSignOutDialog) {
        AlertDialog(
            onDismissRequest = { showSignOutDialog = false },
            icon = { Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(R.string.sign_out_confirm_title)) },
            text = { Text(stringResource(R.string.sign_out_confirm_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        showSignOutDialog = false
                        onSignOut()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.testTag("confirm_sign_out_button")
                ) {
                    Text(stringResource(R.string.sign_out_title))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun SetPinDialog(
    onDismiss: () -> Unit,
    onSavePin: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text("Set 4-digit PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("This PIN unlocks TeleVault and acts as a backup if fingerprint isn't used.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value -> pin = value.filter { it.isDigit() }.take(4); error = null },
                    label = { Text("4-digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("set_pin_input")
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { value -> confirmPin = value.filter { it.isDigit() }.take(4); error = null },
                    label = { Text("Confirm PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("confirm_pin_input")
                )
                if (error != null) {
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin.length != 4 -> error = "PIN must be 4 digits."
                        pin != confirmPin -> error = "PINs do not match."
                        else -> onSavePin(pin)
                    }
                },
                enabled = pin.length == 4 && confirmPin.length == 4,
                modifier = Modifier.testTag("save_pin_button")
            ) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun StatChipCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
