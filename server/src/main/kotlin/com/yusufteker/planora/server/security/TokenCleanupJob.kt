package com.yusufteker.planora.server.security

import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.EmailVerificationTokensTable
import com.yusufteker.planora.server.database.tables.PasswordResetTokensTable
import com.yusufteker.planora.server.database.tables.RefreshTokensTable
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopping
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.or
import java.time.Instant
import kotlin.time.Duration.Companion.hours

/**
 * Periodically removes expired refresh tokens (including those past the 90-day absolute cap)
 * and expired OTP tokens so token tables do not grow unbounded.
 */
fun Application.startTokenCleanupJob() {
    val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val logger = environment.log

    val job = jobScope.launch {
        while (isActive) {
            try {
                val now = Instant.now()
                val absoluteCutoff = now.minusMillis(TokenService.REFRESH_TOKEN_MAX_LIFETIME)
                val (deletedRefresh, deletedEmailOtp, deletedResetOtp) = dbQuery {
                    val r = RefreshTokensTable.deleteWhere {
                        (expiresAt less now) or (createdAt less absoluteCutoff)
                    }
                    val e = EmailVerificationTokensTable.deleteWhere { expiresAt less now }
                    val p = PasswordResetTokensTable.deleteWhere { expiresAt less now }
                    Triple(r, e, p)
                }
                if (deletedRefresh > 0 || deletedEmailOtp > 0 || deletedResetOtp > 0) {
                    logger.info(
                        "Token cleanup completed: refresh=$deletedRefresh, emailOtp=$deletedEmailOtp, resetOtp=$deletedResetOtp"
                    )
                }
            } catch (e: Exception) {
                logger.error("Token cleanup job failed", e)
            }
            delay(6.hours)
        }
    }

    monitor.subscribe(ApplicationStopping) {
        job.cancel()
    }
}
