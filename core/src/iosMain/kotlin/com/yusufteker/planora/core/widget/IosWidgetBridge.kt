package com.yusufteker.planora.core.widget

import com.yusufteker.planora.core.database.PlanoraDatabase
import com.yusufteker.planora.core.preferences.SessionPreferences
import com.yusufteker.planora.core.utils.HistoricalEventSample
import com.yusufteker.planora.core.utils.IosNotificationBridge
import com.yusufteker.planora.core.utils.QuickPresetAnalyzer
import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.core.utils.generateUUID
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSTimeZone
import platform.Foundation.NSUserDefaults
import platform.Foundation.currentLocale
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.localTimeZone
import platform.Foundation.localeIdentifier
import platform.Foundation.timeIntervalSince1970

@Serializable
private data class IosWidgetTaskItem(
    val id: String,
    val title: String,
    val timeString: String,
    val type: String,
    val isCompleted: Boolean
)

@Serializable
private data class IosWidgetQuickPreset(
    val id: String,
    val title: String,
    val iconKey: String,
    val color: String? = null,
    val timeSlots: List<String>,
    val defaultRoomId: String? = null,
    val isSuggested: Boolean = false
)

@Serializable
private data class IosWidgetQuickRoom(
    val id: String,
    val name: String
)

@Serializable
private data class IosWidgetPayload(
    val todayHeader: String,
    val weekHeader: String,
    val tabToday: String,
    val tabWeek: String,
    val noTasksText: String,
    val todayDateSub: String,
    val todayTasks: List<IosWidgetTaskItem>,
    val weekTasks: List<IosWidgetTaskItem>,
    val isPremium: Boolean = false,
    val quickAddUsedToday: Int = 0,
    val quickAddDailyLimit: Int = 1,
    val quickAddQuotaDate: String = "",
    val quickPresets: List<IosWidgetQuickPreset> = emptyList(),
    val quickRooms: List<IosWidgetQuickRoom> = emptyList(),
    val quickAddTitle: String = "Hızlı Ekle",
    val quickSelectEventLabel: String = "Etkinlik Seç",
    val quickSelectTimeLabel: String = "Gün & Saat",
    val quickConfirmLabel: String = "Ekle",
    val quickTodayLabel: String = "Bugün",
    val quickTomorrowLabel: String = "Yarın",
    val quickJustMeLabel: String = "Sadece Ben",
    val quickCancelLabel: String = "İptal",
    val quickBackLabel: String = "Geri",
    val quickNoPresetsText: String = "Henüz şablon yok. Planora'dan ekleyebilirsin.",
    val quickPremiumTitle: String = "Günlük Ücretsiz Hakkın Doldu (1/1)",
    val quickPremiumDesc: String = "Sınırsız hızlı ekleme için Planora Premium'a geç.",
    val quickPremiumCta: String = "Premium'a Geç",
    val quickAddedToast: String = "Eklendi"
)

@Serializable
private data class PendingWidgetTaskPayload(
    val id: String,
    val presetId: String = "",
    val title: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val roomId: String? = null,
    val color: String? = null,
    val isSuggested: Boolean = false
)

/**
 * iOS Widget Bridge for Planora.
 *
 * Exports localized tasks, events, Quick Event Presets, Plan Rooms, and Premium/quota state
 * into `NSUserDefaults` (App Group & Standard) for WidgetKit, and imports events created
 * directly from interactive iOS 17+ widgets into SQLite.
 */
object IosWidgetBridge : KoinComponent {

    private val database: PlanoraDatabase?
        get() = runCatching { getKoin().get<PlanoraDatabase>() }.getOrNull()

    private val sessionPreferences: SessionPreferences?
        get() = runCatching { getKoin().get<SessionPreferences>() }.getOrNull()

