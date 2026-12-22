package com.yusufteker.planora.core.di

import com.russhwolf.settings.KeychainSettings
import com.yusufteker.planora.core.preferences.SecureSettings
import com.yusufteker.planora.core.preferences.createDataStore
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.yusufteker.planora.core.database.PlanoraDatabase
import com.yusufteker.planora.core.reminder.IosReminderManager
import com.yusufteker.planora.core.reminder.ReminderManager
import com.yusufteker.planora.core.ai.IosAiManager
import com.yusufteker.planora.core.ai.OfflineAiManager
import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.dsl.bind
import org.koin.dsl.module
import com.yusufteker.planora.core.export.TaskCsvExporter
import com.yusufteker.planora.core.share.IosShareManager
import com.yusufteker.planora.core.share.ShareManager
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask

/**
 * iOS implementation for platform-specific dependencies.
 */
@OptIn(ExperimentalForeignApi::class)
actual val platformCoreModule = module {
    single {
        createDataStore {
            val documentDirectory: NSURL? = NSFileManager.defaultManager.URLForDirectory(
                directory = NSDocumentDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = false,
                error = null,
            )
            requireNotNull(documentDirectory).path + "/planora.preferences_pb"
        }
    }

    single {
        // KeychainSettings uses iOS Keychain for secure storage
        SecureSettings(KeychainSettings(service = "PlanoraSecureStore"))
    }

    single<SqlDriver> {
        NativeSqliteDriver(PlanoraDatabase.Schema, "planora.db").also { driver ->
            try {
                driver.execute(
                    identifier = null,
                    sql = "CREATE TABLE IF NOT EXISTS deletedTaskEntity (id TEXT NOT NULL PRIMARY KEY, ownerId TEXT NOT NULL, originalTaskJson TEXT NOT NULL, taskTitle TEXT NOT NULL, deletedAt INTEGER NOT NULL);",
                    parameters = 0
                )
                driver.execute(
                    identifier = null,
                    sql = "CREATE INDEX IF NOT EXISTS index_deletedTask_ownerId ON deletedTaskEntity(ownerId);",
                    parameters = 0
                )
                driver.execute(
                    identifier = null,
                    sql = "CREATE TABLE IF NOT EXISTS quickEventPresetEntity (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, iconKey TEXT NOT NULL DEFAULT 'event', color TEXT, timeSlots TEXT NOT NULL, defaultRoomId TEXT, defaultParticipants TEXT, usageCount INTEGER NOT NULL DEFAULT 0, lastUsedAt INTEGER, sortOrder INTEGER NOT NULL DEFAULT 0);",
                    parameters = 0
                )
                driver.execute(
                    identifier = null,
                    sql = "CREATE INDEX IF NOT EXISTS index_quickEventPreset_sort ON quickEventPresetEntity(sortOrder ASC, usageCount DESC);",
                    parameters = 0
                )
                driver.execute(
                    identifier = null,
                    sql = "CREATE TABLE IF NOT EXISTS roomFinanceGoalEntity (id TEXT NOT NULL PRIMARY KEY, roomId TEXT NOT NULL, name TEXT NOT NULL, targetAmount REAL, currency TEXT NOT NULL DEFAULT 'TRY', imageUrl TEXT, createdBy INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL DEFAULT 1);",
                    parameters = 0
                )
                driver.execute(
                    identifier = null,
                    sql = "CREATE INDEX IF NOT EXISTS index_roomFinanceGoal_roomId ON roomFinanceGoalEntity(roomId, createdAt ASC);",
                    parameters = 0
                )
                try {
                    driver.execute(
                        identifier = null,
                        sql = "ALTER TABLE roomFinanceGoalEntity ADD COLUMN imageUrl TEXT;",
                        parameters = 0
                    )
                } catch (_: Exception) {
                }
                driver.execute(
                    identifier = null,
                    sql = "CREATE TABLE IF NOT EXISTS roomFinanceItemEntity (id TEXT NOT NULL PRIMARY KEY, roomId TEXT NOT NULL, category TEXT NOT NULL, title TEXT NOT NULL, quantity REAL NOT NULL DEFAULT 0.0, unit TEXT NOT NULL DEFAULT 'adet', estimatedValue REAL NOT NULL DEFAULT 0.0, currency TEXT NOT NULL DEFAULT 'TRY', note TEXT, colorHex TEXT, createdBy INTEGER NOT NULL, updatedBy INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, isSynced INTEGER NOT NULL DEFAULT 1);",
                    parameters = 0
                )
                driver.execute(
                    identifier = null,
                    sql = "CREATE INDEX IF NOT EXISTS index_roomFinanceItem_roomId ON roomFinanceItemEntity(roomId, updatedAt DESC);",
                    parameters = 0
                )
                try {
                    driver.execute(
                        identifier = null,
                        sql = "ALTER TABLE roomFinanceItemEntity ADD COLUMN colorHex TEXT;",
                        parameters = 0
                    )
                } catch (_: Exception) {
                }
            } catch (_: Exception) {
            }
        }
    }

    // Reminder Manager
    single<ReminderManager> { IosReminderManager(get()) }

    // Offline AI Manager
    single<OfflineAiManager> { IosAiManager(get()) }
    
    // Share Manager
    single<ShareManager> { IosShareManager() }

    // Task Data Exporter (CSV & Report)
    single { TaskCsvExporter() }

    // Calendar Sync Manager (Apple Calendar & Native Calendar)
    single { com.yusufteker.planora.core.calendar.CalendarSyncManager() } bind com.yusufteker.planora.core.calendar.CalendarService::class

    // App Version Provider
    single<com.yusufteker.planora.core.version.AppVersionProvider> { 
        com.yusufteker.planora.core.version.IosAppVersionProvider() 
    }

    // App Icon Manager
    single<com.yusufteker.planora.core.icon.AppIconManager> { 
        com.yusufteker.planora.core.icon.IosAppIconManager() 
    }
}

