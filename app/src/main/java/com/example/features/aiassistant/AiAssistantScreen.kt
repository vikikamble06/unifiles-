package com.example.features.aiassistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.common.AiRole
import com.example.core.common.EmptyStatePanel

@Composable
fun AiAssistantScreen(
    viewModel: AiAssistantViewModel,
    documentContext: String?,
    askConsentEveryTime: Boolean,
    consentGrantedOnce: Boolean,
    onRememberConsent: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()

    var input by remember { mutableStateOf("") }
    var pendingPrompt by remember { mutableStateOf<String?>(null) }

    fun submit(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val needsConsent = !documentContext.isNullOrBlank() && (askConsentEveryTime || !consentGrantedOnce)
        if (needsConsent) {
            pendingPrompt = clean
        } else {
            viewModel.sendPrompt(clean, documentContext)
            input = ""
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("AI Document Assistant", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    Text(
                        if (!documentContext.isNullOrBlank()) "Attached excerpt ready • Opt-in Gemini AI" else "Gemini via Firebase AI Logic",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (messages.isNotEmpty()) {
                    IconButton(onClick = { viewModel.clearConversation() }) {
                        Icon(Icons.Outlined.DeleteSweep, "Clear chat")
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Quick Action Chips
        val quickPrompts = if (!documentContext.isNullOrBlank()) {
            listOf(
                "Summarize" to "Provide a concise executive summary of this document.",
                "Key Points" to "Extract the 5 most important bullet points.",
                "Action Items" to "List all action items, tasks, or next steps mentioned.",
                "Dates" to "Extract all important dates, deadlines, and timeframes.",
                "Grammar" to "Review this excerpt for grammar and clarity improvements.",
                "Explain Simply" to "Explain the most complex ideas in plain language."
            )
        } else {
            listOf(
                "Excel Formula" to "Suggest an Excel formula using XLOOKUP or SUMIF to match values across two sheets.",
                "Slide Outline" to "Create a concise 6-slide presentation outline for a quarterly product review.",
                "Rewrite Email" to "Help me write a clear, professional project status update memo.",
                "Document Checklist" to "What sections should a solid project proposal DOCX include?"
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickPrompts.forEach { (label, prompt) ->
                FilterChip(
                    selected = false,
                    onClick = { submit(prompt) },
                    label = { Text(label) }
                )
            }
        }

        // Conversation List
        if (messages.isEmpty() && !isLoading) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyStatePanel(
                    icon = Icons.Outlined.PrivacyTip,
                    title = "Private by default",
                    body = "UniFiles never sends files automatically. Choose a quick action or ask a question — you confirm before any document text is analyzed."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == AiRole.USER
                    val isError = msg.role == AiRole.ERROR
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                isUser -> MaterialTheme.colorScheme.primary
                                isError -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                else -> MaterialTheme.colorScheme.surface
                            },
                            border = if (!isUser) BorderStroke(
                                1.dp,
                                if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline
                            ) else null,
                            modifier = Modifier.widthIn(max = 310.dp)
                        ) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = when {
                                    isUser -> Color.White
                                    isError -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
                if (isLoading) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.widthIn(max = 310.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (streamingText.isBlank()) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Analyzing with Gemini…", style = MaterialTheme.typography.bodySmall)
                                } else {
                                    Text(streamingText, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Composer
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ask about your document…") },
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.weight(1f).testTag("ai_prompt_input")
            )
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = { submit(input) },
                enabled = input.isNotBlank() && !isLoading,
                modifier = Modifier.testTag("ai_send_btn")
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, "Send", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }

    pendingPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = { pendingPrompt = null },
            title = { Text("Send content to Gemini AI?") },
            text = {
                Text(
                    "Only the selected document excerpt (${documentContext?.length ?: 0} chars) and your prompt will be sent securely to Google Gemini via Firebase AI Logic. No files are uploaded automatically.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRememberConsent()
                    pendingPrompt = null
                    input = ""
                    viewModel.sendPrompt(prompt, documentContext)
                }) {
                    Text("Send & Analyze")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPrompt = null }) { Text("Cancel") }
            }
        )
    }
}
