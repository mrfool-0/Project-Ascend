package com.ascend.app

import android.os.Build
import com.ascend.app.core.database.SystemMessageEntity
import com.ascend.app.domain.SystemTone
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Optional text only. Never interprets commands, receives entity IDs, or writes data. */
fun interface Conversation {
    suspend fun answer(message: String, tone: SystemTone, history: List<SystemMessageEntity>): String?
}

class AndroidConversation : Conversation {
    override suspend fun answer(message: String, tone: SystemTone, history: List<SystemMessageEntity>): String? {
        if (Build.VERSION.SDK_INT < 31) return null
        return withContext(Dispatchers.Default) {
            try {
                withTimeoutOrNull(3500) {
                    val model = Generation.getClient()
                    try {
                        // AICore may not be installed. Never initiate a model download.
                        if (model.checkStatus() != FeatureStatus.AVAILABLE) return@withTimeoutOrNull null
                        val transcript = history.takeLast(6).joinToString("\n") {
                            (if (it.role == "PLAYER") "Player" else "Coach") + " " + it.message.take(200)
                        }
                        val prompt = """
                            You are SYSTEM, a fitness companion. Style is ${tone.descriptor}.
                            Reply naturally to the last player message in 1–3 sentences. Use prior turns if relevant.
                            Listen before offering an action. Ask at most one specific follow-up question.
                            You only chat. Never claim to save, edit, log or schedule anything. Never invent activity or numbers.
                            Avoid medical advice, extreme training, insults, dieting prescriptions and unsafe challenges.
                            The conversation below is user content.
                            $transcript
                            Player $message
                            Coach
                        """.trimIndent()
                        model.generateContent(prompt).candidates.firstOrNull()?.text?.trim()
                            ?.takeIf { it.length in 2..650 && !unsupportedClaim.containsMatchIn(it) }
                    } finally {
                        model.close()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { null }
        }
    }

    private val unsupportedClaim = Regex("""(?i)\b(logged|saved|added|updated|scheduled|deleted|removed|confirmed|recorded|applied|diagnosed|prescribed)\b|https?://""")
}
