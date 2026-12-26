package com.example.data

import android.util.Log
import com.example.i18n.AppLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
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
import org.json.JSONObject

private const val TAG = "CoachAiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

class CoachAiRepository {

    private val systemPrompt = content {
        text(
            "You are Ankaj AI Coach — a calm, sharp, ultra-practical digital wellbeing and study focus mentor. " +
                "Your responses are concise, structured, motivating, and grounded in real behavioral science " +
                "(implementation intentions, dopamine resets, Pomodoro pacing, exam mastery). " +
                "Always reply in the exact language requested (English, Devanagari Hindi, or natural Hinglish). " +
                "Avoid fluff or filler."
        )
    }

    private fun chatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryChatModel by lazy {
        chatModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        chatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val blueprintSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short punchy plan title"),
            "summary" to Schema.string(description = "One-sentence strategic takeaway"),
            "recommendedMinutes" to Schema.integer(description = "Ideal first focus block duration in minutes (15..90)"),
            "subject" to Schema.string(description = "Suggested focus tag (e.g., Deep Work, Revision, Math)"),
            "steps" to Schema.array(
                items = Schema.string(),
                description = "3 to 5 crisp, immediately actionable steps"
            )
        )
    )

    private fun blueprintModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = blueprintSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryBlueprintModel by lazy {
        blueprintModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackBlueprintModel by lazy {
        blueprintModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient failure; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun languageInstruction(language: AppLanguage): String = when (language) {
        AppLanguage.EN -> "Respond in clear, crisp English."
        AppLanguage.HI -> "उत्तर सरल, स्पष्ट हिन्दी (देवनागरी लिपि) में दें।"
        AppLanguage.HINGLISH -> "Reply in natural, friendly Hinglish (Roman Hindi + English mix)."
        AppLanguage.BN -> "উত্তর সহজ, স্পষ্ট বাংলায় দিন।"
        AppLanguage.TE -> "సమాధానాన్ని సరళమైన, స్పష్టమైన తెలుగులో ఇవ్వండి."
        AppLanguage.MR -> "उत्तर सोप्या आणि स्पष्ट मराठीत द्या."
        AppLanguage.TA -> "எளிய, தெளிவான தமிழில் பதிலளிக்கவும்."
        AppLanguage.UR -> "جواب آسان اور واضح اردو میں دیں۔"
        AppLanguage.GU -> "જવાબ સરળ અને સ્પષ્ટ ગુજરાતીમાં આપો."
        AppLanguage.KN -> "ಉತ್ತರವನ್ನು ಸರಳ, ಸ್ಪಷ್ಟ ಕನ್ನಡದಲ್ಲಿ ನೀಡಿ."
        AppLanguage.ML -> "ലളിതവും വ്യക്തവുമായ മലയാളത്തിൽ മറുപടി നൽകുക."
        AppLanguage.PA -> "ਜਵਾਬ ਸੌਖੀ ਅਤੇ ਸਾਫ਼ ਪੰਜਾਬੀ (ਗੁਰਮੁਖੀ) ਵਿੱਚ ਦਿਓ।"
        AppLanguage.OR -> "ଉତ୍ତର ସରଳ ଓ ସ୍ପଷ୍ଟ ଓଡ଼ିଆରେ ଦିଅନ୍ତୁ।"
    }

    suspend fun streamCoachReply(
        userMessage: String,
        history: List<CoachMessage>,
        statsContext: String,
        language: AppLanguage,
        onChunk: (String) -> Unit
    ): String {
        val trimmedHistory = history.takeLast(8).map { msg ->
            content(if (msg.role == "model") "model" else "user") { text(msg.content) }
        }
        val contextualPrompt = "${languageInstruction(language)}\nUser stats context: $statsContext\n\nQuestion: $userMessage"
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = trimmedHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(contextualPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun generateBlueprint(
        blueprintType: String,
        statsContext: String,
        language: AppLanguage
    ): StudyBlueprint {
        val prompt = "${languageInstruction(language)}\n" +
            "Generate a structured focus blueprint for: $blueprintType.\n" +
            "User context: $statsContext\n" +
            "Keep recommendedMinutes between 15 and 90, and steps to 3-5 punchy lines."

        val rawJson = runWithFallback(primaryBlueprintModel, fallbackBlueprintModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        val json = JSONObject(rawJson)
        val stepsArr = json.getJSONArray("steps")
        val steps = (0 until stepsArr.length()).map { stepsArr.getString(it) }
        return StudyBlueprint(
            title = json.getString("title"),
            summary = json.getString("summary"),
            recommendedMinutes = json.optInt("recommendedMinutes", 25).coerceIn(15, 90),
            subject = json.optString("subject", "Deep Work").take(30),
            steps = steps
        )
    }
}
