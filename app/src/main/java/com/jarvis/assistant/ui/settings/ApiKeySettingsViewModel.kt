package com.jarvis.assistant.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.domain.model.ApiConnectionDiagnostics
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.StoredApiKeyMeta
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ApiKeySettingsUiState(
    val keyLabelInput: String = "Primary Key",
    val apiKeyInput: String = "",
    val isKeyVisible: Boolean = false,
    val storedKeys: List<StoredApiKeyMeta> = emptyList(),
    val hasStoredKey: Boolean = false,
    val maskedActiveKey: String? = null,
    val isSaving: Boolean = false,
    val validationError: String? = null,
    val feedbackMessage: String? = null,
    val pendingDeleteKeyId: String? = null,
    val editingKeyId: String? = null,
    val activeModelId: String = "gemini-2.5-flash",
    val requestTimeoutSeconds: Int = 30,
    val diagnostics: ApiConnectionDiagnostics = ApiConnectionDiagnostics()
)

class ApiKeySettingsViewModel(
    private val apiKeyRepository: ApiKeyRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private data class LocalSettingsState(
        val keyLabelInput: String = "Primary Key",
        val apiKeyInput: String = "",
        val isKeyVisible: Boolean = false,
        val isSaving: Boolean = false,
        val validationError: String? = null,
        val feedbackMessage: String? = null,
        val pendingDeleteKeyId: String? = null,
        val editingKeyId: String? = null
    )

    private val localState = MutableStateFlow(LocalSettingsState())

    val uiState: StateFlow<ApiKeySettingsUiState> = combine(
        apiKeyRepository.storedKeys,
        apiKeyRepository.hasApiKey,
        apiKeyRepository.maskedApiKey,
        apiKeyRepository.diagnostics,
        preferencesRepository.preferences,
        localState
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val keys = values[0] as List<StoredApiKeyMeta>
        val hasKey = values[1] as Boolean
        val masked = values[2] as String?
        val diagnostics = values[3] as ApiConnectionDiagnostics
        val prefs = values[4] as JarvisPreferences
        val local = values[5] as LocalSettingsState

        ApiKeySettingsUiState(
            keyLabelInput = local.keyLabelInput,
            apiKeyInput = local.apiKeyInput,
            isKeyVisible = local.isKeyVisible,
            storedKeys = keys,
            hasStoredKey = hasKey,
            maskedActiveKey = masked,
            isSaving = local.isSaving,
            validationError = local.validationError,
            feedbackMessage = local.feedbackMessage,
            pendingDeleteKeyId = local.pendingDeleteKeyId,
            editingKeyId = local.editingKeyId,
            activeModelId = prefs.selectedModelId,
            requestTimeoutSeconds = prefs.requestTimeoutSeconds,
            diagnostics = diagnostics
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ApiKeySettingsUiState()
    )

    fun onLabelChanged(newLabel: String) {
        localState.update { it.copy(keyLabelInput = newLabel, feedbackMessage = null) }
    }

    fun onApiKeyInputChanged(newValue: String) {
        localState.update {
            it.copy(
                apiKeyInput = newValue,
                validationError = null,
                feedbackMessage = null
            )
        }
    }

    fun toggleKeyVisibility() {
        localState.update { it.copy(isKeyVisible = !it.isKeyVisible) }
    }

    fun startEditingKey(meta: StoredApiKeyMeta) {
        localState.update {
            it.copy(
                editingKeyId = meta.id,
                keyLabelInput = meta.label,
                apiKeyInput = "",
                validationError = null,
                feedbackMessage = "Enter a new key or label to update '${meta.label}'"
            )
        }
    }

    fun cancelEditing() {
        localState.update {
            it.copy(
                editingKeyId = null,
                keyLabelInput = "Key #${uiState.value.storedKeys.size + 1}",
                apiKeyInput = "",
                validationError = null
            )
        }
    }

    fun saveOrUpdateApiKey(
        emptyErrorMessage: String,
        savedMessage: String,
        updatedMessage: String
    ) {
        val editingId = localState.value.editingKeyId
        val candidateKey = localState.value.apiKeyInput.trim()
        val label = localState.value.keyLabelInput.trim()

        if (editingId == null && candidateKey.isEmpty()) {
            localState.update { it.copy(validationError = emptyErrorMessage) }
            return
        }
        if (editingId != null && candidateKey.isEmpty() && label.isEmpty()) {
            localState.update { it.copy(validationError = emptyErrorMessage) }
            return
        }

        localState.update { it.copy(isSaving = true, validationError = null, feedbackMessage = null) }

        viewModelScope.launch {
            val result = if (editingId == null) {
                apiKeyRepository.saveApiKey(candidateKey, label.ifEmpty { "Primary Key" })
            } else {
                apiKeyRepository.updateApiKey(
                    keyId = editingId,
                    newRawKey = candidateKey.takeIf { it.isNotEmpty() },
                    newLabel = label.takeIf { it.isNotEmpty() }
                )
            }

            result.fold(
                onSuccess = {
                    val nextCount = uiState.value.storedKeys.size + if (editingId == null) 1 else 0
                    localState.update {
                        it.copy(
                            editingKeyId = null,
                            keyLabelInput = "Key #$nextCount",
                            apiKeyInput = "",
                            isKeyVisible = false,
                            isSaving = false,
                            feedbackMessage = if (editingId != null) updatedMessage else savedMessage
                        )
                    }
                },
                onFailure = { error ->
                    localState.update {
                        it.copy(
                            isSaving = false,
                            validationError = error.message ?: "Unable to encrypt and save API key."
                        )
                    }
                }
            )
        }
    }

    fun selectActiveKey(keyId: String) {
        viewModelScope.launch {
            apiKeyRepository.setActiveKey(keyId)
            localState.update { it.copy(feedbackMessage = "Switched active Gemini API key") }
        }
    }

    fun requestDeleteKey(keyId: String) {
        localState.update { it.copy(pendingDeleteKeyId = keyId) }
    }

    fun dismissDeleteConfirmation() {
        localState.update { it.copy(pendingDeleteKeyId = null) }
    }

    fun confirmDeleteKey(deletedMessage: String) {
        val targetId = localState.value.pendingDeleteKeyId ?: return
        localState.update {
            it.copy(
                pendingDeleteKeyId = null,
                isSaving = true,
                validationError = null
            )
        }
        viewModelScope.launch {
            apiKeyRepository.deleteApiKey(targetId)
            localState.update {
                it.copy(
                    editingKeyId = null,
                    apiKeyInput = "",
                    isSaving = false,
                    feedbackMessage = deletedMessage
                )
            }
        }
    }

    fun testActiveConnection() {
        val state = uiState.value
        viewModelScope.launch {
            val result = apiKeyRepository.testActiveConnection(
                modelId = state.activeModelId,
                timeoutSeconds = state.requestTimeoutSeconds
            )
            localState.update {
                it.copy(
                    feedbackMessage = result.fold(
                        onSuccess = { model -> "Connection verified: $model" },
                        onFailure = { err -> "Test failed: ${err.message}" }
                    )
                )
            }
        }
    }

    fun consumeFeedback() {
        localState.update { it.copy(feedbackMessage = null) }
    }

    class Factory(
        private val apiKeyRepository: ApiKeyRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ApiKeySettingsViewModel(apiKeyRepository, preferencesRepository) as T
        }
    }
}
