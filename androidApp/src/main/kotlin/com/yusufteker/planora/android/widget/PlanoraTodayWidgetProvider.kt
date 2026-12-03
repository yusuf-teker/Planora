package com.yusufteker.planora.android.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import com.yusufteker.planora.MainActivity
import com.yusufteker.planora.R
import com.yusufteker.planora.core.database.PlanoraDatabase
import com.yusufteker.planora.core.preferences.SessionPreferences
import com.yusufteker.planora.core.utils.TimeSlotRange
import com.yusufteker.planora.core.utils.getCurrentTimeMs
import com.yusufteker.planora.feature.home.domain.model.QuickAddResult
import com.yusufteker.planora.feature.home.domain.model.QuickEventPreset
import com.yusufteker.planora.feature.home.domain.repository.QuickEventPresetRepository
import com.yusufteker.planora.feature.home.domain.use_case.CreateEventFromPresetUseCase
import com.yusufteker.planora.feature.home.domain.use_case.SuggestFrequentPresetsUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import org.koin.core.component.KoinComponent
import org.koin.core.context.GlobalContext
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

/**
 * BroadcastReceiver for the Today / Weekly Tasks & Interactive Quick-Add AppWidget.
 *
 * Supports:
 * - Viewing Today's and This Week's tasks & events.
 * - Switching to an interactive step-by-step Quick Event Add wizard via the header bolt (`⚡`) button:
 *   Step 0 (Preset) -> Step 1 (Day & Time Range) -> Step 2 (Room & Confirm) -> Saves directly offline-first.
 * - Enforces the 1/day Free Quick-Add quota, redirecting to `planora://premium` when exhausted.
 */
class PlanoraTodayWidgetProvider : AppWidgetProvider(), KoinComponent {

