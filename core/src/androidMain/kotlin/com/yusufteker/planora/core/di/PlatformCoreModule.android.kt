package com.yusufteker.planora.core.di

import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.russhwolf.settings.SharedPreferencesSettings
import com.yusufteker.planora.core.preferences.SecureSettings
import com.yusufteker.planora.core.preferences.createDataStore
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.yusufteker.planora.core.database.PlanoraDatabase
import com.yusufteker.planora.core.reminder.AndroidReminderManager
import com.yusufteker.planora.core.reminder.ReminderManager
import com.yusufteker.planora.core.ai.AndroidAiManager
import com.yusufteker.planora.core.ai.OfflineAiManager
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.bind
import org.koin.dsl.module
import com.yusufteker.planora.core.export.TaskCsvExporter
import com.yusufteker.planora.core.share.AndroidShareManager
import com.yusufteker.planora.core.share.ShareManager

/**
 * Android implementation for platform-specific dependencies.
 */
actual val platformCoreModule = module {
    single {
        createDataStore {
            androidContext().filesDir.resolve("planora.preferences_pb").absolutePath
        }
    }

    single {
        val context = androidContext()
        
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
                
            val sharedPreferences = EncryptedSharedPreferences.create(
                context,
                "secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            SecureSettings(SharedPreferencesSettings(sharedPreferences))
        } catch (e: Exception) {
            // This happens if the app was uninstalled and reinstalled, 
            // and Android Auto Backup restored the secure_prefs.xml but the Keystore key was deleted.
            // We must delete the corrupted file and try again.
            context.getSharedPreferences("secure_prefs", android.content.Context.MODE_PRIVATE).edit().clear().apply()
            
            // Also try to delete the file physically just in case
            val dir = java.io.File(context.applicationInfo.dataDir, "shared_prefs")
            val file = java.io.File(dir, "secure_prefs.xml")
            if (file.exists()) {
                file.delete()
            }

            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            val sharedPreferences = EncryptedSharedPreferences.create(
                context,
                "secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            SecureSettings(SharedPreferencesSettings(sharedPreferences))
        }
    }

    single<SqlDriver> {
        AndroidSqliteDriver(
            schema = PlanoraDatabase.Schema,
            context = androidContext(),
            name = "planora.db",
            callback = object : AndroidSqliteDriver.Callback(PlanoraDatabase.Schema) {
                override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    super.onOpen(db)
                    try {
                        db.execSQL("""
                            CREATE TABLE IF NOT EXISTS deletedTaskEntity (
                                id TEXT NOT NULL PRIMARY KEY,
                                ownerId TEXT NOT NULL,
                                originalTaskJson TEXT NOT NULL,
                                taskTitle TEXT NOT NULL,
                                deletedAt INTEGER NOT NULL
                            )
                        """.trimIndent())
                        db.execSQL("CREATE INDEX IF NOT EXISTS index_deletedTask_ownerId ON deletedTaskEntity(ownerId)")
                        db.execSQL("""
                            CREATE TABLE IF NOT EXISTS quickEventPresetEntity (
                                id TEXT NOT NULL PRIMARY KEY,
                                title TEXT NOT NULL,
                                iconKey TEXT NOT NULL DEFAULT 'event',
                                color TEXT,
                                timeSlots TEXT NOT NULL,
                                defaultRoomId TEXT,
                                defaultParticipants TEXT,
                                usageCount INTEGER NOT NULL DEFAULT 0,
                                lastUsedAt INTEGER,
                                sortOrder INTEGER NOT NULL DEFAULT 0
                            )
                        """.trimIndent())
                        db.execSQL("CREATE INDEX IF NOT EXISTS index_quickEventPreset_sort ON quickEventPresetEntity(sortOrder ASC, usageCount DESC)")
                        db.execSQL("""
                            CREATE TABLE IF NOT EXISTS roomFinanceGoalEntity (
                                id TEXT NOT NULL PRIMARY KEY,
                                roomId TEXT NOT NULL,
                                name TEXT NOT NULL,
                                targetAmount REAL,
                                currency TEXT NOT NULL DEFAULT 'TRY',
                                imageUrl TEXT,
                                createdBy INTEGER NOT NULL,
                                createdAt INTEGER NOT NULL,
                                updatedAt INTEGER NOT NULL,
                                isSynced INTEGER NOT NULL DEFAULT 1
                            )
                        """.trimIndent())
                        db.execSQL("CREATE INDEX IF NOT EXISTS index_roomFinanceGoal_roomId ON roomFinanceGoalEntity(roomId, createdAt ASC)")
                        try {
                            db.execSQL("ALTER TABLE roomFinanceGoalEntity ADD COLUMN imageUrl TEXT")
                        } catch (_: Exception) {
                            // Column already exists
                        }
                        db.execSQL("""
                            CREATE TABLE IF NOT EXISTS roomFinanceItemEntity (
                                id TEXT NOT NULL PRIMARY KEY,
                                roomId TEXT NOT NULL,
                                category TEXT NOT NULL,
                                title TEXT NOT NULL,
                                quantity REAL NOT NULL DEFAULT 0.0,
                                unit TEXT NOT NULL DEFAULT 'adet',
                                estimatedValue REAL NOT NULL DEFAULT 0.0,
                                currency TEXT NOT NULL DEFAULT 'TRY',
                                note TEXT,
                                colorHex TEXT,
                                createdBy INTEGER NOT NULL,
                                updatedBy INTEGER NOT NULL,
                                createdAt INTEGER NOT NULL,
                                updatedAt INTEGER NOT NULL,
                                isSynced INTEGER NOT NULL DEFAULT 1
                            )
                        """.trimIndent())
                        db.execSQL("CREATE INDEX IF NOT EXISTS index_roomFinanceItem_roomId ON roomFinanceItemEntity(roomId, updatedAt DESC)")
                        try {
                            db.execSQL("ALTER TABLE roomFinanceItemEntity ADD COLUMN colorHex TEXT")
                        } catch (_: Exception) {
                            // Column already exists
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
            }
        )
    }

    // Reminder Manager
    single<ReminderManager> { AndroidReminderManager(androidContext(), get()) }

    // Offline AI Manager
    single<OfflineAiManager> { AndroidAiManager(androidContext(), get()) }
    
    // Share Manager
    single<ShareManager> { AndroidShareManager(androidContext()) }

    // Task Data Exporter (CSV & Report)
    single { TaskCsvExporter() }

    // Calendar Sync Manager (Google Calendar & Native Calendar)
    single { com.yusufteker.planora.core.calendar.CalendarSyncManager() } bind com.yusufteker.planora.core.calendar.CalendarService::class

    // App Version Provider
    single<com.yusufteker.planora.core.version.AppVersionProvider> { 
        com.yusufteker.planora.core.version.AndroidAppVersionProvider(androidContext()) 
    }

    // App Icon Manager
    single<com.yusufteker.planora.core.icon.AppIconManager> { 
        com.yusufteker.planora.core.icon.AndroidAppIconManager(androidContext()) 
    }
}

