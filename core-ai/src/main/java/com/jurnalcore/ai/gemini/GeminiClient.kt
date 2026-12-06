package com.jurnalcore.ai.gemini

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.random.Random

class GeminiClient(
    private val keyStore: GeminiKeyStore,
    private val baseHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta"
) {

    fun isConfigured(): Boolean = keyStore.hasApiKey()

    suspend fun generateText(
        prompt: String,
        systemInstruction: String? = null,
        options: GeminiCallOptions = GeminiCallOptions()
    ): String {
        val r = generate(
            GeminiRequest(
                systemInstruction = systemInstruction,
                parts = listOf(GeminiPart.Text(prompt)),
                temperature = options.temperature,
                maxOutputTokens = options.maxOutputTokens,
                thinkingBudget = options.thinkingBudget
            ),
            options
        )
        val text = r.text.trim()
        if (text.isEmpty()) throw GeminiException.EmptyResponse()
        return text
    }

    suspend fun generateJson(
        prompt: String,
        systemInstruction: String?,
        schema: JSONObject,
        options: GeminiCallOptions = GeminiCallOptions()
    ): JSONObject {
        val r = generate(
            GeminiRequest(
                systemInstruction = systemInstruction,
                parts = listOf(GeminiPart.Text(prompt)),
                temperature = options.temperature,
                maxOutputTokens = options.maxOutputTokens,
                responseSchema = schema,
                thinkingBudget = options.thinkingBudget
            ),
            options
        )
        return parseJson(r.text)
    }

    suspend fun generateWithTools(
        systemInstruction: String?,
        parts: List<GeminiPart>,
        functionDeclarations: List<JSONObject>,
        options: GeminiCallOptions = GeminiCallOptions()
    ): GeminiResponse = generate(
        GeminiRequest(
            systemInstruction = systemInstruction,
            parts = parts,
            temperature = 0.0,
            maxOutputTokens = 2048,
            functionDeclarations = functionDeclarations,
            forceFunctionCall = true,
            thinkingBudget = options.thinkingBudget
        ),
        options
    )

    suspend fun validateApiKey(options: GeminiCallOptions = GeminiCallOptions(maxRetries = 0, timeoutMs = 15_000)): Result<Unit> =
        try {
            generateText("Reply with the single word: ok", null, options.copy(maxOutputTokens = 64, thinkingBudget = 0))
            Result.success(Unit)
        } catch (e: GeminiException) {
            Result.failure(e)
        }

    suspend fun generate(request: GeminiRequest, options: GeminiCallOptions): GeminiResponse {
        val body = buildBody(request).toString()
        val raw = postWithRetry(keyStore.modelId(), body, options)
        return parseResponse(raw)
    }

    private fun buildBody(request: GeminiRequest): JSONObject {
        val root = JSONObject()
        request.systemInstruction?.let {
            root.put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", it)))
            )
        }
        val parts = JSONArray()
        for (p in request.parts) {
            parts.put(
                when (p) {
                    is GeminiPart.Text -> JSONObject().put("text", p.text)
                    is GeminiPart.InlineData -> JSONObject().put(
                        "inline_data",
                        JSONObject().put("mime_type", p.mimeType).put("data", p.base64)
                    )
                }
            )
        }
        root.put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))

        val gen = JSONObject()
            .put("temperature", request.temperature)
            .put("maxOutputTokens", request.maxOutputTokens)
        request.responseSchema?.let {
            gen.put("responseMimeType", "application/json").put("responseSchema", it)
        }
        val budget = request.thinkingBudget
        if (budget != null && keyStore.modelId().contains("2.5")) {
            gen.put("thinkingConfig", JSONObject().put("thinkingBudget", budget))
        }
        root.put("generationConfig", gen)

        val safety = JSONArray()
        for (cat in listOf(
            "HARM_CATEGORY_HARASSMENT",
            "HARM_CATEGORY_HATE_SPEECH",
            "HARM_CATEGORY_SEXUALLY_EXPLICIT",
            "HARM_CATEGORY_DANGEROUS_CONTENT"
        )) {
            safety.put(JSONObject().put("category", cat).put("threshold", "BLOCK_ONLY_HIGH"))
        }
        root.put("safetySettings", safety)

        if (request.functionDeclarations.isNotEmpty()) {
            root.put(
                "tools",
                JSONArray().put(JSONObject().put("functionDeclarations", JSONArray(request.functionDeclarations)))
            )
            root.put(
                "toolConfig",
                JSONObject().put(
                    "functionCallingConfig",
                    JSONObject().put("mode", if (request.forceFunctionCall) "ANY" else "AUTO")
                )
            )
        }
        return root
    }

    private suspend fun postWithRetry(model: String, body: String, options: GeminiCallOptions): String {
        var attempt = 0
        while (true) {
            try {
                return post(model, body, options)
            } catch (e: GeminiException) {
                if (!e.retryable || attempt >= options.maxRetries) throw e
                if (e is GeminiException.RateLimited && (e.retryAfterMs ?: 0L) > options.maxBackoffMs) throw e
                val exp = options.baseBackoffMs * (1L shl attempt.coerceAtMost(6))
                val serverHint = (e as? GeminiException.RateLimited)?.retryAfterMs ?: 0L
                val wait = maxOf(exp, serverHint).coerceAtMost(options.maxBackoffMs) + Random.nextLong(0, 250)
                delay(wait)
                attempt++
            }
        }
    }

    private suspend fun post(model: String, body: String, options: GeminiCallOptions): String {
        val key = keyStore.apiKey()
        if (key.isEmpty()) throw GeminiException.MissingApiKey()
        val safeModel = model.removePrefix("models/")
        val request = Request.Builder()
            .url("$baseUrl/models/$safeModel:generateContent")
            .header("x-goog-api-key", key)
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        val client = baseHttp.newBuilder().callTimeout(options.timeoutMs, TimeUnit.MILLISECONDS).build()

        val response = try {
            client.newCall(request).await()
        } catch (e: InterruptedIOException) {
            throw GeminiException.Timeout(e)
        } catch (e: IOException) {
            throw GeminiException.Network(e)
        }

        val code = response.code
        val retryAfterHeader = response.header("Retry-After")
        val text = try {
            response.use { it.body?.string().orEmpty() }
        } catch (e: InterruptedIOException) {
            throw GeminiException.Timeout(e)
        } catch (e: IOException) {
            throw GeminiException.Network(e)
        }

        if (code in 200..299) return text

        val detail = errorMessage(text)
        throw when {
            code == 429 -> GeminiException.RateLimited(retryAfterMs(retryAfterHeader, text), detail)
            code == 401 || code == 403 -> GeminiException.Auth(code, detail)
            code == 400 && (detail.contains("API key", true) || text.contains("API_KEY_INVALID")) ->
                GeminiException.Auth(code, detail)
            code >= 500 -> GeminiException.Server(code, detail)
            else -> GeminiException.BadRequest(code, detail)
        }
    }

    private fun errorMessage(body: String): String =
        try {
            JSONObject(body).optJSONObject("error")?.optString("message").orEmpty().ifBlank { body.take(200) }
        } catch (e: JSONException) {
            body.take(200)
        }

    private fun retryAfterMs(header: String?, body: String): Long? {
        header?.trim()?.toDoubleOrNull()?.let { return (it * 1000).toLong() }
        val m = Regex("\"retryDelay\"\\s*:\\s*\"(\\d+(?:\\.\\d+)?)s\"").find(body)
        return m?.groupValues?.get(1)?.toDoubleOrNull()?.let { (it * 1000).toLong() }
    }

    private fun parseResponse(raw: String): GeminiResponse {
        val root = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            throw GeminiException.MalformedResponse("invalid JSON envelope", e)
        }
        val block = root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
        if (block.isNotEmpty()) throw GeminiException.SafetyBlocked(block)

        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) throw GeminiException.EmptyResponse()
        val cand = candidates.getJSONObject(0)
        val finish = cand.optString("finishReason").ifEmpty { null }

        val text = StringBuilder()
        val calls = ArrayList<GeminiFunctionCall>()
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.optBoolean("thought", false)) continue
                if (part.has("text")) text.append(part.optString("text"))
                part.optJSONObject("functionCall")?.let {
                    calls.add(GeminiFunctionCall(it.optString("name"), it.optJSONObject("args") ?: JSONObject()))
                }
            }
        }

        if (text.isBlank() && calls.isEmpty()) {
            when (finish) {
                "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "RECITATION" ->
                    throw GeminiException.SafetyBlocked(finish)
                "MAX_TOKENS" -> throw GeminiException.MalformedResponse("output truncated (MAX_TOKENS)")
                else -> throw GeminiException.EmptyResponse()
            }
        }
        if (finish == "MAX_TOKENS" && text.isNotBlank() && calls.isEmpty()) {
            throw GeminiException.MalformedResponse("output truncated (MAX_TOKENS)")
        }
        return GeminiResponse(text.toString(), calls, finish)
    }

    private fun parseJson(text: String): JSONObject {
        var t = text.trim()
        if (t.startsWith("```")) {
            t = t.removePrefix("```json").removePrefix("```JSON").removePrefix("```").removeSuffix("```").trim()
        }
        return try {
            JSONObject(t)
        } catch (e: JSONException) {
            throw GeminiException.MalformedResponse("response is not valid JSON", e)
        }
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
    })
}
