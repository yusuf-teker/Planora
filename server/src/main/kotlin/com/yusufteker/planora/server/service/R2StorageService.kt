package com.yusufteker.planora.server.service

import io.github.cdimascio.dotenv.Dotenv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Lightweight Cloudflare R2 (S3-compatible) storage client using AWS Signature Version 4.
 * Used for ephemeral low-resolution challenge workout proof photos that are automatically
 * deleted when a challenge round ends, completes, or is cancelled.
 */
object R2StorageService {

    private val dotenv = Dotenv.configure().ignoreIfMissing().load()

    private fun env(vararg keys: String): String? =
        keys.firstNotNullOfOrNull { key ->
            (System.getenv(key) ?: dotenv[key])?.trim()?.takeIf { it.isNotEmpty() }
        }

    private val accountId: String? get() = env("HT_R2_ACCOUNT_ID", "R2_ACCOUNT_ID")
    private val accessKeyId: String? get() = env("HT_R2_ACCESS_KEY_ID", "R2_ACCESS_KEY_ID")
    private val secretAccessKey: String? get() = env("HT_R2_SECRET_ACCESS_KEY", "R2_SECRET_ACCESS_KEY")
    private val bucketName: String? get() = env("HT_R2_BUCKET_NAME", "R2_BUCKET_NAME")
    private val publicBaseUrl: String? get() = env("HT_R2_PUBLIC_URL", "R2_PUBLIC_URL")?.trimEnd('/')

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    private val amzDateFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    private val dateStampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

    fun isConfigured(): Boolean =
        accountId != null &&
            accessKeyId != null &&
            secretAccessKey != null &&
            bucketName != null &&
            publicBaseUrl != null

    /**
     * Uploads a low-res JPEG workout proof photo to Cloudflare R2.
     * Deterministic object key per (challengeId, roundNumber, userId, date) ensures
     * retaking today's photo overwrites the previous object with zero orphan files.
     *
     * @return Pair(photoKey, publicPhotoUrlWithCacheBuster)
     */
    suspend fun uploadChallengePhoto(
        challengeId: String,
        roundNumber: Int,
        userId: Int,
        date: String,
        imageBytes: ByteArray,
        contentType: String = "image/jpeg"
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        val acc = accountId ?: throw IllegalStateException("R2_ACCOUNT_ID yapılandırılmamış.")
        val accessKey = accessKeyId ?: throw IllegalStateException("R2_ACCESS_KEY_ID yapılandırılmamış.")
        val secretKey = secretAccessKey ?: throw IllegalStateException("R2_SECRET_ACCESS_KEY yapılandırılmamış.")
        val bucket = bucketName ?: throw IllegalStateException("R2_BUCKET_NAME yapılandırılmamış.")
        val pubBase = publicBaseUrl ?: throw IllegalStateException("R2_PUBLIC_URL yapılandırılmamış.")

        val safeChallengeId = challengeId.replace(Regex("[^a-zA-Z0-9_-]"), "")
        val safeDate = date.replace(Regex("[^0-9-]"), "")
        val objectKey = "challenge-proofs/$safeChallengeId/r$roundNumber/${userId}_$safeDate.jpg"

        val host = "$acc.r2.cloudflarestorage.com"
        val canonicalUri = "/$bucket/$objectKey"
        val endpoint = "https://$host$canonicalUri"

        val now = ZonedDateTime.now(ZoneOffset.UTC)
        val amzDate = amzDateFormatter.format(now)
        val dateStamp = dateStampFormatter.format(now)
        val payloadHash = sha256Hex(imageBytes)

        val canonicalHeaders = buildString {
            append("content-type:").append(contentType).append('\n')
            append("host:").append(host).append('\n')
            append("x-amz-content-sha256:").append(payloadHash).append('\n')
            append("x-amz-date:").append(amzDate).append('\n')
        }
        val signedHeaders = "content-type;host;x-amz-content-sha256;x-amz-date"

        val authorization = buildSigV4Authorization(
            method = "PUT",
            canonicalUri = canonicalUri,
            canonicalHeaders = canonicalHeaders,
            signedHeaders = signedHeaders,
            payloadHash = payloadHash,
            amzDate = amzDate,
            dateStamp = dateStamp,
            accessKey = accessKey,
            secretKey = secretKey
        )

        val request = HttpRequest.newBuilder()
            .uri(URI.create(endpoint))
            .timeout(Duration.ofSeconds(20))
            .header("Content-Type", contentType)
            .header("x-amz-content-sha256", payloadHash)
            .header("x-amz-date", amzDate)
            .header("Authorization", authorization)
            .header("Cache-Control", "public, max-age=86400")
            .PUT(HttpRequest.BodyPublishers.ofByteArray(imageBytes))
            .build()

        val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            throw IllegalStateException("R2 upload failed (${response.statusCode()}): ${response.body().take(300)}")
        }

