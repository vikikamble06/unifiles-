package com.example.features.aiassistant

import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.common.AiMessage
import com.example.core.common.AiRole
import com.example.integrations.gemini.GeminiAssistantService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "AiAssistantVM"

class AiAssistantViewModel(
    private val gemini: GeminiAssistantService
) : ViewModel() {

    private val _messages = MutableStateFlow<List<AiMessage>>(emptyList())
    val messages: StateFlow<List<AiMessage>> = _messages.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    fun clearConversation() {
        _messages.value = emptyList()
        _streamingText.value = ""
    }

    fun sendPrompt(
        prompt: String,
        documentContext: String? = null,
        image: Bitmap? = null
    ) {
        val clean = prompt.trim()
        if (clean.isEmpty() || _isLoading.value) return

        val userMsg = AiMessage(
            id = UUID.randomUUID().toString(),
            role = AiRole.USER,
            text = clean
        )
        _messages.value = _messages.value + userMsg
        _isLoading.value = true
        _streamingText.value = ""

        viewModelScope.launch {
            val acc = StringBuilder()
            try {
                gemini.streamDocumentPrompt(clean, documentContext, image).collect { delta ->
                    acc.append(delta)
                    _streamingText.value = acc.toString()
                }
                val finalText = acc.toString().trim()
                if (finalText.isNotBlank()) {
                    _messages.value = _messages.value + AiMessage(
                        id = UUID.randomUUID().toString(),
                        role = AiRole.ASSISTANT,
                        text = finalText
                    )
                } else {
                    _messages.value = _messages.value + AiMessage(
                        id = UUID.randomUUID().toString(),
                        role = AiRole.ERROR,
                        text = "Model returned an empty response. Please try again."
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI assistant request timed out", e)
                _messages.value = _messages.value + AiMessage(
                    id = UUID.randomUUID().toString(),
                    role = AiRole.ERROR,
                    text = "Request timed out. Check your connection and try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI assistant request failed", e)
                _messages.value = _messages.value + AiMessage(
                    id = UUID.randomUUID().toString(),
                    role = AiRole.ERROR,
                    text = e.localizedMessage ?: "Unable to reach Gemini AI. Check network connectivity."
                )
            } finally {
                _streamingText.value = ""
                _isLoading.value = false
            }
        }
    }
}
