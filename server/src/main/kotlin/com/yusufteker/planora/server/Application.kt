package com.yusufteker.planora.server

import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.*
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.http.HttpStatusCode
import io.ktor.http.ContentType
import io.ktor.http.withCharset
import io.ktor.server.http.content.staticResources
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.routing
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import com.yusufteker.planora.server.database.DatabaseFactory
import com.yusufteker.planora.server.plugins.configureSecurity
import com.yusufteker.planora.server.plugins.configureCallLogging
import com.yusufteker.planora.server.plugins.configureStatusPages
import com.yusufteker.planora.server.plugins.configureRateLimiting
import com.yusufteker.planora.server.plugins.configureCallId
import com.yusufteker.planora.server.plugins.configureCors
import com.yusufteker.planora.server.routes.authRoutes
import com.yusufteker.planora.server.routes.postRoutes
import com.yusufteker.planora.server.routes.commentRoutes
import com.yusufteker.planora.server.routes.userRoutes
import com.yusufteker.planora.server.routes.planRoomRoutes
import com.yusufteker.planora.server.routes.taskRoutes
import com.yusufteker.planora.server.routes.calendarRoutes
import com.yusufteker.planora.server.routes.aiRoutes
import com.yusufteker.planora.server.routes.adminRoutes
import com.yusufteker.planora.server.routes.healthRoutes

import com.yusufteker.planora.server.routes.appConfigRoutes
import com.yusufteker.planora.server.routes.subscriptionRoutes
import com.yusufteker.planora.server.routes.fcmTokenRoutes
import com.yusufteker.planora.server.security.startTokenCleanupJob
import com.yusufteker.planora.server.service.FcmService

/**
 * Main entry point for the Ktor server.
 */
fun main() {
    // Render dinamik olarak PORT atar. Bulamazsa 8080 kullanır.
    val port = System.getenv("PORT")?.toInt() ?: 8080
    // Render'da dışarıdan erişilebilmesi için host "0.0.0.0" olmalıdır.
    embeddedServer(Netty, port = port, host = "0.0.0.0") {
        module()
    }.start(wait = true)
}

/**
 * Ktor Module entry point.
 */
fun Application.module() {
    // 1. Veritabanını, Hikari havuzunu ve Flyway Migration'ı başlat.
    DatabaseFactory.init()

    // 2. JSON veri alıp göndermek için ContentNegotiation eklentisini kur.
    install(ContentNegotiation) {
        json(kotlinx.serialization.json.Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
        })
    }

    // 3. İstek takibi ve dağıtık izleme için CallId (Request ID / Correlation ID) eklentisini kur.
    configureCallId()

    // 4. RFC 7807 uyumlu hata yönetimi ve Fail-Fast validasyon yakalayıcısını kur.
    configureStatusPages()

    // 5. DoS, Brute-Force ve Spam koruması için RateLimiting eklentisini kur.
    configureRateLimiting()

    // 6. Gelen JWT tokenlarını doğrulamak için yazdığımız Security plugin'i kur.
    configureSecurity()

    // 7. Çağrı loglarını yapılandır (Renkli loglar + Request ID)
    configureCallLogging()

    // 8. Web ve mobil istekleri için CORS yapılandırması
    configureCors()

    // Firebase Init
    FcmService.init()

    // Süresi dolmuş refresh ve OTP token'larını düzenli temizleyen arka plan işi
    startTokenCleanupJob()

    // 5. API rotalarını yönlendir.
    routing {
        // Lightweight ping endpoint for keep-alive and uptime monitoring
        get("/ping") {
            call.respondText("pong", status = HttpStatusCode.OK)
        }
        head("/ping") {
            call.respond(HttpStatusCode.OK)
        }
        head("/") {
            call.respond(HttpStatusCode.OK)
        }

        // Static assets for modern web portal (/assets/...)
        staticResources("/assets", "web/assets")

        // Health check & HealthTrack endpoints
        healthRoutes()
        appConfigRoutes()
        subscriptionRoutes()
        authRoutes()
        postRoutes()
        commentRoutes()
        userRoutes()
        planRoomRoutes()
        taskRoutes()
        fcmTokenRoutes()
        calendarRoutes()
        aiRoutes()
        adminRoutes()

        // Root & Store Compliance SPA routes: serve modern Web Portal SPA (index.html) or status text
        val serveSpaIndex: suspend io.ktor.server.application.ApplicationCall.() -> Unit = {
            val webStream = this::class.java.classLoader.getResourceAsStream("web/index.html")
            if (webStream != null) {
                val htmlContent = webStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                respondText(htmlContent, ContentType.Text.Html.withCharset(Charsets.UTF_8), HttpStatusCode.OK)
            } else {
                respondText("Planora Server is Running!", status = HttpStatusCode.OK)
            }
        }
        get("/") { call.serveSpaIndex() }
        get("/privacy") { call.serveSpaIndex() }
        get("/terms") { call.serveSpaIndex() }
        get("/delete-account") { call.serveSpaIndex() }
    }
}
