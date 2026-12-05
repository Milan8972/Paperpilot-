package com.example.paperpilot.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class LocalAnalysisReport(
    val documentName: String,
    val pageCount: Int,
    val wordCount: Int,
    val estimatedReadMinutes: Int,
    val topKeywords: List<Pair<String, Int>>,
    val extractiveSummary: List<String>,
    val keyPoints: List<String>,
    val outlineHeadings: List<String>,
    val queryAnswer: String? = null
)

/**
 * 100% Offline Local Document Analyzer (Module 17 Offline Companion).
 * Provides deterministic extractive summarization, key point extraction,
 * outline generation, keyword statistics, and grounded [Page X] keyword Q&A
 * with zero internet connection or data upload.
 */
object LocalDocumentAnalyzer {

    private val stopWords = setOf(
        "the", "and", "for", "that", "this", "with", "from", "your", "have", "will",
        "are", "was", "were", "been", "being", "into", "over", "under", "about",
        "which", "their", "there", "these", "those", "such", "only", "also", "more",
        "than", "then", "when", "where", "what", "while", "each", "other", "all",
        "any", "can", "may", "must", "shall", "should", "would", "could", "page"
    )

    suspend fun analyzeOffline(
        context: Context,
        file: File,
        question: String = ""
    ): Result<LocalAnalysisReport> = withContext(Dispatchers.IO) {
        try {
            val markedText = PdfReaderRenderer.extractAllTextWithPageMarkers(context, file).getOrThrow()
            val pageBlocks = markedText.split(Regex("(?=\\[Page \\d+])"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val plainText = markedText.replace(Regex("\\[Page \\d+]"), " ").trim()
            val words = plainText.split(Regex("\\s+")).filter { it.isNotBlank() }
            val wordCount = words.size
            val readMinutes = ((wordCount / 200.0).coerceAtLeast(1.0)).toInt()

            val freq = mutableMapOf<String, Int>()
            words.forEach { raw ->
                val clean = raw.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "")
                if (clean.length >= 4 && clean !in stopWords) {
                    freq[clean] = (freq[clean] ?: 0) + 1
                }
            }
            val topKeywords = freq.entries
                .sortedByDescending { it.value }
                .take(8)
                .map { it.key to it.value }

            val topTermSet = topKeywords.map { it.first }.toSet()

            // Score sentences for extractive summary
            val scoredSentences = mutableListOf<Pair<String, Int>>()
            val outlineHeadings = mutableListOf<String>()
            val keyPoints = mutableListOf<String>()

            pageBlocks.forEach { block ->
                val pageTag = Regex("\\[Page \\d+]").find(block)?.value ?: "[Page 1]"
                val body = block.removePrefix(pageTag).trim()
                body.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                    if (line.length in 6..72 && (line.startsWith("1.") || line.startsWith("2.") || line.startsWith("3.") || line == line.uppercase(Locale.US))) {
                        outlineHeadings.add("$pageTag $line")
                    }
                    if (line.startsWith("-") || line.startsWith("•") || line.contains("$") || line.contains("%")) {
                        keyPoints.add("$pageTag ${line.removePrefix("-").removePrefix("•").trim()}")
                    }
                }
                body.split(Regex("(?<=[.!?])\\s+"))
                    .map { it.replace("\n", " ").trim() }
                    .filter { it.length in 30..240 }
                    .forEach { sentence ->
                        val lower = sentence.lowercase(Locale.US)
                        val score = topTermSet.count { lower.contains(it) }
                        scoredSentences.add("$pageTag $sentence" to score)
                    }
            }

            val summary = scoredSentences
                .sortedByDescending { it.second }
                .map { it.first }
                .distinct()
                .take(4)

            val queryAnswer = if (question.isNotBlank()) {
                val qTerms = question.lowercase(Locale.US)
                    .split(Regex("\\s+"))
                    .map { it.replace(Regex("[^a-z0-9]"), "") }
                    .filter { it.length >= 3 && it !in stopWords }
                if (qTerms.isEmpty()) {
                    "Enter at least one descriptive keyword to search this PDF offline."
                } else {
                    val matches = scoredSentences
                        .map { (sent, _) ->
                            val lower = sent.lowercase(Locale.US)
                            sent to qTerms.count { lower.contains(it) }
                        }
                        .filter { it.second > 0 }
                        .sortedByDescending { it.second }
                        .take(4)
                        .map { "• ${it.first}" }
                    if (matches.isEmpty()) {
                        "No direct offline matches found for \"$question\". Try broader keywords or connect online for semantic Gemini AI analysis."
                    } else {
                        "Offline grounded excerpts matching \"$question\":\n" + matches.joinToString("\n")
                    }
                }
            } else null

            Result.success(
                LocalAnalysisReport(
                    documentName = file.name,
                    pageCount = pageBlocks.size.coerceAtLeast(1),
                    wordCount = wordCount,
                    estimatedReadMinutes = readMinutes,
                    topKeywords = topKeywords,
                    extractiveSummary = summary.ifEmpty { listOf("Document contains ${wordCount} words across ${pageBlocks.size.coerceAtLeast(1)} page(s).") },
                    keyPoints = keyPoints.distinct().take(6),
                    outlineHeadings = outlineHeadings.distinct().take(8),
                    queryAnswer = queryAnswer
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