        val cacheBuster = System.currentTimeMillis()
        objectKey to "$pubBase/$objectKey?v=$cacheBuster"
    }

    /**
     * Deletes a single object from Cloudflare R2 by key. Best-effort; returns true on 2xx/404.
     */
    suspend fun deleteObject(objectKey: String): Boolean = withContext(Dispatchers.IO) {
        val acc = accountId ?: return@withContext false
        val accessKey = accessKeyId ?: return@withContext false
        val secretKey = secretAccessKey ?: return@withContext false
        val bucket = bucketName ?: return@withContext false

        val cleanKey = objectKey.trimStart('/')
        if (cleanKey.isBlank()) return@withContext false

        try {
            val host = "$acc.r2.cloudflarestorage.com"
            val canonicalUri = "/$bucket/$cleanKey"
            val endpoint = "https://$host$canonicalUri"

            val now = ZonedDateTime.now(ZoneOffset.UTC)
            val amzDate = amzDateFormatter.format(now)
            val dateStamp = dateStampFormatter.format(now)
            val payloadHash = sha256Hex(ByteArray(0))

            val canonicalHeaders = buildString {
                append("host:").append(host).append('\n')
                append("x-amz-content-sha256:").append(payloadHash).append('\n')
                append("x-amz-date:").append(amzDate).append('\n')
            }
            val signedHeaders = "host;x-amz-content-sha256;x-amz-date"

            val authorization = buildSigV4Authorization(
                method = "DELETE",
                canonicalUri = canonicalUri,
                canonicalHeaders = canonicalHeaders,
                signedHeaders = signedHeaders,
                payloadHash = payloadHash,
                amzDate = amzDate,
                dateStamp = dateStamp,
                accessKey = accessKey,
                secretKey = secretKey
            )

            val request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(15))
                .header("x-amz-content-sha256", payloadHash)
                .header("x-amz-date", amzDate)
                .header("Authorization", authorization)
                .DELETE()
                .build()

            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            val ok = response.statusCode() in 200..299 || response.statusCode() == 404
            if (!ok) {
                System.err.println("R2 delete failed for $cleanKey (${response.statusCode()}): ${response.body().take(200)}")
            }
            ok
        } catch (e: Exception) {
            System.err.println("R2 delete error for $cleanKey: ${e.message}")
            false
        }
    }

    /**
     * Deletes a batch of object keys from Cloudflare R2.
     */
    suspend fun deleteObjects(objectKeys: Collection<String>) {
        if (objectKeys.isEmpty() || !isConfigured()) return
        for (key in objectKeys.distinct()) {
            deleteObject(key)
        }
    }

    private fun buildSigV4Authorization(
        method: String,
        canonicalUri: String,
        canonicalHeaders: String,
        signedHeaders: String,
        payloadHash: String,
        amzDate: String,
        dateStamp: String,
        accessKey: String,
        secretKey: String
    ): String {
        val region = "auto"
        val service = "s3"
        val algorithm = "AWS4-HMAC-SHA256"

        val canonicalRequest = buildString {
            append(method).append('\n')
            append(canonicalUri).append('\n')
            append('\n') // empty canonical query string
            append(canonicalHeaders).append('\n')
            append(signedHeaders).append('\n')
            append(payloadHash)
        }

        val credentialScope = "$dateStamp/$region/$service/aws4_request"
        val stringToSign = buildString {
            append(algorithm).append('\n')
            append(amzDate).append('\n')
            append(credentialScope).append('\n')
            append(sha256Hex(canonicalRequest.toByteArray(Charsets.UTF_8)))
        }

        val signingKey = getSignatureKey(secretKey, dateStamp, region, service)
        val signature = hmacSha256(signingKey, stringToSign).toHex()

        return "$algorithm Credential=$accessKey/$credentialScope, SignedHeaders=$signedHeaders, Signature=$signature"
    }

    private fun getSignatureKey(key: String, dateStamp: String, regionName: String, serviceName: String): ByteArray {
        val kSecret = ("AWS4$key").toByteArray(Charsets.UTF_8)
        val kDate = hmacSha256(kSecret, dateStamp)
        val kRegion = hmacSha256(kDate, regionName)
        val kService = hmacSha256(kRegion, serviceName)
        return hmacSha256(kService, "aws4_request")
    }

    private fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(Charsets.UTF_8))
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
