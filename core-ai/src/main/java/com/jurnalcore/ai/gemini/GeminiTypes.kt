package com.jurnalcore.ai.gemini

import com.jurnalcore.ai.model.FallbackReason
import org.json.JSONObject

sealed class GeminiException(message: String, cause: Throwable? = null) : Exception(message, cause) {

    abstract val fallbackReason: FallbackReason
    open val retryable: Boolean get() = false
    open val systemic: Boolean get() = true

    class MissingApiKey : GeminiException("Gemini API key is not configured") {
        override val fallbackReason: FallbackReason = FallbackReason.NO_API_KEY
    }

    class Auth(val httpCode: Int, detail: String) :
        GeminiException("Gemini authentication failed ($httpCode): $detail") {
        override val fallbackReason: FallbackReason = FallbackReason.AUTH_ERROR
    }

    class RateLimited(val retryAfterMs: Long?, detail: String) :
        GeminiException("Gemini rate limit / quota reached: $detail") {
        override val fallbackReason: FallbackReason = FallbackReason.RATE_LIMITED
        override val retryable: Boolean get() = true
    }

    class SafetyBlocked(val reasonCode: String) : GeminiException("Gemini blocked the content: $reasonCode") {
        override val fallbackReason: FallbackReason = FallbackReason.SAFETY_BLOCKED
        override val systemic: Boolean get() = false
    }

    class Timeout(cause: Throwable?) : GeminiException("Gemini request timed out", cause) {
        override val fallbackReason: FallbackReason = FallbackReason.TIMEOUT
        override val retryable: Boolean get() = true
    }

    class Network(cause: Throwable?) : GeminiException("Network error while calling Gemini", cause) {
        override val fallbackReason: FallbackReason = FallbackReason.NETWORK_ERROR
        override val retryable: Boolean get() = true
    }

    class Server(val httpCode: Int, detail: String) : GeminiException("Gemini server error ($httpCode): $detail") {
        override val fallbackReason: FallbackReason = FallbackReason.SERVER_ERROR
        override val retryable: Boolean get() = true
    }

    class BadRequest(val httpCode: Int, detail: String) : GeminiException("Gemini rejected the request ($httpCode): $detail") {
        override val fallbackReason: FallbackReason = FallbackReason.BAD_RESPONSE
        override val systemic: Boolean get() = httpCode == 404
    }

    class EmptyResponse : GeminiException("Gemini returned an empty response") {
        override val fallbackReason: FallbackReason = FallbackReason.BAD_RESPONSE
        override val systemic: Boolean get() = false
    }

    class MalformedResponse(detail: String, cause: Throwable? = null) :
        GeminiException("Gemini returned a malformed response: $detail", cause) {
        override val fallbackReason: FallbackReason = FallbackReason.BAD_RESPONSE
        override val systemic: Boolean get() = false
    }
}

data class GeminiCallOptions(
    val maxRetries: Int = 2,
    val timeoutMs: Long = 45_000,
    val baseBackoffMs: Long = 700,
    val maxBackoffMs: Long = 8_000,
    val temperature: Double = 0.2,
    val maxOutputTokens: Int = 8192,
    val chunkTokens: Int = 28_000,
    val thinkingBudget: Int? = 1024
)

sealed class GeminiPart {
    data class Text(val text: String) : GeminiPart()
    data class InlineData(val mimeType: String, val base64: String) : GeminiPart()
}

data class GeminiFunctionCall(val name: String, val args: JSONObject)

data class GeminiRequest(
    val systemInstruction: String?,
    val parts: List<GeminiPart>,
    val temperature: Double = 0.2,
    val maxOutputTokens: Int = 8192,
    val responseSchema: JSONObject? = null,
    val functionDeclarations: List<JSONObject> = emptyList(),
    val forceFunctionCall: Boolean = false,
    val thinkingBudget: Int? = null
)

data class GeminiResponse(
    val text: String,
    val functionCalls: List<GeminiFunctionCall>,
    val finishReason: String?
)
