package com.yusufteker.planora.android.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import com.yusufteker.planora.R

/**
 * Helper object for notifying Android Home Screen Widgets when task or calendar data changes.
 *
 * Uses [AppWidgetManager.notifyAppWidgetViewDataChanged] to refresh list data
 * without triggering a full widget rebuild (which would cause visible flicker
 * and reset tab toggle state).
 */
object PlanoraWidgetUpdater {

    const val ACTION_REFRESH_WIDGETS = "com.yusufteker.planora.ACTION_REFRESH_WIDGETS"
    const val ACTION_TOGGLE_VIEW_MODE = "com.yusufteker.planora.ACTION_TOGGLE_VIEW_MODE"
    const val ACTION_QUICK_ADD_OPEN = "com.yusufteker.planora.ACTION_QUICK_ADD_OPEN"
    const val ACTION_QUICK_ADD_SELECT_PRESET = "com.yusufteker.planora.ACTION_QUICK_ADD_SELECT_PRESET"
    const val ACTION_QUICK_ADD_SELECT_DAY = "com.yusufteker.planora.ACTION_QUICK_ADD_SELECT_DAY"
    const val ACTION_QUICK_ADD_STEP_DAY = "com.yusufteker.planora.ACTION_QUICK_ADD_STEP_DAY"
    const val ACTION_QUICK_ADD_ADJUST_CUSTOM_TIME = "com.yusufteker.planora.ACTION_QUICK_ADD_ADJUST_CUSTOM_TIME"
    const val ACTION_QUICK_ADD_SELECT_SLOT = "com.yusufteker.planora.ACTION_QUICK_ADD_SELECT_SLOT"
    const val ACTION_QUICK_ADD_SELECT_ROOM = "com.yusufteker.planora.ACTION_QUICK_ADD_SELECT_ROOM"
    const val ACTION_QUICK_ADD_CONFIRM = "com.yusufteker.planora.ACTION_QUICK_ADD_CONFIRM"
    const val ACTION_QUICK_ADD_BACK = "com.yusufteker.planora.ACTION_QUICK_ADD_BACK"
    const val ACTION_QUICK_ADD_CANCEL = "com.yusufteker.planora.ACTION_QUICK_ADD_CANCEL"

    const val EXTRA_VIEW_MODE = "extra_view_mode"
    const val EXTRA_SELECTED_DATE = "extra_selected_date"
    const val EXTRA_TASK_ID = "extra_task_id"
    const val EXTRA_TASK_TYPE = "extra_task_type"
    const val EXTRA_PRESET_ID = "extra_preset_id"
    const val EXTRA_PRESET_TITLE = "extra_preset_title"
    const val EXTRA_PRESET_COLOR = "extra_preset_color"
    const val EXTRA_PRESET_SLOTS = "extra_preset_slots"
    const val EXTRA_PRESET_IS_SUGGESTED = "extra_preset_is_suggested"
    const val EXTRA_PRESET_DEFAULT_ROOM = "extra_preset_default_room"
    const val EXTRA_DAY_OFFSET = "extra_day_offset"
    const val EXTRA_DAY_DELTA = "extra_day_delta"
    const val EXTRA_IS_START_TIME = "extra_is_start_time"
    const val EXTRA_DELTA_MINUTES = "extra_delta_minutes"
    const val EXTRA_SLOT_STORAGE = "extra_slot_storage"
    const val EXTRA_ROOM_ID = "extra_room_id"

    /**
     * Refreshes all Planora home screen widgets' list data.
     *
     * This only triggers [android.widget.RemoteViewsService.RemoteViewsFactory.onDataSetChanged]
     * to reload task items — it does NOT rebuild the widget layout, so the toggle tab
     * state is preserved and there's no visible flicker.
     */
    fun updateAllWidgets(context: Context) {
        try {
            val manager = AppWidgetManager.getInstance(context)
            val todayIds = manager.getAppWidgetIds(
                ComponentName(context, PlanoraTodayWidgetProvider::class.java)
            )
            if (todayIds.isNotEmpty()) {
                val prefs = context.getSharedPreferences(
                    PlanoraTodayWidgetProvider.PREFS_NAME,
                    Context.MODE_PRIVATE
                )
                val listIds = mutableListOf<Int>()
                val quickAddIds = mutableListOf<Int>()
                for (id in todayIds) {
                    val mode = prefs.getString(PlanoraTodayWidgetProvider.KEY_VIEW_MODE + id, null)
                        ?: prefs.getString(PlanoraTodayWidgetProvider.KEY_GLOBAL_VIEW_MODE, PlanoraTodayWidgetProvider.MODE_TODAY)
                    if (mode == PlanoraTodayWidgetProvider.MODE_QUICK_ADD) {
                        quickAddIds.add(id)
                    } else {
                        listIds.add(id)
                    }
                }
                if (listIds.isNotEmpty()) {
                    manager.notifyAppWidgetViewDataChanged(listIds.toIntArray(), R.id.widget_today_list)
                }
                for (id in quickAddIds) {
                    val refreshIntent = android.content.Intent(context, PlanoraTodayWidgetProvider::class.java).apply {
                        action = ACTION_REFRESH_WIDGETS
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                    }
                    context.sendBroadcast(refreshIntent)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
