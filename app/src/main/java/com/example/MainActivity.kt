package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.model.AuthState
import com.example.ui.MainAppScaffold
import com.example.ui.screens.OnboardingScreen
import com.example.ui.theme.TeleVaultTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.VaultViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as TeleVaultApplication

        setContent {
            TeleVaultTheme {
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

                if (authState is AuthState.Ready) {
                    MainAppScaffold(
                        vaultViewModel = vaultViewModel,
                        onSignOut = authViewModel::signOut
                    )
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
}