    companion object {
        const val PREFS_NAME = "com.yusufteker.planora.today_widget_prefs"
        const val KEY_VIEW_MODE = "view_mode_"
        const val KEY_GLOBAL_VIEW_MODE = "view_mode_global"
        const val MODE_TODAY = "TODAY"
        const val MODE_WEEK = "WEEK"
        const val MODE_QUICK_ADD = "QUICK_ADD"

        private const val KEY_QUICK_STEP = "quick_step_"
        private const val KEY_QUICK_PRESET_ID = "quick_preset_id_"
        private const val KEY_QUICK_PRESET_TITLE = "quick_preset_title_"
        private const val KEY_QUICK_PRESET_COLOR = "quick_preset_color_"
        private const val KEY_QUICK_PRESET_SLOTS = "quick_preset_slots_"
        private const val KEY_QUICK_PRESET_SUGGESTED = "quick_preset_suggested_"
        private const val KEY_QUICK_DAY_OFFSET = "quick_day_offset_"
        private const val KEY_QUICK_SLOT = "quick_slot_"
        private const val KEY_QUICK_ROOM_ID = "quick_room_id_"
        private const val KEY_QUICK_CUSTOM_START = "quick_custom_start_"
        private const val KEY_QUICK_CUSTOM_END = "quick_custom_end_"

        private const val STEP_PRESETS = 0
        private const val STEP_DAY_TIME = 1
        private const val STEP_ROOM_CONFIRM = 2
        private const val STEP_PREMIUM = 3

        private val PRESET_BUTTON_IDS = intArrayOf(
            R.id.btn_preset_0,
            R.id.btn_preset_1,
            R.id.btn_preset_2,
            R.id.btn_preset_3,
            R.id.btn_preset_4,
            R.id.btn_preset_5
        )
        private val SLOT_BUTTON_IDS = intArrayOf(
            R.id.btn_slot_0,
            R.id.btn_slot_1,
            R.id.btn_slot_2
        )
        private val ROOM_BUTTON_IDS = intArrayOf(
            R.id.btn_room_0,
            R.id.btn_room_1,
            R.id.btn_room_2
        )
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val quickAddIds = mutableListOf<Int>()
        for (appWidgetId in appWidgetIds) {
            val mode = prefs.getString(KEY_VIEW_MODE + appWidgetId, null)
                ?: prefs.getString(KEY_GLOBAL_VIEW_MODE, MODE_TODAY)
                ?: MODE_TODAY
            if (mode == MODE_QUICK_ADD) {
                quickAddIds.add(appWidgetId)
            } else {
                updateTasksAppWidget(context, appWidgetManager, appWidgetId, mode)
            }
        }
        if (quickAddIds.isNotEmpty()) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    quickAddIds.forEach { id ->
                        updateQuickAddWidget(context, appWidgetManager, id)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        when (action) {
            PlanoraWidgetUpdater.ACTION_TOGGLE_VIEW_MODE -> {
                val newMode = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_VIEW_MODE) ?: MODE_TODAY
                val editor = prefs.edit()
                editor.putString(KEY_GLOBAL_VIEW_MODE, newMode)
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    clearWizardState(editor, appWidgetId)
                    editor.putString(KEY_VIEW_MODE + appWidgetId, newMode)
                    editor.commit()
                    updateTasksAppWidget(context, appWidgetManager, appWidgetId, newMode)
                } else {
                    val ids = appWidgetManager.getAppWidgetIds(
                        ComponentName(context, PlanoraTodayWidgetProvider::class.java)
                    )
                    for (id in ids) {
                        clearWizardState(editor, id)
                        editor.putString(KEY_VIEW_MODE + id, newMode)
                    }
                    editor.commit()
                    for (id in ids) {
                        updateTasksAppWidget(context, appWidgetManager, id, newMode)
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_REFRESH_WIDGETS -> {
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    val currentMode = prefs.getString(KEY_VIEW_MODE + appWidgetId, null)
                        ?: prefs.getString(KEY_GLOBAL_VIEW_MODE, MODE_TODAY)
                        ?: MODE_TODAY
                    if (currentMode == MODE_QUICK_ADD) {
                        val pendingResult = goAsync()
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                            } finally {
                                pendingResult.finish()
                            }
                        }
                    } else {
                        updateTasksAppWidget(context, appWidgetManager, appWidgetId, currentMode)
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_OPEN -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val canUse = canUseQuickAddSafe()
                        val editor = prefs.edit()
                        clearWizardState(editor, appWidgetId)
                        editor.putString(KEY_VIEW_MODE + appWidgetId, MODE_QUICK_ADD)
                        editor.putInt(KEY_QUICK_STEP + appWidgetId, if (canUse) STEP_PRESETS else STEP_PREMIUM)
                        editor.commit()
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_PRESET -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val presetId = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_PRESET_ID) ?: return
                val title = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_PRESET_TITLE) ?: return
                val color = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_PRESET_COLOR)
                val slots = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_PRESET_SLOTS) ?: ""
                val isSuggested = intent.getBooleanExtra(PlanoraWidgetUpdater.EXTRA_PRESET_IS_SUGGESTED, false)
                val defaultRoom = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_PRESET_DEFAULT_ROOM)

                prefs.edit().apply {
                    putString(KEY_VIEW_MODE + appWidgetId, MODE_QUICK_ADD)
                    putInt(KEY_QUICK_STEP + appWidgetId, STEP_DAY_TIME)
                    putString(KEY_QUICK_PRESET_ID + appWidgetId, presetId)
                    putString(KEY_QUICK_PRESET_TITLE + appWidgetId, title)
                    if (color != null) putString(KEY_QUICK_PRESET_COLOR + appWidgetId, color) else remove(KEY_QUICK_PRESET_COLOR + appWidgetId)
                    putString(KEY_QUICK_PRESET_SLOTS + appWidgetId, slots)
                    putBoolean(KEY_QUICK_PRESET_SUGGESTED + appWidgetId, isSuggested)
                    putInt(KEY_QUICK_DAY_OFFSET + appWidgetId, 0)
                    val defaultStart = defaultCustomStartMinutes()
                    putInt(KEY_QUICK_CUSTOM_START + appWidgetId, defaultStart)
                    putInt(KEY_QUICK_CUSTOM_END + appWidgetId, (defaultStart + 60).coerceAtMost(1410))
                    if (defaultRoom != null) putString(KEY_QUICK_ROOM_ID + appWidgetId, defaultRoom) else remove(KEY_QUICK_ROOM_ID + appWidgetId)
                    commit()
                }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_DAY -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val dayOffset = intent.getIntExtra(PlanoraWidgetUpdater.EXTRA_DAY_OFFSET, 0).coerceIn(0, 60)
                prefs.edit().apply {
                    putInt(KEY_QUICK_DAY_OFFSET + appWidgetId, dayOffset)
                    commit()
                }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_STEP_DAY -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val delta = intent.getIntExtra(PlanoraWidgetUpdater.EXTRA_DAY_DELTA, 0)
                val current = prefs.getInt(KEY_QUICK_DAY_OFFSET + appWidgetId, 0)
                val next = (current + delta).coerceIn(0, 60)
                prefs.edit().apply {
                    putInt(KEY_QUICK_DAY_OFFSET + appWidgetId, next)
                    commit()
                }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_ADJUST_CUSTOM_TIME -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val isStart = intent.getBooleanExtra(PlanoraWidgetUpdater.EXTRA_IS_START_TIME, true)
                val deltaMinutes = intent.getIntExtra(PlanoraWidgetUpdater.EXTRA_DELTA_MINUTES, 30)
                prefs.edit().apply {
                    if (isStart) {
                        val currentStart = getCustomStartMinutes(prefs, appWidgetId)
                        val currentEnd = getCustomEndMinutes(prefs, appWidgetId)
                        val newStart = (currentStart + deltaMinutes).coerceIn(0, 1380)
                        val minEnd = (newStart + 30).coerceAtMost(1410)
                        val newEnd = if (currentEnd < minEnd) minEnd else currentEnd
                        putInt(KEY_QUICK_CUSTOM_START + appWidgetId, newStart)
                        putInt(KEY_QUICK_CUSTOM_END + appWidgetId, newEnd)
                    } else {
                        val currentStart = getCustomStartMinutes(prefs, appWidgetId)
                        val currentEnd = getCustomEndMinutes(prefs, appWidgetId)
                        val minEnd = (currentStart + 30).coerceAtMost(1410)
                        val newEnd = (currentEnd + deltaMinutes).coerceIn(minEnd, 1410)
                        putInt(KEY_QUICK_CUSTOM_END + appWidgetId, newEnd)
                    }
                    commit()
                }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_SLOT -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val slotStorage = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_SLOT_STORAGE) ?: return
                prefs.edit().apply {
                    putString(KEY_QUICK_SLOT + appWidgetId, slotStorage)
                    putInt(KEY_QUICK_STEP + appWidgetId, STEP_ROOM_CONFIRM)
                    commit()
                }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_ROOM -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val roomId = intent.getStringExtra(PlanoraWidgetUpdater.EXTRA_ROOM_ID)
                prefs.edit().apply {
                    if (roomId.isNullOrBlank()) remove(KEY_QUICK_ROOM_ID + appWidgetId)
                    else putString(KEY_QUICK_ROOM_ID + appWidgetId, roomId)
                    commit()
                }
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_BACK -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val currentStep = prefs.getInt(KEY_QUICK_STEP + appWidgetId, STEP_PRESETS)
                val prevStep = when (currentStep) {
                    STEP_ROOM_CONFIRM -> STEP_DAY_TIME
                    STEP_DAY_TIME -> STEP_PRESETS
                    else -> STEP_PRESETS
                }
                prefs.edit().putInt(KEY_QUICK_STEP + appWidgetId, prevStep).commit()
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_CANCEL -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val fallbackMode = prefs.getString(KEY_GLOBAL_VIEW_MODE, MODE_TODAY)
                    ?.takeIf { it == MODE_TODAY || it == MODE_WEEK }
                    ?: MODE_TODAY
                val editor = prefs.edit()
                clearWizardState(editor, appWidgetId)
                editor.putString(KEY_VIEW_MODE + appWidgetId, fallbackMode)
                editor.commit()
                updateTasksAppWidget(context, appWidgetManager, appWidgetId, fallbackMode)
            }

            PlanoraWidgetUpdater.ACTION_QUICK_ADD_CONFIRM -> {
                if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
                val pendingResult = goAsync()
                CoroutineScope(Dispatchers.IO).launch {
                    try {
                        val presetId = prefs.getString(KEY_QUICK_PRESET_ID + appWidgetId, null)
                        val title = prefs.getString(KEY_QUICK_PRESET_TITLE + appWidgetId, null)
                        val color = prefs.getString(KEY_QUICK_PRESET_COLOR + appWidgetId, null)
                        val isSuggested = prefs.getBoolean(KEY_QUICK_PRESET_SUGGESTED + appWidgetId, false)
                        val dayOffset = prefs.getInt(KEY_QUICK_DAY_OFFSET + appWidgetId, 0)
                        val slotRaw = prefs.getString(KEY_QUICK_SLOT + appWidgetId, null)
                        val roomId = prefs.getString(KEY_QUICK_ROOM_ID + appWidgetId, null)

                        if (!canUseQuickAddSafe()) {
                            prefs.edit().apply {
                                putString(KEY_VIEW_MODE + appWidgetId, MODE_QUICK_ADD)
                                putInt(KEY_QUICK_STEP + appWidgetId, STEP_PREMIUM)
                                commit()
                            }
                            updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                            return@launch
                        }

                        // Switch mode to TODAY before createUseCase runs so any triggered widget refresh keeps TODAY visible
                        prefs.edit().apply {
                            clearWizardState(this, appWidgetId)
                            putString(KEY_VIEW_MODE + appWidgetId, MODE_TODAY)
                            putString(KEY_GLOBAL_VIEW_MODE, MODE_TODAY)
                            commit()
                        }

                        val koin = GlobalContext.getOrNull()
                        val createUseCase = runCatching { koin?.get<CreateEventFromPresetUseCase>() }.getOrNull()
                        val slot = slotRaw?.let { TimeSlotRange.parse(it) }
                        if (createUseCase != null && presetId != null && title != null && slot != null) {
                            val tz = TimeZone.currentSystemDefault()
                            val today = Instant.fromEpochMilliseconds(getCurrentTimeMs()).toLocalDateTime(tz).date
                            val targetDate = today.plus(dayOffset, DateTimeUnit.DAY)
                            val preset = QuickEventPreset(
                                id = presetId,
                                title = title,
                                color = color,
                                timeSlots = listOf(slot),
                                defaultRoomId = roomId,
                                isSuggested = isSuggested
                            )
                            val result = createUseCase(
                                preset = preset,
                                date = targetDate,
                                timeSlot = slot,
                                roomId = roomId
                            )
                            if (result is QuickAddResult.QuotaExceeded) {
                                prefs.edit().apply {
                                    putString(KEY_VIEW_MODE + appWidgetId, MODE_QUICK_ADD)
                                    putInt(KEY_QUICK_STEP + appWidgetId, STEP_PREMIUM)
                                    commit()
                                }
                                updateQuickAddWidget(context, appWidgetManager, appWidgetId)
                                return@launch
                            }
                        }

                        updateTasksAppWidget(context, appWidgetManager, appWidgetId, MODE_TODAY)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private suspend fun canUseQuickAddSafe(): Boolean {
        val koin = GlobalContext.getOrNull() ?: return true
        val sessionPrefs = runCatching { koin.get<SessionPreferences>() }.getOrNull() ?: return true
        return runCatching { sessionPrefs.canUseQuickAdd() }.getOrDefault(true)
    }

    private fun clearWizardState(editor: SharedPreferences.Editor, appWidgetId: Int) {
        editor.remove(KEY_QUICK_STEP + appWidgetId)
        editor.remove(KEY_QUICK_PRESET_ID + appWidgetId)
        editor.remove(KEY_QUICK_PRESET_TITLE + appWidgetId)
        editor.remove(KEY_QUICK_PRESET_COLOR + appWidgetId)
        editor.remove(KEY_QUICK_PRESET_SLOTS + appWidgetId)
        editor.remove(KEY_QUICK_PRESET_SUGGESTED + appWidgetId)
        editor.remove(KEY_QUICK_DAY_OFFSET + appWidgetId)
        editor.remove(KEY_QUICK_SLOT + appWidgetId)
        editor.remove(KEY_QUICK_ROOM_ID + appWidgetId)
        editor.remove(KEY_QUICK_CUSTOM_START + appWidgetId)
        editor.remove(KEY_QUICK_CUSTOM_END + appWidgetId)
    }

    /**
     * Rebuilds the widget in Today or Week list mode.
     */
    private fun updateTasksAppWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        mode: String
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_today_tasks)
        views.setViewVisibility(R.id.widget_today_date_sub, View.VISIBLE)
        views.setViewVisibility(R.id.widget_tasks_container, View.VISIBLE)
        views.setViewVisibility(R.id.widget_quick_add_container, View.GONE)

        applyModeToViews(context, views, mode)
        setupTabClickIntents(context, views, appWidgetId)
        setupHeaderClickIntent(context, views, appWidgetId, mode)

        val adapterIntent = Intent(context, TodayTasksRemoteViewsService::class.java).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            data = Uri.parse("planora://today_widget/$appWidgetId")
        }
        views.setRemoteAdapter(R.id.widget_today_list, adapterIntent)
        views.setEmptyView(R.id.widget_today_list, R.id.widget_today_empty)

        val appIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val appPendingIntent = PendingIntent.getActivity(
            context, appWidgetId * 100 + 3, appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        views.setPendingIntentTemplate(R.id.widget_today_list, appPendingIntent)

        appWidgetManager.updateAppWidget(appWidgetId, views)
        appWidgetManager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_today_list)
    }

    /**
     * Rebuilds the widget in Quick-Add Wizard mode (`MODE_QUICK_ADD`).
     */
    private suspend fun updateQuickAddWidget(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val step = prefs.getInt(KEY_QUICK_STEP + appWidgetId, STEP_PRESETS)

        val views = RemoteViews(context.packageName, R.layout.widget_today_tasks)
        views.setViewVisibility(R.id.widget_today_date_sub, View.GONE)
        views.setViewVisibility(R.id.widget_tasks_container, View.GONE)
        views.setViewVisibility(R.id.widget_quick_add_container, View.VISIBLE)

        // Header shows Quick Add title & active bolt tab
        views.setTextViewText(R.id.widget_today_header, context.getString(R.string.widget_quick_add_title))
        views.setTextViewText(R.id.widget_today_date_sub, formatTodaySub())

        views.setInt(R.id.btn_mode_today, "setBackgroundResource", R.drawable.widget_tab_unselected)
        views.setTextColor(R.id.btn_mode_today, Color.parseColor("#9CA3AF"))
        views.setInt(R.id.btn_mode_week, "setBackgroundResource", R.drawable.widget_tab_unselected)
        views.setTextColor(R.id.btn_mode_week, Color.parseColor("#9CA3AF"))
        views.setInt(R.id.btn_mode_quick_add, "setBackgroundResource", R.drawable.widget_tab_selected)

        setupTabClickIntents(context, views, appWidgetId)
        setupHeaderClickIntent(context, views, appWidgetId, MODE_TODAY)
        setupWizardNavigationIntents(context, views, appWidgetId, step)

        // Hide all step panels first
        views.setViewVisibility(R.id.quick_step_presets, View.GONE)
        views.setViewVisibility(R.id.quick_step_day_time, View.GONE)
        views.setViewVisibility(R.id.quick_step_room_confirm, View.GONE)
        views.setViewVisibility(R.id.quick_step_premium, View.GONE)

        when (step) {
            STEP_PRESETS -> renderStepPresets(context, views, appWidgetId)
            STEP_DAY_TIME -> renderStepDayTime(context, views, prefs, appWidgetId)
            STEP_ROOM_CONFIRM -> renderStepRoomConfirm(context, views, prefs, appWidgetId)
            STEP_PREMIUM -> renderStepPremium(context, views, appWidgetId)
        }

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }

    private suspend fun renderStepPresets(
        context: Context,
        views: RemoteViews,
        appWidgetId: Int
    ) {
        views.setViewVisibility(R.id.quick_step_presets, View.VISIBLE)
        views.setTextViewText(R.id.tv_quick_step_title, context.getString(R.string.widget_quick_step_select_event))

        val koin = GlobalContext.getOrNull()
        val presetRepo = runCatching { koin?.get<QuickEventPresetRepository>() }.getOrNull()
        val suggestUseCase = runCatching { koin?.get<SuggestFrequentPresetsUseCase>() }.getOrNull()

        val saved = runCatching { presetRepo?.getPresetsSnapshot() }.getOrNull().orEmpty()
        val presets = if (saved.isNotEmpty()) {
            saved.take(6)
        } else {
            runCatching { suggestUseCase?.fromDatabase() }.getOrNull().orEmpty().take(6)
        }

        if (presets.isEmpty()) {
            views.setViewVisibility(R.id.quick_presets_row_1, View.GONE)
            views.setViewVisibility(R.id.quick_presets_row_2, View.GONE)
            views.setViewVisibility(R.id.quick_presets_empty_container, View.VISIBLE)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context, appWidgetId * 100 + 80, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.btn_quick_open_app, openPending)
            return
        }

        views.setViewVisibility(R.id.quick_presets_empty_container, View.GONE)
        views.setViewVisibility(R.id.quick_presets_row_1, View.VISIBLE)
        views.setViewVisibility(R.id.quick_presets_row_2, if (presets.size > 3) View.VISIBLE else View.GONE)

        PRESET_BUTTON_IDS.forEachIndexed { idx, viewId ->
            val preset = presets.getOrNull(idx)
            if (preset == null) {
                views.setViewVisibility(viewId, View.INVISIBLE)
            } else {
                views.setViewVisibility(viewId, View.VISIBLE)
                views.setTextViewText(viewId, preset.title)
                val selectIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
                    action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_PRESET
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra(PlanoraWidgetUpdater.EXTRA_PRESET_ID, preset.id)
                    putExtra(PlanoraWidgetUpdater.EXTRA_PRESET_TITLE, preset.title)
                    putExtra(PlanoraWidgetUpdater.EXTRA_PRESET_COLOR, preset.color)
                    putExtra(
                        PlanoraWidgetUpdater.EXTRA_PRESET_SLOTS,
                        preset.timeSlots.joinToString(",") { it.toStorageString() }
                    )
                    putExtra(PlanoraWidgetUpdater.EXTRA_PRESET_IS_SUGGESTED, preset.isSuggested)
                    putExtra(PlanoraWidgetUpdater.EXTRA_PRESET_DEFAULT_ROOM, preset.defaultRoomId)
                    data = Uri.parse("planora://widget_quick/$appWidgetId/preset/$idx")
                }
                val pending = PendingIntent.getBroadcast(
                    context, appWidgetId * 100 + 20 + idx, selectIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(viewId, pending)
            }
        }
    }

    private fun defaultCustomStartMinutes(): Int {
        val cal = Calendar.getInstance()
        val total = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return (((total + 15) / 30) * 30).coerceIn(0, 1380)
    }

    private fun getCustomStartMinutes(prefs: SharedPreferences, appWidgetId: Int): Int {
        val raw = if (prefs.contains(KEY_QUICK_CUSTOM_START + appWidgetId)) {
            prefs.getInt(KEY_QUICK_CUSTOM_START + appWidgetId, 12 * 60)
        } else {
            defaultCustomStartMinutes()
        }
        return raw.coerceIn(0, 1380)
    }

    private fun getCustomEndMinutes(prefs: SharedPreferences, appWidgetId: Int): Int {
        val start = getCustomStartMinutes(prefs, appWidgetId)
        val minEnd = (start + 30).coerceAtMost(1410)
        val rawEnd = if (prefs.contains(KEY_QUICK_CUSTOM_END + appWidgetId)) {
            prefs.getInt(KEY_QUICK_CUSTOM_END + appWidgetId, (start + 60).coerceAtMost(1410))
        } else {
            (start + 60).coerceAtMost(1410)
        }
        return rawEnd.coerceIn(minEnd, 1410)
    }

    private fun formatMinutes(totalMinutes: Int): String {
        val m = ((totalMinutes % 1440) + 1440) % 1440
        val h = m / 60
        val min = m % 60
        return "${h.toString().padStart(2, '0')}:${min.toString().padStart(2, '0')}"
    }

    private fun renderStepDayTime(
        context: Context,
        views: RemoteViews,
        prefs: SharedPreferences,
        appWidgetId: Int
    ) {
        views.setViewVisibility(R.id.quick_step_day_time, View.VISIBLE)
        val title = prefs.getString(KEY_QUICK_PRESET_TITLE + appWidgetId, "") ?: ""
        views.setTextViewText(
            R.id.tv_quick_step_title,
            context.getString(R.string.widget_quick_step_select_time, title)
        )

        val selectedDayOffset = prefs.getInt(KEY_QUICK_DAY_OFFSET + appWidgetId, 0)
        val tz = TimeZone.currentSystemDefault()
        val today = Instant.fromEpochMilliseconds(getCurrentTimeMs()).toLocalDateTime(tz).date
        val thirdDayOffset = if (selectedDayOffset >= 2) selectedDayOffset else 2

        fun dayLabelFor(offset: Int): String = when (offset) {
            0 -> context.getString(R.string.widget_quick_today)
            1 -> context.getString(R.string.widget_quick_tomorrow)
            else -> {
                val d = today.plus(offset, DateTimeUnit.DAY)
                "${d.dayOfMonth}.${d.monthNumber.toString().padStart(2, '0')}"
            }
        }

        // Day Stepper < and >
        val prevDayIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_STEP_DAY
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(PlanoraWidgetUpdater.EXTRA_DAY_DELTA, -1)
            data = Uri.parse("planora://widget_quick/$appWidgetId/day_step/prev")
        }
        views.setOnClickPendingIntent(
            R.id.btn_day_prev,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 28, prevDayIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        views.setTextColor(
            R.id.btn_day_prev,
            if (selectedDayOffset > 0) Color.WHITE else Color.parseColor("#6B7280")
        )

        val nextDayIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_STEP_DAY
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(PlanoraWidgetUpdater.EXTRA_DAY_DELTA, 1)
            data = Uri.parse("planora://widget_quick/$appWidgetId/day_step/next")
        }
        views.setOnClickPendingIntent(
            R.id.btn_day_next,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 29, nextDayIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        // 3 Day Chips: Bugün (0), Yarın (1), d.MM (thirdDayOffset)
        val dayTargets = listOf(
            R.id.btn_day_0 to 0,
            R.id.btn_day_1 to 1,
            R.id.btn_day_2 to thirdDayOffset
        )
        dayTargets.forEachIndexed { idx, (viewId, targetOffset) ->
            views.setTextViewText(viewId, dayLabelFor(targetOffset))
            val isSelected = if (idx < 2) selectedDayOffset == targetOffset else selectedDayOffset >= 2
            views.setInt(
                viewId,
                "setBackgroundResource",
                if (isSelected) R.drawable.widget_chip_selected_bg else R.drawable.widget_chip_bg
            )
            val dayIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
                action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_DAY
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(PlanoraWidgetUpdater.EXTRA_DAY_OFFSET, targetOffset)
                data = Uri.parse("planora://widget_quick/$appWidgetId/day/$idx")
            }
            views.setOnClickPendingIntent(
                viewId,
                PendingIntent.getBroadcast(
                    context, appWidgetId * 100 + 30 + idx, dayIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }

        // Left column: 3 ready preset slots
        val slotsRaw = prefs.getString(KEY_QUICK_PRESET_SLOTS + appWidgetId, "") ?: ""
        val parsedSlots = slotsRaw.split(",")
            .mapNotNull { TimeSlotRange.parse(it) }
            .distinct()
            .toMutableList()
        val fallbacks = TimeSlotRange.DEFAULT_SLOTS + TimeSlotRange(9, 0, 10, 0)
        for (fb in fallbacks) {
            if (parsedSlots.size >= 3) break
            if (fb !in parsedSlots) parsedSlots.add(fb)
        }
        val slots = parsedSlots.take(3)

        SLOT_BUTTON_IDS.forEachIndexed { idx, viewId ->
            val slot = slots.getOrNull(idx)
            if (slot == null) {
                views.setViewVisibility(viewId, View.INVISIBLE)
            } else {
                views.setViewVisibility(viewId, View.VISIBLE)
                views.setTextViewText(viewId, slot.toStorageString())
                val slotIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
                    action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_SLOT
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra(PlanoraWidgetUpdater.EXTRA_SLOT_STORAGE, slot.toStorageString())
                    data = Uri.parse("planora://widget_quick/$appWidgetId/slot/$idx")
                }
                views.setOnClickPendingIntent(
                    viewId,
                    PendingIntent.getBroadcast(
                        context, appWidgetId * 100 + 40 + idx, slotIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }
        }

        // Right column: Custom Start/End -/+ stepper
        val customStartStr = formatMinutes(getCustomStartMinutes(prefs, appWidgetId))
        val customEndStr = formatMinutes(getCustomEndMinutes(prefs, appWidgetId))
        val customSlotStorage = "$customStartStr-$customEndStr"

        views.setTextViewText(R.id.tv_custom_start, customStartStr)
        views.setTextViewText(R.id.tv_custom_end, customEndStr)
        views.setTextViewText(R.id.btn_custom_apply, "✓ $customSlotStorage")

        val customAdjustButtons = listOf(
            Triple(R.id.btn_custom_start_minus, true, -30),
            Triple(R.id.btn_custom_start_plus, true, 30),
            Triple(R.id.btn_custom_end_minus, false, -30),
            Triple(R.id.btn_custom_end_plus, false, 30)
        )
        customAdjustButtons.forEachIndexed { idx, (viewId, isStart, deltaMin) ->
            val adjIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
                action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_ADJUST_CUSTOM_TIME
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                putExtra(PlanoraWidgetUpdater.EXTRA_IS_START_TIME, isStart)
                putExtra(PlanoraWidgetUpdater.EXTRA_DELTA_MINUTES, deltaMin)
                data = Uri.parse("planora://widget_quick/$appWidgetId/custom_adj/$idx")
            }
            views.setOnClickPendingIntent(
                viewId,
                PendingIntent.getBroadcast(
                    context, appWidgetId * 100 + 44 + idx, adjIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        }

        val applyCustomIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_SLOT
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(PlanoraWidgetUpdater.EXTRA_SLOT_STORAGE, customSlotStorage)
            data = Uri.parse("planora://widget_quick/$appWidgetId/slot/custom")
        }
        views.setOnClickPendingIntent(
            R.id.btn_custom_apply,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 49, applyCustomIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
    }

    private fun renderStepRoomConfirm(
        context: Context,
        views: RemoteViews,
        prefs: SharedPreferences,
        appWidgetId: Int
    ) {
        views.setViewVisibility(R.id.quick_step_room_confirm, View.VISIBLE)
        val title = prefs.getString(KEY_QUICK_PRESET_TITLE + appWidgetId, "") ?: ""
        val dayOffset = prefs.getInt(KEY_QUICK_DAY_OFFSET + appWidgetId, 0)
        val slotRaw = prefs.getString(KEY_QUICK_SLOT + appWidgetId, "") ?: ""
        val slotLabel = TimeSlotRange.parse(slotRaw)?.toDisplayString() ?: slotRaw
        val selectedRoomId = prefs.getString(KEY_QUICK_ROOM_ID + appWidgetId, null)

        val tz = TimeZone.currentSystemDefault()
        val today = Instant.fromEpochMilliseconds(getCurrentTimeMs()).toLocalDateTime(tz).date
        val dayLabel = when (dayOffset) {
            0 -> context.getString(R.string.widget_quick_today)
            1 -> context.getString(R.string.widget_quick_tomorrow)
            else -> {
                val d = today.plus(dayOffset, DateTimeUnit.DAY)
                "${d.dayOfMonth}.${d.monthNumber.toString().padStart(2, '0')}"
            }
        }

        views.setTextViewText(
            R.id.tv_quick_step_title,
            context.getString(R.string.widget_quick_step_confirm, title)
        )
        views.setTextViewText(R.id.tv_quick_confirm_summary, "$title • $dayLabel $slotLabel")

        val db = runCatching { GlobalContext.getOrNull()?.get<PlanoraDatabase>() }.getOrNull()
        val rooms = runCatching { db?.planoraDatabaseQueries?.getAllPlanRooms()?.executeAsList() }.getOrNull().orEmpty().take(2)

        // Room 0 = Personal ("Sadece Ben")
        views.setTextViewText(R.id.btn_room_0, context.getString(R.string.widget_quick_just_me))
        views.setInt(
            R.id.btn_room_0,
            "setBackgroundResource",
            if (selectedRoomId == null) R.drawable.widget_chip_selected_bg else R.drawable.widget_chip_bg
        )
        val personalIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_ROOM
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(PlanoraWidgetUpdater.EXTRA_ROOM_ID, "")
            data = Uri.parse("planora://widget_quick/$appWidgetId/room/0")
        }
        views.setOnClickPendingIntent(
            R.id.btn_room_0,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 50, personalIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        for (i in 1..2) {
            val viewId = ROOM_BUTTON_IDS[i]
            val room = rooms.getOrNull(i - 1)
            if (room == null) {
                views.setViewVisibility(viewId, View.GONE)
            } else {
                views.setViewVisibility(viewId, View.VISIBLE)
                views.setTextViewText(viewId, room.name)
                views.setInt(
                    viewId,
                    "setBackgroundResource",
                    if (selectedRoomId == room.id) R.drawable.widget_chip_selected_bg else R.drawable.widget_chip_bg
                )
                val roomIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
                    action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_SELECT_ROOM
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    putExtra(PlanoraWidgetUpdater.EXTRA_ROOM_ID, room.id)
                    data = Uri.parse("planora://widget_quick/$appWidgetId/room/$i")
                }
                views.setOnClickPendingIntent(
                    viewId,
                    PendingIntent.getBroadcast(
                        context, appWidgetId * 100 + 50 + i, roomIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }
        }

        val confirmIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_CONFIRM
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            data = Uri.parse("planora://widget_quick/$appWidgetId/confirm")
        }
        views.setOnClickPendingIntent(
            R.id.btn_quick_confirm,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 60, confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
    }

    private fun renderStepPremium(
        context: Context,
        views: RemoteViews,
        appWidgetId: Int
    ) {
        views.setViewVisibility(R.id.quick_step_premium, View.VISIBLE)
        views.setTextViewText(R.id.tv_quick_step_title, context.getString(R.string.widget_quick_add_title))

        val premiumIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("planora://premium")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pending = PendingIntent.getActivity(
            context, appWidgetId * 100 + 70, premiumIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_quick_open_premium, pending)
    }

    private fun setupWizardNavigationIntents(
        context: Context,
        views: RemoteViews,
        appWidgetId: Int,
        step: Int
    ) {
        val showBack = step == STEP_DAY_TIME || step == STEP_ROOM_CONFIRM
        views.setViewVisibility(R.id.btn_quick_back, if (showBack) View.VISIBLE else View.GONE)

        val backIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_BACK
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            data = Uri.parse("planora://widget_quick/$appWidgetId/back")
        }
        views.setOnClickPendingIntent(
            R.id.btn_quick_back,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 11, backIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val cancelIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_CANCEL
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            data = Uri.parse("planora://widget_quick/$appWidgetId/cancel")
        }
        views.setOnClickPendingIntent(
            R.id.btn_quick_cancel,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 12, cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
    }

    private fun formatTodaySub(): String {
        val cal = Calendar.getInstance()
        val dfs = DateFormatSymbols(Locale.getDefault())
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        val monthName = dfs.months[cal.get(Calendar.MONTH)].replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
        val dayOfWeekName = dfs.weekdays[cal.get(Calendar.DAY_OF_WEEK)].replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
        }
        return "$dayOfMonth $monthName, $dayOfWeekName"
    }

    private fun applyModeToViews(context: Context, views: RemoteViews, mode: String) {
        val cal = Calendar.getInstance()
        val dfs = DateFormatSymbols(Locale.getDefault())

        views.setInt(R.id.btn_mode_quick_add, "setBackgroundResource", R.drawable.widget_tab_unselected)

        if (mode == MODE_WEEK) {
            views.setTextViewText(R.id.widget_today_header, context.getString(R.string.widget_this_week))
            views.setTextViewText(R.id.widget_empty_text, context.getString(R.string.widget_no_tasks_this_week))

            var dayOfWeek = cal.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY
            if (dayOfWeek < 0) dayOfWeek += 7

            val weekStartCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -dayOfWeek) }
            val weekEndCal = (weekStartCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 6) }

            val startDay = weekStartCal.get(Calendar.DAY_OF_MONTH)
            val startMonth = dfs.months[weekStartCal.get(Calendar.MONTH)].replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
            }
            val endDay = weekEndCal.get(Calendar.DAY_OF_MONTH)
            val endMonth = dfs.months[weekEndCal.get(Calendar.MONTH)].replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString()
            }

            val weekSubText = if (weekStartCal.get(Calendar.MONTH) == weekEndCal.get(Calendar.MONTH)) {
                "$startDay - $endDay $startMonth"
            } else {
                "$startDay $startMonth - $endDay $endMonth"
            }
            views.setTextViewText(R.id.widget_today_date_sub, weekSubText)

            views.setInt(R.id.btn_mode_today, "setBackgroundResource", R.drawable.widget_tab_unselected)
            views.setTextColor(R.id.btn_mode_today, Color.parseColor("#9CA3AF"))
            views.setInt(R.id.btn_mode_week, "setBackgroundResource", R.drawable.widget_tab_selected)
            views.setTextColor(R.id.btn_mode_week, Color.parseColor("#FFFFFF"))
        } else {
            views.setTextViewText(R.id.widget_today_header, context.getString(R.string.widget_today_name))
            views.setTextViewText(R.id.widget_empty_text, context.getString(R.string.widget_no_tasks_today))
            views.setTextViewText(R.id.widget_today_date_sub, formatTodaySub())

            views.setInt(R.id.btn_mode_today, "setBackgroundResource", R.drawable.widget_tab_selected)
            views.setTextColor(R.id.btn_mode_today, Color.parseColor("#FFFFFF"))
            views.setInt(R.id.btn_mode_week, "setBackgroundResource", R.drawable.widget_tab_unselected)
            views.setTextColor(R.id.btn_mode_week, Color.parseColor("#9CA3AF"))
        }
    }

    private fun setupTabClickIntents(context: Context, views: RemoteViews, appWidgetId: Int) {
        val todayTabIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_TOGGLE_VIEW_MODE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(PlanoraWidgetUpdater.EXTRA_VIEW_MODE, MODE_TODAY)
            data = Uri.parse("planora://widget_mode/${appWidgetId}/today")
        }
        views.setOnClickPendingIntent(
            R.id.btn_mode_today,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 1, todayTabIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val weekTabIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_TOGGLE_VIEW_MODE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(PlanoraWidgetUpdater.EXTRA_VIEW_MODE, MODE_WEEK)
            data = Uri.parse("planora://widget_mode/${appWidgetId}/week")
        }
        views.setOnClickPendingIntent(
            R.id.btn_mode_week,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 2, weekTabIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )

        val quickAddTabIntent = Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
            action = PlanoraWidgetUpdater.ACTION_QUICK_ADD_OPEN
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            data = Uri.parse("planora://widget_mode/${appWidgetId}/quick_add")
        }
        views.setOnClickPendingIntent(
            R.id.btn_mode_quick_add,
            PendingIntent.getBroadcast(
                context, appWidgetId * 100 + 5, quickAddTabIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
    }

    private fun setupHeaderClickIntent(
        context: Context,
        views: RemoteViews,
        appWidgetId: Int,
        mode: String
    ) {
        val headerAppIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(PlanoraWidgetUpdater.EXTRA_VIEW_MODE, mode)
        }
        val headerPendingIntent = PendingIntent.getActivity(
            context, appWidgetId * 100 + 4, headerAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        views.setOnClickPendingIntent(R.id.widget_header_title_container, headerPendingIntent)
    }
}
