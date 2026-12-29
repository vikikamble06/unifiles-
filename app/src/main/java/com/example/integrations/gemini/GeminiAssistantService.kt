package com.example.integrations.gemini

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

private const val TAG = "UniFilesGemini"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

/**
 * Gemini AI Document Assistant backed by Firebase AI Logic (App Check attestation, no client API key).
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic split-timeout failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL) only for transient availability errors.
 */
class GeminiAssistantService {

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are the UniFiles Document Assistant. Provide concise, accurate, " +
                        "well-structured answers grounded in the user's selected document content. " +
                        "Never invent facts not present in the document. Use clean formatting."
                )
            }
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    fun streamDocumentPrompt(prompt: String, documentContext: String? = null, image: Bitmap? = null): Flow<String> = flow {
        val fullPrompt = if (!documentContext.isNullOrBlank()) {
            "Document excerpt:\n---\n${documentContext.take(28_000)}\n---\n\nUser request:\n$prompt"
        } else {
            prompt
        }
        val payload = content {
            if (image != null) image(image)
            text(fullPrompt)
        }
        try {
            runWithFallback { model ->
                model.generateContentStream(payload).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emit(delta)
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out", e)
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI generation failed", e)
            throw e
        }
    }

    suspend fun extractOcrText(bitmap: Bitmap): Result<String> = runCatching {
        val payload = content {
            image(bitmap)
            text(
                "Perform accurate OCR on this scanned document image. " +
                    "Return only the extracted text preserving paragraphs, headings, and lists."
            )
        }
        runWithFallback { model ->
            val sb = StringBuilder()
            model.generateContentStream(payload).collect { chunk ->
                chunk.text?.let { sb.append(it) }
            }
            sb.toString().trim()
        }
    }.onFailure { e ->
        if (e is CancellationException && e !is TimeoutCancellationException) throw e
        Log.e(TAG, "OCR extraction failed", e)
    }
}
