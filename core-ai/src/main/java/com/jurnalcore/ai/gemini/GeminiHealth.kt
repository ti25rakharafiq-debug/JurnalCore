package com.jurnalcore.ai.gemini

import com.jurnalcore.ai.model.FallbackReason

class GeminiHealth {

    private val lock = Any()
    private var failures = 0
    private var openUntil = 0L
    private var reason: FallbackReason? = null

    fun isOpen(): Boolean = synchronized(lock) { System.currentTimeMillis() < openUntil }

    fun openReason(): FallbackReason? = synchronized(lock) {
        if (System.currentTimeMillis() < openUntil) reason else null
    }

    fun onSuccess() = synchronized(lock) {
        failures = 0
        openUntil = 0L
        reason = null
    }

    fun reset() = onSuccess()

    fun onFailure(e: GeminiException) = synchronized(lock) {
        val now = System.currentTimeMillis()
        when (e) {
            is GeminiException.RateLimited -> {
                val wait = (e.retryAfterMs ?: 60_000L).coerceIn(5_000L, 10 * 60_000L)
                openUntil = now + wait
                reason = e.fallbackReason
            }
            is GeminiException.Auth, is GeminiException.MissingApiKey -> {
                openUntil = now + 5 * 60_000L
                reason = e.fallbackReason
            }
            is GeminiException.Network, is GeminiException.Timeout, is GeminiException.Server -> {
                failures++
                if (failures >= 2) {
                    val shift = (failures - 2).coerceAtMost(4)
                    openUntil = now + (30_000L * (1L shl shift)).coerceAtMost(300_000L)
                    reason = e.fallbackReason
                }
            }
            else -> Unit
        }
    }
}