    private const val SUITE_NAME = "group.com.yusufteker.planora.widget"
    private const val WIDGET_DATA_KEY = "widget_data_json"
    private const val PENDING_WIDGET_TASKS_KEY = "pending_widget_tasks_json"
    private const val WIDGET_LOCAL_USED_COUNT_KEY = "widget_local_used_count"
    private const val WIDGET_LOCAL_USED_DATE_KEY = "widget_local_used_date"

    private val bridgeScope = CoroutineScope(Dispatchers.IO)
    private val syncMutex = Mutex()
    private val jsonCodec = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    var onWidgetDataReloadRequested: (() -> Unit)? = null

    /**
     * Imports any pending events created from iOS interactive widgets into local SQLite,
     * increments preset usage & daily quota, triggers backend sync, and refreshes widget JSON.
     */
    fun consumePendingWidgetTasks() {
        bridgeScope.launch {
            syncMutex.withLock {
                consumePendingTasksInternal()
                syncWidgetDataInternal()
            }
        }
    }

    /**
     * Refreshes the App Group JSON snapshot read by `PlanoraWidget` and `PlanoraQuickAddWidget`.
     */
    fun syncWidgetData() {
        bridgeScope.launch {
            syncMutex.withLock {
                syncWidgetDataInternal()
            }
        }
    }

    /**
     * Clears cached widget payloads from App Group & standard defaults (e.g. on logout).
     */
    fun clearWidgetData() {
        try {
            listOfNotNull(NSUserDefaults(suiteName = SUITE_NAME), NSUserDefaults.standardUserDefaults).forEach { defaults ->
                defaults.removeObjectForKey(WIDGET_DATA_KEY)
                defaults.removeObjectForKey(PENDING_WIDGET_TASKS_KEY)
                defaults.removeObjectForKey(WIDGET_LOCAL_USED_COUNT_KEY)
                defaults.removeObjectForKey(WIDGET_LOCAL_USED_DATE_KEY)
                defaults.synchronize()
            }
            onWidgetDataReloadRequested?.invoke()
        } catch (e: Throwable) {
            println("IosWidgetBridge clearWidgetData error: ${e.message}")
        }
    }

    private suspend fun consumePendingTasksInternal() {
        try {
            val db = database ?: return
            val prefs = sessionPreferences
            if (prefs?.getUserId().isNullOrBlank()) return

            val groupDefaults = NSUserDefaults(suiteName = SUITE_NAME)
            val stdDefaults = NSUserDefaults.standardUserDefaults
            val rawPending = groupDefaults?.stringForKey(PENDING_WIDGET_TASKS_KEY)
                ?: stdDefaults.stringForKey(PENDING_WIDGET_TASKS_KEY)
            if (rawPending.isNullOrBlank()) return

            val pendingItems = runCatching {
                jsonCodec.decodeFromString<List<PendingWidgetTaskPayload>>(rawPending)
            }.getOrNull().orEmpty()

            if (pendingItems.isEmpty()) {
                groupDefaults?.removeObjectForKey(PENDING_WIDGET_TASKS_KEY)
                stdDefaults.removeObjectForKey(PENDING_WIDGET_TASKS_KEY)
                return
            }

            val nowMs = getCurrentTimeMs()
            db.planoraDatabaseQueries.transaction {
                pendingItems.forEach { item ->
                    val localId = "local_${generateUUID()}"
                    val visibility = if (!item.roomId.isNullOrBlank()) "ROOM_SHARED" else "PRIVATE"
                    db.planoraDatabaseQueries.insertTask(
                        id = localId,
                        creatorId = 0L,
                        title = item.title.trim(),
                        description = null,
                        startTime = item.startTimeMs,
                        endTime = item.endTimeMs,
                        type = "EVENT",
                        status = "PENDING",
                        visibility = visibility,
                        isRecurring = 0L,
                        recurrenceRule = null,
                        isFlexible = 0L,
                        isOptional = 0L,
                        isPostponable = 1L,
                        isAllDay = 0L,
                        aiMetadata = null,
                        reminders = null,
                        specificDetails = null,
                        tags = null,
                        color = item.color,
                        parentId = null,
                        participants = null,
                        isPinned = 0L,
                        isSynced = 0L
                    )
                    if (!item.roomId.isNullOrBlank()) {
                        db.planoraDatabaseQueries.insertTaskSharedRoom(taskId = localId, roomId = item.roomId)
                    }
                    if (!item.isSuggested && item.presetId.isNotBlank() && !item.presetId.startsWith("suggested_")) {
                        db.planoraDatabaseQueries.incrementQuickEventPresetUsage(
                            lastUsedAt = nowMs,
                            id = item.presetId
                        )
                    }
                }
            }

            repeat(pendingItems.size) {
                prefs?.recordQuickAddUsage()
            }

            groupDefaults?.removeObjectForKey(PENDING_WIDGET_TASKS_KEY)
            groupDefaults?.synchronize()
            stdDefaults.removeObjectForKey(PENDING_WIDGET_TASKS_KEY)
            stdDefaults.synchronize()

            IosNotificationBridge.onSyncTasksRequested?.invoke()
        } catch (e: Throwable) {
            println("IosWidgetBridge consumePendingTasksInternal error: ${e.message}")
        }
    }

