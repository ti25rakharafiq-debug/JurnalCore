package com.jurnalcore.ai.orchestrator

import com.jurnalcore.ai.gemini.GeminiCallOptions
import com.jurnalcore.ai.gemini.GeminiHealth
import com.jurnalcore.ai.gemini.GeminiKeyStore
import com.jurnalcore.ai.model.AiMode
import com.jurnalcore.ai.model.FallbackReason
import com.jurnalcore.ai.util.NetworkMonitor

data class OnlineDecision(
    val allowed: Boolean,
    val reason: FallbackReason?,
    val options: GeminiCallOptions
)

/**
 * Single place that decides whether a feature may use Gemini right now.
 * OFFLINE_ONLY never goes online; HYBRID_AUTO also honours the circuit breaker (instant local fallback);
 * ONLINE_PRIORITY always tries Gemini when a key and a network exist, with more retries and longer timeouts.
 */
class OnlineGate(
    private val keyStore: GeminiKeyStore,
    private val network: NetworkMonitor,
    val health: GeminiHealth
) {

    fun optionsFor(mode: AiMode): GeminiCallOptions = when (mode) {
        AiMode.ONLINE_PRIORITY -> GeminiCallOptions(maxRetries = 3, timeoutMs = 90_000)
        else -> GeminiCallOptions(maxRetries = 1, timeoutMs = 25_000)
    }

    fun decide(): OnlineDecision {
        val mode = keyStore.mode()
        val options = optionsFor(mode)
        return when {
            mode == AiMode.OFFLINE_ONLY -> OnlineDecision(false, null, options)
            !keyStore.hasApiKey() -> OnlineDecision(false, FallbackReason.NO_API_KEY, options)
            !network.isOnline() -> OnlineDecision(false, FallbackReason.NO_NETWORK, options)
            mode == AiMode.HYBRID_AUTO && health.isOpen() ->
                OnlineDecision(false, health.openReason() ?: FallbackReason.COOLDOWN, options)
            else -> OnlineDecision(true, null, options)
        }
    }
}
