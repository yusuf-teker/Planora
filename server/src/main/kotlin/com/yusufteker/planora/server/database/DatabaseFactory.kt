package com.yusufteker.planora.server.database

import com.yusufteker.planora.server.AppConfig
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.sql.Database
import org.jetbrains.exposed.sql.transactions.experimental.newSuspendedTransaction

/**
 * Handles PostgreSQL database connection, connection pooling, and migrations.
 */
object DatabaseFactory {
    private var currentDataSource: HikariDataSource? = null

    /**
     * Initializes the database connection pool, applies Flyway migrations, connects Exposed ORM,
     * and optionally runs seed data.
     *
     * @param url The JDBC connection URL (defaults to production [AppConfig.dbUrl]).
     * @param user The database username (defaults to production [AppConfig.dbUser]).
     * @param password The database password (defaults to production [AppConfig.dbPassword]).
     * @param runSeeder Whether to run initial database seeders (defaults to true in production).
     */
    fun init(
        url: String = AppConfig.dbUrl,
        user: String = AppConfig.dbUser,
        password: String = AppConfig.dbPassword,
        runSeeder: Boolean = true
    ) {
        // Close existing pool if already initialized (useful for re-initialization in test suites)
        close()

        // 1. Configure HikariCP Connection Pool
        // Ktor ile PostgreSQL bağlantısı kurmak için HikariCP kullanıyoruz.
        // Birden fazla connection açıp havuzda saklıyoruz. Böylece her istekte tekrar bağlantı açmak yerine
        // havuzdan hazır bir connection alıp kullanıyoruz.
        val hikariConfig = HikariConfig().apply {
            poolName = "PlanoraHikariPool"
            driverClassName = "org.postgresql.Driver"
            jdbcUrl = url
            username = user
            this.password = password

            // Havuz boyutu ayarları
            maximumPoolSize = 10
            minimumIdle = 0 // Serverless (Neon/Supabase) için 0: Boşta bağlantı tutmayarak Neon'un 5 dk içinde uykuya geçmesini sağlar ve compute kotasını korur

            // Zaman aşımı ve yaşam döngüsü ayarları
            connectionTimeout = 30_000 // 30 sn: Havuz dolu veya cold start anında bağlantı bekleme süresi
            idleTimeout = 60_000 // 1 dk: Kullanılmayan bağlantıyı hemen kapatır
            maxLifetime = 1_800_000 // 30 dk
            keepaliveTime = 0 // 0: Serverless DB'ye yapay ping atmaz, compute saatlerini tüketmesini önler

            // Bağlantı sızıntısı tespiti
            leakDetectionThreshold = 10_000 // 10 sn: Kapatılmayan veya askıda kalan sorguları loglayarak tespit eder

            // Transaction ve commit yönetimi
            isAutoCommit = false // Birden fazla sıralı istek olduğunda hepsini tek seferde commit et
            // Birisi patlarsa diğerini de iptal etmesi için autoCommit false yapıyoruz.
            transactionIsolation = "TRANSACTION_READ_COMMITTED"
            validate()
        }
        val dataSource = HikariDataSource(hikariConfig)
        currentDataSource = dataSource

        // Flyway database migration'ları çalıştırmak için Flyway kullanıyoruz.
        // Migration'lar, veritabanı şemasını güncel tutmamızı sağlar.
        val flyway = Flyway.configure()
            .dataSource(dataSource)
            .cleanDisabled(true) // Disable clean to prevent accidental wipes
            .baselineOnMigrate(true) // Eğer veritabanı boşsa, mevcut şemayı baseline olarak kabul et.
            .ignoreMigrationPatterns("*:missing") // Ortak DB'deki farklı servis/sürüm migration'ları nedeniyle açılış çökmesini önle
            .outOfOrder(true)
            .load()

        flyway.migrate()
        println("Flyway OK")

        // 3. Connect Exposed ORM to the Data Source
        Database.connect(dataSource)

        // Seed dummy data if DB is empty and seeder is enabled
        if (runSeeder) {
            DatabaseSeeder.seed()
        }
    }

    /**
     * Safely closes the active HikariCP connection pool if initialized.
     */
    fun close() {
        currentDataSource?.let {
            if (!it.isClosed) {
                it.close()
            }
        }
        currentDataSource = null
    }

    /**
     * Utility function to run database operations safely in a coroutine off the main thread.
     */
    suspend fun <T> dbQuery(block: suspend () -> T): T =
        newSuspendedTransaction(Dispatchers.IO) { block() } //Transaction oluştur IO 'da çalıştır
}
