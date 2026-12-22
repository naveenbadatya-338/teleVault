package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.example.data.local.SecureCredentialStore
import com.example.data.model.AuthState
import com.example.data.telegram.TdLibManager
import kotlinx.coroutines.flow.StateFlow

class AuthViewModel(
    private val tdLibManager: TdLibManager,
    private val credentialStore: SecureCredentialStore
) : ViewModel() {

    val authState: StateFlow<AuthState> = tdLibManager.authState

    init {
        tdLibManager.bootstrapSession()
    }

    fun getSavedApiId(): String = credentialStore.getApiCredentials()?.apiId?.toString().orEmpty()

    fun submitApiCredentials(apiId: String, apiHash: String) {
        tdLibManager.submitApiCredentials(apiId, apiHash)
    }

    fun submitPhoneNumber(phone: String) {
        tdLibManager.submitPhoneNumber(phone)
    }

    fun submitCode(code: String) {
        tdLibManager.submitAuthCode(code)
    }

    fun submitPassword(password: String) {
        tdLibManager.submitPassword(password)
    }

    fun changeApiKeys() {
        tdLibManager.resetApiCredentialsForEdit()
    }

    fun signOut() {
        tdLibManager.signOut()
    }

    class Factory(
        private val tdLibManager: TdLibManager,
        private val credentialStore: SecureCredentialStore
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AuthViewModel(tdLibManager, credentialStore) as T
        }
    }
}