    private suspend fun syncWidgetDataInternal() {
        try {
            val prefs = sessionPreferences
            if (prefs != null && prefs.getUserId().isNullOrBlank()) {
                clearWidgetData()
                return
            }

            val db = database ?: return
            val entities = db.planoraDatabaseQueries.getAllTasks().executeAsList()
            val savedPresets = db.planoraDatabaseQueries.getAllQuickEventPresets().executeAsList()
            val planRooms = db.planoraDatabaseQueries.getAllPlanRooms().executeAsList()

            val isPremium = prefs?.isPremium() ?: false
            val dsUsedToday = prefs?.getQuickAddUsedToday() ?: 0
            val todayIsoDate = Instant.fromEpochMilliseconds(getCurrentTimeMs())
                .toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

            val groupDefaults = NSUserDefaults(suiteName = SUITE_NAME)
            val stdDefaults = NSUserDefaults.standardUserDefaults
            val widgetLocalDate = groupDefaults?.stringForKey(WIDGET_LOCAL_USED_DATE_KEY)
                ?: stdDefaults.stringForKey(WIDGET_LOCAL_USED_DATE_KEY)
            val widgetLocalCount = if (widgetLocalDate == todayIsoDate) {
                (groupDefaults?.integerForKey(WIDGET_LOCAL_USED_COUNT_KEY)
                    ?: stdDefaults.integerForKey(WIDGET_LOCAL_USED_COUNT_KEY)).toInt()
            } else 0
            val effectiveUsedToday = maxOf(dsUsedToday, widgetLocalCount)

            val now = NSDate()
            val localeId = NSLocale.currentLocale.localeIdentifier
            val isTurkish = localeId.startsWith("tr")

            val todayHeader = if (isTurkish) "Bugün" else "Today"
            val weekHeader = if (isTurkish) "Bu Hafta" else "This Week"
            val tabToday = if (isTurkish) "Bugün" else "Today"
            val tabWeek = if (isTurkish) "Hafta" else "Week"
            val noTasksText = if (isTurkish) "Planlanmış görev yok" else "No tasks scheduled"
            val allDayText = if (isTurkish) "Tüm Gün" else "All Day"

            val dateFormatter = NSDateFormatter().apply {
                dateFormat = "yyyy-MM-dd"
                locale = NSLocale.currentLocale
                timeZone = NSTimeZone.localTimeZone
            }
            val todayStr = dateFormatter.stringFromDate(now)

            val subFormatter = NSDateFormatter().apply {
                dateFormat = "d MMMM, EEEE"
                locale = NSLocale.currentLocale
                timeZone = NSTimeZone.localTimeZone
            }
            val todayDateSub = subFormatter.stringFromDate(now)

            val timeFormatter = NSDateFormatter().apply {
                dateFormat = "HH:mm"
                locale = NSLocale.currentLocale
                timeZone = NSTimeZone.localTimeZone
            }
            val dayNameFormatter = NSDateFormatter().apply {
                dateFormat = "EEE"
                locale = NSLocale.currentLocale
                timeZone = NSTimeZone.localTimeZone
            }

            val todayItems = mutableListOf<IosWidgetTaskItem>()
            val weekItems = mutableListOf<IosWidgetTaskItem>()
            val historicalEvents = mutableListOf<HistoricalEventSample>()
            val regexDeadline = """"deadline"\s*:\s*(\d+)""".toRegex()

            for (entity in entities) {
                if (entity.type == "NOTE" || entity.type == "FOLDER" || entity.parentId != null) continue

                if (entity.type == "EVENT" && entity.title.isNotBlank()) {
                    historicalEvents.add(
                        HistoricalEventSample(
                            title = entity.title,
                            startTimeMs = entity.startTime,
                            endTimeMs = entity.endTime,
                            isAllDay = entity.isAllDay == 1L
                        )
                    )
                }

                var actualStartTime = entity.startTime
                var actualEndTime = entity.endTime ?: entity.startTime

                if (entity.type == "TASK" && entity.specificDetails != null) {
                    val match = regexDeadline.find(entity.specificDetails)
                    val deadline = match?.groupValues?.get(1)?.toLongOrNull()
                    if (deadline != null && deadline > 0) {
                        actualStartTime = deadline
                        actualEndTime = deadline
                    }
                }

                val startSeconds = if (actualStartTime > 10_000_000_000L) actualStartTime / 1000.0 else actualStartTime.toDouble()
                val endSeconds = if (actualEndTime > 10_000_000_000L) actualEndTime / 1000.0 else actualEndTime.toDouble()

                val startDate = NSDate.dateWithTimeIntervalSince1970(startSeconds)
                val endDate = NSDate.dateWithTimeIntervalSince1970(endSeconds)

                val itemDateStr = dateFormatter.stringFromDate(startDate)
                val itemEndDateStr = dateFormatter.stringFromDate(endDate)

                val startTimeStr = timeFormatter.stringFromDate(startDate)
                val endTimeStr = timeFormatter.stringFromDate(endDate)

                val timeString = if (entity.isAllDay == 1L) {
                    allDayText
                } else if (entity.type == "EVENT" && actualEndTime > actualStartTime) {
                    "$startTimeStr - $endTimeStr"
                } else {
                    startTimeStr
                }

                val isCompleted = entity.status == "COMPLETED"
                if (todayStr in itemDateStr..itemEndDateStr || itemDateStr == todayStr) {
                    todayItems.add(
                        IosWidgetTaskItem(
                            id = entity.id,
                            title = entity.title,
                            timeString = timeString,
                            type = entity.type,
                            isCompleted = isCompleted
                        )
                    )
                }

                val diffDays = (startSeconds - now.timeIntervalSince1970) / (60.0 * 60.0 * 24.0)
                if (diffDays >= -1.0 && diffDays <= 7.0) {
                    val dayName = dayNameFormatter.stringFromDate(startDate)
                    weekItems.add(
                        IosWidgetTaskItem(
                            id = entity.id,
                            title = entity.title,
                            timeString = "$dayName • $timeString",
                            type = entity.type,
                            isCompleted = isCompleted
                        )
                    )
                }
            }

            val widgetPresets: List<IosWidgetQuickPreset> = if (savedPresets.isNotEmpty()) {
                savedPresets.take(6).map { entity ->
                    val parsedSlots = runCatching {
                        jsonCodec.decodeFromString<List<String>>(entity.timeSlots)
                    }.getOrNull().orEmpty().ifEmpty {
                        TimeSlotRange.DEFAULT_SLOTS.map { it.toStorageString() }
                    }
                    IosWidgetQuickPreset(
                        id = entity.id,
                        title = entity.title,
                        iconKey = entity.iconKey,
                        color = entity.color,
                        timeSlots = parsedSlots.take(4),
                        defaultRoomId = entity.defaultRoomId,
                        isSuggested = false
                    )
                }
            } else {
                QuickPresetAnalyzer.analyze(historicalEvents, maxResults = 6).map { candidate ->
                    IosWidgetQuickPreset(
                        id = "suggested_${candidate.title.trim().lowercase().replace(" ", "_")}",
                        title = candidate.title,
                        iconKey = candidate.iconKey,
                        color = null,
                        timeSlots = candidate.timeSlots.map { it.toStorageString() }.take(4),
                        defaultRoomId = null,
                        isSuggested = true
                    )
                }
            }

            val widgetRooms = planRooms.take(3).map { room ->
                IosWidgetQuickRoom(id = room.id, name = room.name)
            }

            val payload = IosWidgetPayload(
                todayHeader = todayHeader,
                weekHeader = weekHeader,
                tabToday = tabToday,
                tabWeek = tabWeek,
                noTasksText = noTasksText,
                todayDateSub = todayDateSub,
                todayTasks = todayItems,
                weekTasks = weekItems,
                isPremium = isPremium,
                quickAddUsedToday = effectiveUsedToday,
                quickAddDailyLimit = SessionPreferences.DEFAULT_QUICK_ADD_DAILY_LIMIT_FREE,
                quickAddQuotaDate = todayIsoDate,
                quickPresets = widgetPresets,
                quickRooms = widgetRooms,
                quickAddTitle = if (isTurkish) "Hızlı Ekle" else "Quick Add",
                quickSelectEventLabel = if (isTurkish) "Etkinlik Seç" else "Select Event",
                quickSelectTimeLabel = if (isTurkish) "Gün & Saat" else "Day & Time",
                quickConfirmLabel = if (isTurkish) "Ekle" else "Add Event",
                quickTodayLabel = if (isTurkish) "Bugün" else "Today",
                quickTomorrowLabel = if (isTurkish) "Yarın" else "Tomorrow",
                quickJustMeLabel = if (isTurkish) "Sadece Ben" else "Just Me",
                quickCancelLabel = if (isTurkish) "İptal" else "Cancel",
                quickBackLabel = if (isTurkish) "Geri" else "Back",
                quickNoPresetsText = if (isTurkish) "Henüz hızlı şablon yok. Planora'dan ekleyebilirsin." else "No quick templates yet. Add in Planora.",
                quickPremiumTitle = if (isTurkish) "Günlük Ücretsiz Hakkın Doldu (1/1)" else "Daily Free Limit Reached (1/1)",
                quickPremiumDesc = if (isTurkish) "Sınırsız hızlı ekleme için Planora Premium'a geç." else "Upgrade to Planora Premium for unlimited Quick-Add.",
                quickPremiumCta = if (isTurkish) "Premium'a Geç" else "Upgrade to Premium",
                quickAddedToast = if (isTurkish) "Eklendi" else "Added"
            )

            val fullJson = jsonCodec.encodeToString(payload)
            groupDefaults?.setObject(fullJson, forKey = WIDGET_DATA_KEY)
            groupDefaults?.synchronize()

            stdDefaults.setObject(fullJson, forKey = WIDGET_DATA_KEY)
            stdDefaults.synchronize()

            println("IosWidgetBridge synced: presets=${widgetPresets.size}, today=${todayItems.size}, groupDefaultsOk=${groupDefaults != null}")
            onWidgetDataReloadRequested?.invoke()
        } catch (e: Throwable) {
            println("IosWidgetBridge syncWidgetData error: ${e.message}")
        }
    }
}
