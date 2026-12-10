package com.example.paperpilot.data.firebase

import android.content.Context
import android.util.Log
import com.example.paperpilot.domain.model.AiWorkspaceAction
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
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
import kotlinx.coroutines.withTimeout

private const val AI_TAG = "PaperPilotAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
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
 * Tool 16: AI Workspace powered by Firebase AI Logic (Gemini 4 Hydrogen -> Gemini 3.5 Flash-Lite failover).
 * Requires verified Firebase App initialization, App Check attestation, and explicit per-document user consent.
 */
class PaperPilotAiService(private val appContext: Context? = null) {

    private val systemPrompt = content {
        text(
            "You are PaperPilot AI Workspace, a precise document intelligence assistant. " +
                "Always ground answers strictly in the provided PDF text excerpts, cite page numbers " +
                "explicitly like [Page 1] or [Page 2], and state clearly whenever information is not present in the document."
        )
    }

    private fun ensureFirebaseInitialized() {
        val ctx = appContext?.applicationContext
        if (ctx != null && FirebaseApp.getApps(ctx).isEmpty()) {
            runCatching { FirebaseApp.initializeApp(ctx) }
        }
        val initialized = if (ctx != null) {
            FirebaseApp.getApps(ctx).isNotEmpty()
        } else {
            runCatching { FirebaseApp.getInstance() }.isSuccess
        }
        check(initialized) {
            "Online AI Chat is unavailable because Firebase is not initialized in this build. Use the 100% Offline Analyzer tab instead."
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        ensureFirebaseInitialized()
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemPrompt
        )
    }

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        ensureFirebaseInitialized()
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(AI_TAG, "Primary model transient failure; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamDocumentAction(
        documentName: String,
        extractedDocumentText: String,
        action: AiWorkspaceAction,
        userQuestion: String = "",
        targetLanguage: String = "Spanish",
        onTokenDelta: (String) -> Unit
    ): String {
        val clippedText = extractedDocumentText.take(28_000)
        val prompt = buildString {
            append("Document: $documentName\n")
            append("Extracted Content (with [Page N] markers):\n$clippedText\n\n")
            append("Task: ")
            when (action) {
                AiWorkspaceAction.CHAT -> append(userQuestion.ifBlank { "Summarize the most important details in this document with page references." })
                AiWorkspaceAction.SUMMARY -> append("Provide an executive summary with 5 concise bullet takeaways and exact [Page N] references.")
                AiWorkspaceAction.EXTRACT_POINTS -> append("Extract key facts, dates, monetary values, entities, and action items with [Page N] citations.")
                AiWorkspaceAction.EXPLAIN -> append("Explain complex, technical, or legal clauses in plain, accessible English with [Page N] references.")
                AiWorkspaceAction.TRANSLATE -> append("Translate the key content of this document accurately into $targetLanguage while preserving [Page N] markers.")
                AiWorkspaceAction.NOTES -> append("Generate structured study notes organized by heading and sub-bullets with [Page N] citations.")
                AiWorkspaceAction.FLASHCARDS -> append("Create 6 study flashcards formatted as 'Q:' and 'A:' pairs citing [Page N].")
                AiWorkspaceAction.QUIZ -> append("Create a 5-question multiple-choice quiz (A–D) based strictly on the document, followed by an Answer Key with [Page N] citations.")
                AiWorkspaceAction.MIND_MAP -> append("Create an indented hierarchical text mind map showing the central theme, main branches, and sub-nodes with [Page N] tags.")
                AiWorkspaceAction.PRESENTATION -> append("Generate a 6-slide presentation outline (Slide Title, 3 crisp bullets, and Speaker Note per slide) grounded in the document.")
            }
        }

        return runWithFallback { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onTokenDelta(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }

    suspend fun generateCreativeDraft(userPrompt: String): Triple<String, String, String> {
        val prompt = """
            Create a polished, ready-to-print document for this request: "$userPrompt".
            Format your response strictly in three sections separated by the exact markers below (no markdown fences):
            HEADING: <short uppercase title>
            SUBHEADING: <one concise subtitle line>
            BODY:
            <clean structured multi-line body ready for a PDF template>
        """.trimIndent()
        val raw = runWithFallback { model ->
            model.generateContent(prompt).text.orEmpty()
        }
        val heading = Regex("HEADING:\\s*(.+)").find(raw)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() } ?: userPrompt.uppercase().take(48)
        val subheading = Regex("SUBHEADING:\\s*(.+)").find(raw)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotBlank() } ?: "Created with PaperPilot Studio"
        val bodyIdx = raw.indexOf("BODY:")
        val body = if (bodyIdx >= 0) {
            raw.substring(bodyIdx + 5).trim()
        } else {
            raw.trim().ifBlank { "Generated document draft for: $userPrompt" }
        }
        return Triple(heading, subheading, body)
    }
}
