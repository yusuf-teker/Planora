package com.yusufteker.planora.server.routes

import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.RefreshTokenEntity
import com.yusufteker.planora.server.database.tables.RefreshTokensTable
import com.yusufteker.planora.server.database.tables.UserEntity
import com.yusufteker.planora.server.database.tables.UsersTable
import com.yusufteker.planora.server.database.tables.isPremiumActive
import com.yusufteker.planora.server.security.HashingService
import com.yusufteker.planora.server.security.TokenService
import com.yusufteker.planora.server.service.EmailService
import com.yusufteker.planora.server.util.respondError
import com.yusufteker.planora.shared.api.ApiErrorCode
import com.yusufteker.planora.shared.api.AuthRequest
import com.yusufteker.planora.shared.api.AuthResponse
import com.yusufteker.planora.shared.api.RefreshTokenRequest
import com.yusufteker.planora.shared.api.RegisterRequest
import com.yusufteker.planora.shared.validation.validate
import com.yusufteker.planora.shared.validation.sanitize
import com.yusufteker.planora.server.plugins.AUTH_RATE_LIMIT
import com.yusufteker.planora.server.plugins.EMAIL_OTP_RATE_LIMIT
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.*
import com.yusufteker.planora.server.database.tables.FcmTokensTable
import com.yusufteker.planora.shared.api.LogoutRequest
import io.ktor.server.request.receiveNullable
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.lowerCase
import java.security.SecureRandom
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private val otpSecureRandom = SecureRandom()
private const val MAX_OTP_ATTEMPTS = 5
private const val MAX_PROFILE_NAME_LENGTH = 100
private const val MAX_AVATAR_ID_LENGTH = 50
private val AVATAR_ID_REGEX = Regex("^[a-zA-Z0-9_-]+$")

private fun generateSecureOtp(): String = (100000 + otpSecureRandom.nextInt(900000)).toString()



/**
 * Defines all Authentication endpoints.
 */
