package com.example.features.vault

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.common.VaultEntry
import com.example.data.repository.UniFilesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class VaultUiState(
    val isPinConfigured: Boolean = false,
    val isUnlocked: Boolean = false,
    val entries: List<VaultEntry> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val isBusy: Boolean = false,
    val lastActiveAt: Long = 0L
)

class VaultViewModel(private val repository: UniFilesRepository) : ViewModel() {

    private val _state = MutableStateFlow(
        VaultUiState(isPinConfigured = repository.vault.isPinConfigured())
    )
    val state: StateFlow<VaultUiState> = _state.asStateFlow()

    fun refreshConfig() {
        _state.value = _state.value.copy(
            isPinConfigured = repository.vault.isPinConfigured(),
            entries = if (_state.value.isUnlocked) repository.vault.listEntries() else emptyList()
        )
    }

    fun checkAutoLock(autoLockSeconds: Int) {
        val st = _state.value
        if (st.isUnlocked && st.lastActiveAt > 0L && autoLockSeconds > 0) {
            val elapsedSec = (System.currentTimeMillis() - st.lastActiveAt) / 1000L
            if (elapsedSec >= autoLockSeconds) {
                lock()
            }
        }
    }

    fun setupPin(pin: String, confirmPin: String) {
        if (pin != confirmPin) {
            _state.value = _state.value.copy(errorMessage = "PINs do not match.")
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { repository.vault.setPin(pin) }
            res.onSuccess {
                _state.value = VaultUiState(
                    isPinConfigured = true,
                    isUnlocked = true,
                    entries = withContext(Dispatchers.IO) { repository.vault.listEntries() },
                    statusMessage = "Vault PIN created and unlocked.",
                    lastActiveAt = System.currentTimeMillis()
                )
            }.onFailure {
                _state.value = _state.value.copy(errorMessage = it.message ?: "Invalid PIN.")
            }
        }
    }

    fun unlock(pin: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { repository.vault.verifyPin(pin) }
            if (ok) {
                _state.value = VaultUiState(
                    isPinConfigured = true,
                    isUnlocked = true,
                    entries = withContext(Dispatchers.IO) { repository.vault.listEntries() },
                    lastActiveAt = System.currentTimeMillis()
                )
            } else {
                _state.value = _state.value.copy(errorMessage = "Incorrect PIN. Please try again.")
            }
        }
    }

    fun lock() {
        _state.value = _state.value.copy(
            isUnlocked = false,
            entries = emptyList(),
            errorMessage = null,
            statusMessage = null
        )
    }

    fun changePin(currentPin: String, newPin: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { repository.vault.changePin(currentPin, newPin) }
            res.onSuccess {
                _state.value = _state.value.copy(statusMessage = "PIN updated successfully.", errorMessage = null)
            }.onFailure {
                _state.value = _state.value.copy(errorMessage = it.message ?: "Could not update PIN.")
            }
        }
    }

    fun importAndEncrypt(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true, errorMessage = null)
            val result = withContext(Dispatchers.IO) {
                val info = repository.workspace.getFileItemFromUri(uri.toString())
                val bytes = repository.workspace.readBytes(uri.toString()).getOrElse { return@withContext Result.failure(it) }
                repository.vault.encryptIntoVault(bytes, info?.name ?: "protected_file")
            }
            result.onSuccess { entry ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    entries = withContext(Dispatchers.IO) { repository.vault.listEntries() },
                    statusMessage = "Encrypted ${entry.originalName} with AES-256-GCM.",
                    lastActiveAt = System.currentTimeMillis()
                )
            }.onFailure {
                _state.value = _state.value.copy(isBusy = false, errorMessage = it.message ?: "Encryption failed.")
            }
        }
    }

    fun restoreToWorkspace(entry: VaultEntry) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true, errorMessage = null)
            val res = withContext(Dispatchers.IO) {
                val plain = repository.vault.decryptEntryToBytes(entry).getOrElse { return@withContext Result.failure(it) }
                val dest = repository.workspace.createUniqueFile("Documents", entry.originalName)
                dest.writeBytes(plain)
                repository.vault.removeEntry(entry)
                Result.success(dest.name)
            }
            res.onSuccess { restoredName ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    entries = withContext(Dispatchers.IO) { repository.vault.listEntries() },
                    statusMessage = "Decrypted & restored \"$restoredName\" to Documents.",
                    lastActiveAt = System.currentTimeMillis()
                )
            }.onFailure {
                _state.value = _state.value.copy(isBusy = false, errorMessage = it.message ?: "Restore failed.")
            }
        }
    }

    fun deletePermanently(entry: VaultEntry) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.vault.removeEntry(entry) }
            _state.value = _state.value.copy(
                entries = withContext(Dispatchers.IO) { repository.vault.listEntries() },
                statusMessage = "Removed from vault.",
                lastActiveAt = System.currentTimeMillis()
            )
        }
    }

    fun resetVault() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.vault.resetVaultCompletely() }
            _state.value = VaultUiState(isPinConfigured = false, isUnlocked = false, statusMessage = "Vault reset.")
        }
    }

    fun clearBanner() {
        _state.value = _state.value.copy(statusMessage = null, errorMessage = null)
    }
}
