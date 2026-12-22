package com.yusufteker.planora.server.security

import com.yusufteker.planora.server.AppConfig
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import java.util.Date
import java.security.SecureRandom
import java.util.Base64

/**
 * Responsible for generating Access Tokens (JWT) and Refresh Tokens.
 */
object TokenService {
    private val secret = AppConfig.jwtSecret
    private val issuer = AppConfig.jwtIssuer
    
    // Access token valid for 2 hours
    private const val ACCESS_TOKEN_EXPIRATION = 1000L * 60 * 60 * 2
    // Refresh token sliding window: valid for 30 days since last refresh
    const val REFRESH_TOKEN_EXPIRATION = 1000L * 60 * 60 * 24 * 30
    // Absolute maximum session lifetime: 90 days from initial login/register
    const val REFRESH_TOKEN_MAX_LIFETIME = 1000L * 60 * 60 * 24 * 90

    // SecureRandom instance for generating cryptographically strong refresh tokens
    private val secureRandom = SecureRandom()

    /**
     * Generates a signed JWT access token for the given user.
     * The token includes the userId as a claim so the server can identify the user.
     */
    fun generateAccessToken(userId: Int, email: String, role: String = "USER"): String {
        return JWT.create()
            .withAudience("planora-client")
            .withIssuer(issuer)
            .withClaim("userId", userId)
            .withClaim("email", email)
            .withClaim("role", role)
            .withExpiresAt(Date(System.currentTimeMillis() + ACCESS_TOKEN_EXPIRATION))
            .sign(Algorithm.HMAC256(secret))
    }

    /**
     * Generates a secure, random string to be used as a Refresh Token.
     * This token will be saved in the database.
     */
    fun generateRefreshToken(): String {
        // Generate 32 random bytes (256 bits) and return a URL-safe base64 token without padding.
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
