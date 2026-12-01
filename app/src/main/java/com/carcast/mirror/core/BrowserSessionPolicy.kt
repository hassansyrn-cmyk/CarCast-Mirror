package com.carcast.mirror.core

import java.security.SecureRandom

enum class BrowserApproval { WAITING, APPROVAL_REQUIRED, APPROVED, REJECTED, EXPIRED }

class BrowserSessionPolicy(
    private val ttlMs: Long = 120_000L,
    private val now: () -> Long = { System.currentTimeMillis() }
) {
    constructor(now: () -> Long) : this(120_000L, now)

    val token: String = ByteArray(24).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
    private var expiresAt = now() + ttlMs
    var approval: BrowserApproval = BrowserApproval.WAITING
        private set
    private var client: String? = null

    /** Extends waiting window before any client has locked or finished approval. */
    fun renewIfWaiting() {
        if (client == null && approval == BrowserApproval.WAITING) {
            expiresAt = now() + ttlMs
        }
    }

    fun authorize(candidate: String): Boolean {
        if (now() >= expiresAt) {
            approval = BrowserApproval.EXPIRED
            return false
        }
        if (client != null && client != candidate) return false
        client = candidate
        if (approval != BrowserApproval.APPROVED) {
            approval = BrowserApproval.APPROVAL_REQUIRED
        }
        return true
    }

    fun approve(allow: Boolean): Boolean {
        if (now() >= expiresAt) {
            approval = BrowserApproval.EXPIRED
            return false
        }
        approval = if (allow) BrowserApproval.APPROVED else BrowserApproval.REJECTED
        return allow
    }

    fun valid(candidate: String) = now() < expiresAt && client == candidate && approval == BrowserApproval.APPROVED
    fun expiresAtMs() = expiresAt
}
