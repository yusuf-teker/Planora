package com.yusufteker.planora.server.security

import at.favre.lib.crypto.bcrypt.BCrypt
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Handles password hashing (BCrypt) and fast cryptographic hashing (SHA-256)
 * for high-entropy tokens and scoped OTP verification codes.
 */
object HashingService {

    /**
     * Hashes a raw password with a cost factor of 12.
     */
    fun hashPassword(password: String): String {
        return BCrypt.withDefaults().hashToString(12, password.toCharArray())
    }

    /**
     * Verifies a raw password against an existing BCrypt hash.
     */
    fun verifyPassword(password: String, hash: String): Boolean {
        return BCrypt.verifyer().verify(password.toCharArray(), hash).verified
    }

    /**
     * Computes a lowercase hex SHA-256 digest (64 chars) for opaque high-entropy tokens
     * such as 256-bit refresh tokens so raw secrets are never persisted in the database.
     */
    fun hashToken(rawToken: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(rawToken.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Computes a context-bound SHA-256 digest for short OTP codes.
     * Including [scope] (e.g. `"reg:<email>"` or `"reset:<userId>"`) prevents
     * simple precomputed rainbow-table lookups of bare 6-digit codes.
     */
    fun hashOtp(scope: String, code: String): String {
        return hashToken("$scope:$code")
    }

    /**
     * Constant-time string comparison to avoid timing side-channel leaks.
     */
    fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(StandardCharsets.UTF_8),
            b.toByteArray(StandardCharsets.UTF_8)
        )
    }
}