fun Route.authRoutes() {
    route("/auth") {
        
        // --- 0. SEND REGISTER CODE ENDPOINT (Protected by OTP Rate Limit) ---
        rateLimit(EMAIL_OTP_RATE_LIMIT) { // rate limit katmanı eklendi
            post("/send-register-code") {
                val request = call.receive<com.yusufteker.planora.shared.api.SendRegisterCodeRequest>().sanitize()
                request.validate()
                val cleanEmail = request.email
                val cleanUsername = request.username

            val existingUser = dbQuery {
                UserEntity.find { 
                    (UsersTable.email.lowerCase() eq cleanEmail) or (UsersTable.username.lowerCase() eq cleanUsername)
                }.firstOrNull()
            }
            if (existingUser != null) {
                if (existingUser.email.equals(cleanEmail, ignoreCase = true)) {
                    call.respondError(HttpStatusCode.Conflict, ApiErrorCode.EMAIL_IN_USE, "Email already in use")
                } else {
                    call.respondError(HttpStatusCode.Conflict, ApiErrorCode.USERNAME_IN_USE, "Username already in use")
                }
                return@post
            }

            val verificationCode = generateSecureOtp()
            val verificationCodeHash = HashingService.hashOtp("reg:$cleanEmail", verificationCode)
            val expiresAt = Instant.now().plus(java.time.Duration.ofMinutes(15))

            dbQuery {
                com.yusufteker.planora.server.database.tables.EmailVerificationTokenEntity.find {
                    com.yusufteker.planora.server.database.tables.EmailVerificationTokensTable.email eq cleanEmail
                }.forEach { it.delete() }

                com.yusufteker.planora.server.database.tables.EmailVerificationTokenEntity.new {
                    this.email = cleanEmail
                    this.token = verificationCodeHash
                    this.failedAttempts = 0
                    this.expiresAt = expiresAt
                    this.createdAt = Instant.now()
                }
            }

            val isHealthTrack = call.request.headers["X-App-Source"].equals("healthtrack", ignoreCase = true) ||
                call.request.queryParameters["app"].equals("healthtrack", ignoreCase = true)

            CoroutineScope(Dispatchers.IO).launch {
                EmailService.sendRegistrationVerificationEmail(cleanEmail, verificationCode, isHealthTrack)
            }

                call.respond(HttpStatusCode.OK, mapOf("message" to "Verification code sent to email"))
            }
        }

        // --- AUTH ACTION ENDPOINTS (Protected by Auth Rate Limit) ---
        rateLimit(AUTH_RATE_LIMIT) {
            // --- 1. REGISTER ENDPOINT ---
            post("/register") { // auth/register geldiğinde
                val request = call.receive<RegisterRequest>().sanitize()
                request.validate()
                val cleanEmail = request.email
                val cleanUsername = request.username

            // Veritabanında email veya username daha önce alınmış mı kontrol ediyoruz.
            val existingUser = dbQuery {
                UserEntity.find { 
                    (UsersTable.email.lowerCase() eq cleanEmail) or (UsersTable.username.lowerCase() eq cleanUsername)
                }.firstOrNull()
            }
            if (existingUser != null) {
                if (existingUser.email.equals(cleanEmail, ignoreCase = true)) {
                    call.respondError(HttpStatusCode.Conflict, ApiErrorCode.EMAIL_IN_USE, "Email already in use")
                } else {
                    call.respondError(HttpStatusCode.Conflict, ApiErrorCode.USERNAME_IN_USE, "Username already in use")
                }
                return@post
            }

            // Doğrulama kodunu kontrol ediyoruz (SHA-256 hash + DB tabanlı deneme sayacı).
            val regScope = "reg:$cleanEmail"
            val candidateCodeHash = HashingService.hashOtp(regScope, request.code)
            val tokenEntity = dbQuery {
                com.yusufteker.planora.server.database.tables.EmailVerificationTokenEntity.find {
                    com.yusufteker.planora.server.database.tables.EmailVerificationTokensTable.email eq cleanEmail
                }.firstOrNull()
            }

            if (tokenEntity == null || !HashingService.constantTimeEquals(tokenEntity.token, candidateCodeHash)) {
                if (tokenEntity != null) {
                    dbQuery {
                        val nextAttempts = tokenEntity.failedAttempts + 1
                        if (nextAttempts >= MAX_OTP_ATTEMPTS) {
                            tokenEntity.delete()
                        } else {
                            tokenEntity.failedAttempts = nextAttempts
                        }
                    }
                }
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.INVALID_VERIFICATION_CODE, "Invalid verification code")
                return@post
            }

            if (tokenEntity.expiresAt.isBefore(Instant.now())) {
                dbQuery { tokenEntity.delete() }
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.EXPIRED_VERIFICATION_CODE, "Expired verification code")
                return@post
            }

            // Güvenlik: Gelen düz metin şifreyi BCrypt ile hashliyoruz.
            val hashedPassword = HashingService.hashPassword(request.password)
            
            // Veritabanına yeni bir kullanıcı kaydediyoruz.
            val newUser = dbQuery {
                tokenEntity.delete() // Kullanılan token'ı sil
                UserEntity.new {
                    name = request.name
                    username = request.username
                    email = request.email
                    passwordHash = hashedPassword
                    createdAt = Instant.now()
                }
            }

            // Kayıt olan kullanıcı için hemen yetkilendirme (Access) ve yenileme (Refresh) token'ları üretiyoruz.
            val accessToken = TokenService.generateAccessToken(newUser.id.value, newUser.email, newUser.role)
            val refreshToken = TokenService.generateRefreshToken()

            // Refresh token'ın sadece SHA-256 hash'ini veritabanına kaydediyoruz.
            val refreshTokenHash = HashingService.hashToken(refreshToken)
            dbQuery {
                RefreshTokenEntity.new {
                    user = newUser
                    token = refreshTokenHash
                    expiresAt = Instant.now().plusMillis(TokenService.REFRESH_TOKEN_EXPIRATION)
                    createdAt = Instant.now()
                }
            }

            // Kayıt olan kullanıcıya hoş geldin e-postasını arka planda gönderiyoruz.
            val isHealthTrack = call.request.headers["X-App-Source"].equals("healthtrack", ignoreCase = true) ||
                call.request.queryParameters["app"].equals("healthtrack", ignoreCase = true)
            CoroutineScope(Dispatchers.IO).launch {
                EmailService.sendWelcomeEmail(newUser.email, newUser.name, isHealthTrack)
            }

            // İşlem başarılı! Uygulamaya token'ları ve kullanıcı bilgilerini dönüyoruz.
            val (isPrem, premUntil) = dbQuery { newUser.isPremiumActive() to newUser.premiumUntil?.toString() }
            call.respond(HttpStatusCode.Created, AuthResponse(accessToken, refreshToken, newUser.id.value, newUser.name, newUser.username, newUser.avatarId, newUser.profileImageUrl, isPremium = isPrem, premiumUntil = premUntil, role = newUser.role))
        }

            // --- 2. LOGIN ENDPOINT ---
            post("/login") {
                val request = call.receive<AuthRequest>().sanitize()
                request.validate()

            // Veritabanından identifier'a (email veya username) göre kullanıcıyı arıyoruz.
            val user = dbQuery {
                UserEntity.find { 
                    (UsersTable.email eq request.identifier) or (UsersTable.username eq request.identifier)
                }.firstOrNull()
            }

            // Kullanıcı yoksa veya uygulamanın gönderdiği şifrenin hash'i DB'deki hash ile eşleşmiyorsa hata dönüyoruz.
            if (user == null || !HashingService.verifyPassword(request.password, user.passwordHash)) {
                call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.INVALID_CREDENTIALS, "Invalid credentials")
                return@post
            }
            // email ve şifre doğru ise token üretiyoruz ve kullanıcıya dönüyoruz.
            val accessToken = TokenService.generateAccessToken(user.id.value, user.email, user.role)
            val refreshToken = TokenService.generateRefreshToken()

            // Refresh token'ın sadece SHA-256 hash'ini veritabanına kaydediyoruz.
            val refreshTokenHash = HashingService.hashToken(refreshToken)
            dbQuery {
                RefreshTokenEntity.new {
                    this.user = user
                    token = refreshTokenHash
                    expiresAt = Instant.now().plusMillis(TokenService.REFRESH_TOKEN_EXPIRATION)
                    createdAt = Instant.now()
                }
            }
            // İşlem başarılı! Uygulamaya token'ları ve kullanıcı bilgilerini dönüyoruz.
            val (isPrem, premUntil) = dbQuery { user.isPremiumActive() to user.premiumUntil?.toString() }
            call.respond(HttpStatusCode.OK, AuthResponse(accessToken, refreshToken, user.id.value, user.name, user.username, user.avatarId, user.profileImageUrl, isPremium = isPrem, premiumUntil = premUntil, role = user.role))
        }
    }

        // --- 3. REFRESH TOKEN ENDPOINT ---
        // Uygulamadaki Access Token (2 saat) süresi dolduğunda, uygulama otomatik olarak (Ktor Auth Plugin ile) bu endpoint'e gelir.
        post("/refresh") {
            val request = call.receive<RefreshTokenRequest>()
            val incomingHash = HashingService.hashToken(request.refreshToken)
            val now = Instant.now()

            // Client -> Server: Refresh Token gönderir. Server hash'ini veritabanında arar.
            val refreshTokenEntity = dbQuery {
                RefreshTokenEntity.find { RefreshTokensTable.token eq incomingHash }.firstOrNull()
            }

            if (refreshTokenEntity == null) {
                call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.INVALID_REFRESH_TOKEN, "Invalid or expired refresh token")
                return@post
            }

            val absoluteExpiresAt = refreshTokenEntity.createdAt.plusMillis(TokenService.REFRESH_TOKEN_MAX_LIFETIME)
            if (refreshTokenEntity.expiresAt.isBefore(now) || absoluteExpiresAt.isBefore(now)) {
                dbQuery { refreshTokenEntity.delete() }
                call.respondError(HttpStatusCode.Unauthorized, ApiErrorCode.INVALID_REFRESH_TOKEN, "Invalid or expired refresh token")
                return@post
            }

            // Token geçerli ise, ilişkili kullanıcıyı buluyoruz.
            val user = dbQuery { refreshTokenEntity.user }

            // Eski token geçerli olduğu için kullanıcıya yeni access token veriyoruz.
            val newAccessToken = TokenService.generateAccessToken(user.id.value, user.email, user.role)

            dbQuery {
                // Eşzamanlı isteklerde 401 önlemek için sliding window kullanıyoruz,
                // ancak oturum süresini createdAt + 90 gün mutlak üst sınırıyla (absoluteExpiresAt) kısıtlıyoruz.
                val slidingExpiresAt = now.plusMillis(TokenService.REFRESH_TOKEN_EXPIRATION)
                refreshTokenEntity.expiresAt = if (slidingExpiresAt.isBefore(absoluteExpiresAt)) slidingExpiresAt else absoluteExpiresAt
            }

            // İşlem başarılı! Uygulamaya yeni token'ları ve kullanıcı bilgilerini dönüyoruz.
            val (isPrem, premUntil) = dbQuery { user.isPremiumActive() to user.premiumUntil?.toString() }
            call.respond(HttpStatusCode.OK, AuthResponse(newAccessToken, request.refreshToken, user.id.value, user.name, user.username, user.avatarId, user.profileImageUrl, isPrem, premUntil, role = user.role))
        }

        // --- 3.5. LOGOUT ENDPOINT (Token Revocation) ---
        post("/logout") {
            val request = call.receiveNullable<LogoutRequest>()
            val refreshToken = request?.refreshToken
            val fcmToken = request?.fcmToken

            dbQuery {
                if (!refreshToken.isNullOrBlank()) {
                    val tokenHash = HashingService.hashToken(refreshToken)
                    RefreshTokensTable.deleteWhere { token eq tokenHash }
                }
                if (!fcmToken.isNullOrBlank()) {
                    FcmTokensTable.deleteWhere { token eq fcmToken }
                }
            }

            call.respond(HttpStatusCode.OK, mapOf("message" to "Logged out successfully"))
        }

        // --- 4. FORGOT PASSWORD ENDPOINT (Protected by OTP Rate Limit) ---
        rateLimit(EMAIL_OTP_RATE_LIMIT) {
            post("/forgot-password") {
                val request = call.receive<com.yusufteker.planora.shared.api.ForgotPasswordRequest>().sanitize()
                request.validate()
                val cleanEmail = request.email
            
            val user = dbQuery {
                UserEntity.find { UsersTable.email.lowerCase() eq cleanEmail }.firstOrNull()
            }

            // Güvenlik: Kullanıcı bulunamazsa da aynı mesajı dönerek e-posta keşfini (enumeration) engelliyoruz.
            if (user != null) {
                // 6 haneli güvenli rastgele OTP kodu üret, DB'de sadece scope'lu SHA-256 hash'ini sakla
                val resetCode = generateSecureOtp()
                val resetCodeHash = HashingService.hashOtp("reset:${user.id.value}", resetCode)
                val expiresAt = Instant.now().plus(java.time.Duration.ofMinutes(15))

                dbQuery {
                    // Kullanıcının daha önceki aktif reset token'larını temizle
                    com.yusufteker.planora.server.database.tables.PasswordResetTokenEntity.find {
                        com.yusufteker.planora.server.database.tables.PasswordResetTokensTable.userId eq user.id.value
                    }.forEach { it.delete() }

                    // Yeni token kaydet
                    com.yusufteker.planora.server.database.tables.PasswordResetTokenEntity.new {
                        this.user = user
                        this.token = resetCodeHash
                        this.failedAttempts = 0
                        this.expiresAt = expiresAt
                        this.createdAt = Instant.now()
                    }
                }

                // E-posta gönderimini arka planda (asenkron) yapıyoruz ki mobil uygulama beklemede (loading) kalmasın
                val isHealthTrack = call.request.headers["X-App-Source"].equals("healthtrack", ignoreCase = true) ||
                    call.request.queryParameters["app"].equals("healthtrack", ignoreCase = true)
                CoroutineScope(Dispatchers.IO).launch {
                    EmailService.sendPasswordResetEmail(user.email, resetCode, isHealthTrack)
                }
            }

                call.respond(HttpStatusCode.OK, mapOf("message" to "If an account with this email exists, a password reset code has been sent."))
            }
        }

        // --- 5. VERIFY RESET CODE & 6. RESET PASSWORD (Protected by Auth Rate Limit) ---
        rateLimit(AUTH_RATE_LIMIT) {
            // --- 5. VERIFY RESET CODE ENDPOINT ---
            post("/verify-reset-code") {
                val request = call.receive<com.yusufteker.planora.shared.api.VerifyResetCodeRequest>().sanitize()
                request.validate()
                val cleanEmail = request.email
            
            val user = dbQuery {
                UserEntity.find { UsersTable.email.lowerCase() eq cleanEmail }.firstOrNull()
            }

            if (user == null) {
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.INVALID_RESET_CODE, "Invalid reset code or email")
                return@post
            }

            val candidateResetHash = HashingService.hashOtp("reset:${user.id.value}", request.code)
            val resetTokenEntity = dbQuery {
                com.yusufteker.planora.server.database.tables.PasswordResetTokenEntity.find {
                    com.yusufteker.planora.server.database.tables.PasswordResetTokensTable.userId eq user.id.value
                }.firstOrNull()
            }

            if (resetTokenEntity == null || !HashingService.constantTimeEquals(resetTokenEntity.token, candidateResetHash)) {
                if (resetTokenEntity != null) {
                    dbQuery {
                        val nextAttempts = resetTokenEntity.failedAttempts + 1
                        if (nextAttempts >= MAX_OTP_ATTEMPTS) {
                            resetTokenEntity.delete()
                        } else {
                            resetTokenEntity.failedAttempts = nextAttempts
                        }
                    }
                }
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.EXPIRED_RESET_CODE, "Invalid or expired reset code")
                return@post
            }

            if (resetTokenEntity.expiresAt.isBefore(Instant.now())) {
                dbQuery { resetTokenEntity.delete() }
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.EXPIRED_RESET_CODE, "Invalid or expired reset code")
                return@post
            }

            call.respond(HttpStatusCode.OK, mapOf("message" to "Code verified successfully"))
        }

            // --- 6. RESET PASSWORD ENDPOINT ---
            post("/reset-password") {
                val request = call.receive<com.yusufteker.planora.shared.api.ResetPasswordRequest>().sanitize()
                request.validate()
                val cleanEmail = request.email

            val user = dbQuery {
                UserEntity.find { UsersTable.email.lowerCase() eq cleanEmail }.firstOrNull()
            }

            if (user == null) {
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.INVALID_RESET_CODE, "Invalid reset code or email")
                return@post
            }

            val candidateResetHash = HashingService.hashOtp("reset:${user.id.value}", request.code)
            val resetTokenEntity = dbQuery {
                com.yusufteker.planora.server.database.tables.PasswordResetTokenEntity.find {
                    com.yusufteker.planora.server.database.tables.PasswordResetTokensTable.userId eq user.id.value
                }.firstOrNull()
            }

            if (resetTokenEntity == null || !HashingService.constantTimeEquals(resetTokenEntity.token, candidateResetHash)) {
                if (resetTokenEntity != null) {
                    dbQuery {
                        val nextAttempts = resetTokenEntity.failedAttempts + 1
                        if (nextAttempts >= MAX_OTP_ATTEMPTS) {
                            resetTokenEntity.delete()
                        } else {
                            resetTokenEntity.failedAttempts = nextAttempts
                        }
                    }
                }
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.EXPIRED_RESET_CODE, "Invalid or expired reset code")
                return@post
            }

            if (resetTokenEntity.expiresAt.isBefore(Instant.now())) {
                dbQuery { resetTokenEntity.delete() }
                call.respondError(HttpStatusCode.BadRequest, ApiErrorCode.EXPIRED_RESET_CODE, "Invalid or expired reset code")
                return@post
            }

            // Yeni şifreyi BCrypt ile hashle ve güncelle
            val newHashedPassword = HashingService.hashPassword(request.newPassword)
            dbQuery {
                user.passwordHash = newHashedPassword
                resetTokenEntity.delete() // Kullanılan token'ı sil
                // Şifre sıfırlandığı için bu kullanıcının tüm açık oturumlarını (Refresh Token) geçersiz kıl
                RefreshTokensTable.deleteWhere { userId eq user.id.value }
            }

                call.respond(HttpStatusCode.OK, mapOf("message" to "Password reset successfully"))
            }
        }

        // --- 7. PROTECTED ENDPOINT (Sadece giriş yapmış kullanıcılar girebilir) ---

        // `authenticate("auth-jwt")` bloğu, Security.kt içerisinde ayarladığımız kuralı çalıştırır.
        // Gelen Header'da "Bearer <token>" yoksa Ktor otomatik olarak 401 Unauthorized döner, aşağıdaki kod hiç çalışmaz.
        authenticate("auth-jwt") {
            get("/me") {

                //GET /auth/me
                //Authorization: Bearer eyJhbGciOi...
                //Client tarafından gönderilen token'ı Ktor otomatik olarak doğrular. Token geçersizse 401 döner.

                // Token doğrulandıysa içindeki şifreli veriyi (Payload) okuyabiliriz.
                //JWTPrincipal( // Token içinde userId ve email var. Bunları okuyabiliriz.
                //    payload = {
                //        userId = 1,
                //        email = "yusuf@gmail.com"
                //    }
                //)
                val principal = call.principal<JWTPrincipal>()


                val userId = principal?.payload?.getClaim("userId")?.asInt()

                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized)
                    return@get
                }

                val userStats = dbQuery {
                    val user = UserEntity.findById(userId) ?: return@dbQuery null
                    
                    val followersCount = com.yusufteker.planora.server.database.tables.FollowerEntity.find { com.yusufteker.planora.server.database.tables.FollowersTable.followedId eq userId }.count().toInt()
                    val followingCount = com.yusufteker.planora.server.database.tables.FollowerEntity.find { com.yusufteker.planora.server.database.tables.FollowersTable.followerId eq userId }.count().toInt()
                    val postsCount = com.yusufteker.planora.server.database.tables.PostEntity.find { com.yusufteker.planora.server.database.tables.PostsTable.authorId eq userId }.count().toInt()

                    com.yusufteker.planora.shared.api.UserProfileResponse(
                        id = user.id.value,
                        name = user.name,
                        username = user.username,
                        email = user.email,
                        avatarId = user.avatarId,
                        followersCount = followersCount,
                        followingCount = followingCount,
                        postsCount = postsCount,
                        profileImageUrl = user.profileImageUrl,
                        isPremium = user.isPremiumActive(),
                        premiumUntil = user.premiumUntil?.toString()
                    )
                }

                if (userStats != null) {
                    call.respond(HttpStatusCode.OK, userStats)
                } else {
                    call.respond(HttpStatusCode.NotFound)
                }
            }

            put("/profile") {
                val principal = call.principal<JWTPrincipal>()
                val userId = principal?.payload?.getClaim("userId")?.asInt()

                if (userId == null) {
                    call.respond(HttpStatusCode.Unauthorized)
                    return@put
                }

                val request = call.receive<com.yusufteker.planora.shared.api.UpdateProfileRequest>()
                val cleanName = request.name.trim()
                val cleanAvatarId = request.avatarId.trim()

                if (cleanName.isEmpty() || cleanName.length > MAX_PROFILE_NAME_LENGTH) {
                    call.respond(HttpStatusCode.BadRequest, "Name must be between 1 and $MAX_PROFILE_NAME_LENGTH characters")
                    return@put
                }
                if (cleanAvatarId.isEmpty() || cleanAvatarId.length > MAX_AVATAR_ID_LENGTH || !AVATAR_ID_REGEX.matches(cleanAvatarId)) {
                    call.respond(HttpStatusCode.BadRequest, "Invalid avatarId")
                    return@put
                }

                // profileImageUrl istemciden alınmaz; yalnızca POST /users/profile-image (Cloudinary) üzerinden güncellenir.
                val user = dbQuery {
                    val entity = UserEntity.findById(userId)
                    if (entity != null) {
                        entity.name = cleanName
                        entity.avatarId = cleanAvatarId
                    }
                    entity
                }

                if (user != null) {
                    call.respond(HttpStatusCode.OK, mapOf("message" to "Profile updated successfully"))
                } else {
                    call.respond(HttpStatusCode.NotFound)
                }
            }
        }
    }
}
