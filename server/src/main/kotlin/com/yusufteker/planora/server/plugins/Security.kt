package com.yusufteker.planora.server.plugins

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.yusufteker.planora.server.AppConfig
import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.UsersTable
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import org.jetbrains.exposed.sql.selectAll

/**
 * Configures the Ktor Authentication plugin to automatically validate incoming JWTs.
 */
fun Application.configureSecurity() {
    val secret = AppConfig.jwtSecret
    val issuer = AppConfig.jwtIssuer

    install(Authentication) {
        jwt("auth-jwt") { // Use "auth-jwt" as the name for this authentication provider
            realm = "Planora Server"
            verifier( // Configure the JWT verifier with the secret, issuer, and audience
                JWT

                    //JWT.create() JWT ilk oluştruludgudune içine USER ID EMAIL VE SECRET Bilgisi koyuluyor
                    //    .withClaim("userId", 1)
                    //    .withClaim("email", "yusuf@gmail.com")
                    //    .sign(Algorithm.HMAC256(secret))
                    //   "accessToken": "eyJ...eyJ...abc123" gibi birşeyi clienta döner
                    // client her istek attığında
                    //GET /profile
                    //Authorization:
                    //Bearer eyJ...eyJ...abc123 gönderir

                    .require(Algorithm.HMAC256(secret)) //  HMAC256 algorithm
                    .withAudience("planora-client") // Bu tokenın hangi client için geçerli olduğunu belirler. Örneğin, birden fazla client varsa (web, mobile), her biri için farklı audience belirlenebilir.
                    .withIssuer(issuer)
                    .build()
            )
            validate { credential ->
                val userId = credential.payload.getClaim("userId").asInt() ?: return@validate null
                val userExists = dbQuery {
                    UsersTable.selectAll()
                        .where { UsersTable.id eq userId }
                        .limit(1)
                        .any()
                }
                if (userExists) {
                    JWTPrincipal(credential.payload)
                } else {
                    null // Token belongs to a deleted or non-existent user
                }
            }
        }
    }
}
