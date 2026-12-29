package com.example.features.vault

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Password
import androidx.compose.material.icons.outlined.RestorePage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.common.ConfirmDeleteDialog
import com.example.core.common.EmptyStatePanel
import com.example.core.common.Formatters
import com.example.core.common.VaultEntry
import com.example.ui.theme.MidnightNavy

@Composable
fun VaultScreen(
    viewModel: VaultViewModel,
    autoLockSeconds: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var pinInput by remember { mutableStateOf("") }
    var confirmPinInput by remember { mutableStateOf("") }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var deleteEntry by remember { mutableStateOf<VaultEntry?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshConfig()
        viewModel.checkAutoLock(autoLockSeconds)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importAndEncrypt(uri)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Secure Vault", style = MaterialTheme.typography.headlineMedium)
                Text("Android Keystore • AES-256-GCM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (state.isUnlocked) {
                IconButton(onClick = { showChangePinDialog = true }) {
                    Icon(Icons.Outlined.Password, "Change PIN")
                }
                IconButton(onClick = { viewModel.lock() }) {
                    Icon(Icons.Outlined.Lock, "Lock vault")
                }
            }
        }
        if (state.isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        state.errorMessage?.let { err ->
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }
        state.statusMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(msg, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
            }
        }

        if (!state.isPinConfigured || !state.isUnlocked) {
            val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_empty_vault_1798521638411) else null
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier.size(124.dp).clip(RoundedCornerShape(20.dp)).background(MidnightNavy)
                ) {
                    AsyncImage(
                        model = R.drawable.img_empty_vault_1798521638411,
                        contentDescription = "Encrypted vault emblem",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    if (!state.isPinConfigured) "Set Up Vault PIN" else "Vault Locked",
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    if (!state.isPinConfigured) {
                        "Create a 4–8 digit PIN to encrypt private files with Android Keystore AES-256-GCM."
                    } else {
                        "Enter your PIN to decrypt and access protected files."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(18.dp))
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) pinInput = it },
                    label = { Text("PIN (4–8 digits)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vault_pin_input")
                )
                if (!state.isPinConfigured) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = confirmPinInput,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) confirmPinInput = it },
                        label = { Text("Confirm PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        if (!state.isPinConfigured) {
                            viewModel.setupPin(pinInput, confirmPinInput)
                        } else {
                            viewModel.unlock(pinInput)
                        }
                        pinInput = ""
                        confirmPinInput = ""
                    },
                    enabled = pinInput.length >= 4,
                    modifier = Modifier.fillMaxWidth().testTag("vault_submit_btn")
                ) {
                    Icon(Icons.Outlined.LockOpen, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (!state.isPinConfigured) "Create Vault & Unlock" else "Unlock Vault")
                }
                if (state.isPinConfigured) {
                    Spacer(modifier = Modifier.height(10.dp))
                    TextButton(onClick = { showResetConfirm = true }) {
                        Text("Forgot PIN? Reset Vault", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    "PINs are hashed with salted PBKDF2-HMAC-SHA256. Never stored in plaintext.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            // Unlocked Vault Contents
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${state.entries.size} encrypted file(s)", style = MaterialTheme.typography.titleSmall)
                Button(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Encrypt File")
                }
            }
            if (state.entries.isEmpty()) {
                EmptyStatePanel(
                    icon = Icons.Outlined.Lock,
                    title = "Vault is empty",
                    body = "Import a file here or choose \"Protect in Secure Vault\" from any file's actions menu."
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(state.entries, key = { it.id }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.originalName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${Formatters.formatBytes(entry.originalSizeBytes)} • AES-256-GCM",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.restoreToWorkspace(entry) }) {
                                    Icon(Icons.Outlined.RestorePage, "Decrypt & restore")
                                }
                                IconButton(onClick = { deleteEntry = entry }) {
                                    Icon(Icons.Outlined.DeleteOutline, "Delete encrypted file", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showChangePinDialog) {
        var cur by remember { mutableStateOf("") }
        var next by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePinDialog = false },
            title = { Text("Change Vault PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = cur,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) cur = it },
                        label = { Text("Current PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                    OutlinedTextField(
                        value = next,
                        onValueChange = { if (it.length <= 8 && it.all(Char::isDigit)) next = it },
                        label = { Text("New PIN (4–8 digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
                    )
                }
            },
            confirmButton = {
                Button(enabled = cur.length >= 4 && next.length >= 4, onClick = {
                    showChangePinDialog = false
                    viewModel.changePin(cur, next)
                }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { showChangePinDialog = false }) { Text("Cancel") } }
        )
    }

    if (showResetConfirm) {
        ConfirmDeleteDialog(
            title = "Reset Secure Vault?",
            message = "Because files are encrypted with your private Keystore key and salted PIN, resetting permanently deletes all encrypted vault files.",
            confirmLabel = "Reset Vault",
            onDismiss = { showResetConfirm = false },
            onConfirm = {
                showResetConfirm = false
                viewModel.resetVault()
            }
        )
    }

    deleteEntry?.let { entry ->
        ConfirmDeleteDialog(
            title = "Delete ${entry.originalName}?",
            message = "This permanently removes the encrypted file from your vault.",
            onDismiss = { deleteEntry = null },
            onConfirm = {
                deleteEntry = null
                viewModel.deletePermanently(entry)
            }
        )
    }
}
