package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AuthState
import com.example.ui.MainAppScaffold
import com.example.ui.QuickUploadTileService
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.theme.TeleVaultTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.VaultViewModel
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : FragmentActivity() {

    private val sharedUrisState = MutableStateFlow<List<Uri>>(emptyList())
    private val quickActionState = MutableStateFlow<String?>(null)
    private val isUnlockedState = MutableStateFlow(true)
    private var lastStoppedElapsedMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as TeleVaultApplication
        if (savedInstanceState == null) {
            isUnlockedState.value = !app.credentialStore.appLockEnabled.value
            handleIncomingIntent(intent)
        } else {
            isUnlockedState.value = savedInstanceState.getBoolean(KEY_IS_UNLOCKED, !app.credentialStore.appLockEnabled.value)
        }

        setContent {
            val themeMode by app.credentialStore.themeMode.collectAsStateWithLifecycle()
            val dynamicColor by app.credentialStore.dynamicColorEnabled.collectAsStateWithLifecycle()
            val flagSecure by app.credentialStore.flagSecureEnabled.collectAsStateWithLifecycle()

            LaunchedEffect(flagSecure) {
                if (flagSecure) {
                    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            TeleVaultTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
                val authViewModel: AuthViewModel = viewModel(
                    factory = AuthViewModel.Factory(app.tdLibManager, app.credentialStore)
                )
                val vaultViewModel: VaultViewModel = viewModel(
                    factory = VaultViewModel.Factory(
                        app.tdLibManager,
                        app.uploadQueueManager,
                        app.database,
                        app.credentialStore
                    )
                )

                val authState by authViewModel.authState.collectAsStateWithLifecycle()
                val appLockEnabled by vaultViewModel.appLockEnabled.collectAsStateWithLifecycle()
                val biometricEnabled by vaultViewModel.biometricEnabled.collectAsStateWithLifecycle()
                val hasPin by vaultViewModel.hasPin.collectAsStateWithLifecycle()
                val isUnlocked by isUnlockedState.collectAsStateWithLifecycle()
                val incomingSharedUris by sharedUrisState.collectAsStateWithLifecycle()
                val quickAction by quickActionState.collectAsStateWithLifecycle()

                if (authState is AuthState.Ready) {
                    if (appLockEnabled && !isUnlocked) {
                        AppLockScreen(
                            biometricEnabled = biometricEnabled,
                            hasPin = hasPin,
                            onVerifyPin = vaultViewModel::verifyPin,
                            onUnlocked = { isUnlockedState.value = true }
                        )
                    } else {
                        MainAppScaffold(
                            vaultViewModel = vaultViewModel,
                            onSignOut = {
                                isUnlockedState.value = true
                                authViewModel.signOut()
                            },
                            incomingSharedUris = incomingSharedUris,
                            onConsumeIncomingSharedUris = { sharedUrisState.value = emptyList() },
                            quickAction = quickAction,
                            onConsumeQuickAction = { quickActionState.value = null }
                        )
                    }
                } else {
                    OnboardingScreen(
                        authState = authState,
                        initialApiId = authViewModel.getSavedApiId(),
                        onSubmitApiCredentials = authViewModel::submitApiCredentials,
                        onSubmitPhoneNumber = authViewModel::submitPhoneNumber,
                        onSubmitCode = authViewModel::submitCode,
                        onSubmitPassword = authViewModel::submitPassword,
                        onChangeApiKeys = authViewModel::changeApiKeys
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        lastStoppedElapsedMs = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        val app = application as TeleVaultApplication
        if (lastStoppedElapsedMs > 0L && app.credentialStore.appLockEnabled.value) {
            val timeoutMs = app.credentialStore.autoLockTimeoutSec.value.toLong() * 1000L
            val awayMs = SystemClock.elapsedRealtime() - lastStoppedElapsedMs
            if (awayMs >= timeoutMs) {
                isUnlockedState.value = false
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IS_UNLOCKED, isUnlockedState.value)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            QuickUploadTileService.ACTION_QUICK_UPLOAD,
            QuickUploadTileService.ACTION_QUICK_CAMERA -> {
                quickActionState.value = intent.action
                intent.action = Intent.ACTION_MAIN
                return
            }
        }
        val extracted: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                uris?.filterNotNull().orEmpty()
            }
            else -> emptyList()
        }
        if (extracted.isNotEmpty()) {
            sharedUrisState.value = extracted
            intent.action = Intent.ACTION_MAIN
            intent.removeExtra(Intent.EXTRA_STREAM)
        }
    }

    private companion object {
        const val KEY_IS_UNLOCKED = "key_is_unlocked"
    }
}
