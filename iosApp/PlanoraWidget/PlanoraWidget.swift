import WidgetKit
import SwiftUI
import AppIntents

struct WidgetTaskItem: Identifiable, Codable {
    let id: String
    let title: String
    let timeString: String
    let type: String
    let isCompleted: Bool
}

struct WidgetQuickPreset: Identifiable, Codable {
    let id: String
    let title: String
    let iconKey: String
    let color: String?
    let timeSlots: [String]
    let defaultRoomId: String?
    let isSuggested: Bool?
}

struct WidgetQuickRoom: Identifiable, Codable {
    let id: String
    let name: String
}

struct PendingWidgetTaskPayload: Codable {
    let id: String
    let presetId: String
    let title: String
    let startTimeMs: Int64
    let endTimeMs: Int64
    let roomId: String?
    let color: String?
    let isSuggested: Bool
}

struct WidgetDataPayload: Codable {
    let todayHeader: String?
    let weekHeader: String?
    let tabToday: String?
    let tabWeek: String?
    let noTasksText: String?
    let todayDateSub: String?
    let todayTasks: [WidgetTaskItem]?
    let weekTasks: [WidgetTaskItem]?
    let isPremium: Bool?
    let quickAddUsedToday: Int?
    let quickAddDailyLimit: Int?
    let quickAddQuotaDate: String?
    let quickPresets: [WidgetQuickPreset]?
    let quickRooms: [WidgetQuickRoom]?
    let quickAddTitle: String?
    let quickSelectEventLabel: String?
    let quickSelectTimeLabel: String?
    let quickConfirmLabel: String?
    let quickTodayLabel: String?
    let quickTomorrowLabel: String?
    let quickJustMeLabel: String?
    let quickCancelLabel: String?
    let quickBackLabel: String?
    let quickNoPresetsText: String?
    let quickPremiumTitle: String?
    let quickPremiumDesc: String?
    let quickPremiumCta: String?
    let quickAddedToast: String?
}

struct PlanoraWidgetEntry: TimelineEntry {
    let date: Date
    let payload: WidgetDataPayload?
    let stateToken: String
}

private enum WidgetStore {
    static let suiteName = "group.com.yusufteker.planora.widget"
    static let widgetDataKey = "widget_data_json"
    static let pendingTasksKey = "pending_widget_tasks_json"
    static let localUsedCountKey = "widget_local_used_count"
    static let localUsedDateKey = "widget_local_used_date"
    static let selectedTabKey = "selected_widget_tab"
    static let lastAgendaTabKey = "last_agenda_widget_tab"

    static var defaults: UserDefaults {
        UserDefaults(suiteName: suiteName) ?? UserDefaults.standard
    }

    static func loadPayload() -> WidgetDataPayload? {
        let jsonString = defaults.string(forKey: widgetDataKey) ?? UserDefaults.standard.string(forKey: widgetDataKey)
        guard let json = jsonString, let data = json.data(using: .utf8) else {
            return nil
        }
        return try? JSONDecoder().decode(WidgetDataPayload.self, from: data)
    }

    static func savePayload(_ payload: WidgetDataPayload) {
        guard let data = try? JSONEncoder().encode(payload),
              let str = String(data: data, encoding: .utf8) else { return }
        defaults.set(str, forKey: widgetDataKey)
        UserDefaults.standard.set(str, forKey: widgetDataKey)
    }

    static func todayIsoString() -> String {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone.current
        return f.string(from: Date())
    }

    static func canUseQuickAdd(payload: WidgetDataPayload?) -> Bool {
        if payload?.isPremium == true { return true }
        let limit = payload?.quickAddDailyLimit ?? 1
        let todayStr = todayIsoString()

        let syncedUsed = (payload?.quickAddQuotaDate == todayStr) ? (payload?.quickAddUsedToday ?? 0) : 0
        let localDate = defaults.string(forKey: localUsedDateKey)
        let localUsed = (localDate == todayStr) ? defaults.integer(forKey: localUsedCountKey) : 0
        return max(syncedUsed, localUsed) < limit
    }

    static func recordLocalUsage() {
        let todayStr = todayIsoString()
        let currentDate = defaults.string(forKey: localUsedDateKey)
        let currentCount = (currentDate == todayStr) ? defaults.integer(forKey: localUsedCountKey) : 0
        defaults.set(todayStr, forKey: localUsedDateKey)
        defaults.set(currentCount + 1, forKey: localUsedCountKey)
    }

    static func stepKey(_ ctx: String) -> String { "qa_step_\(ctx)" }
    static func presetIdKey(_ ctx: String) -> String { "qa_preset_id_\(ctx)" }
    static func presetTitleKey(_ ctx: String) -> String { "qa_preset_title_\(ctx)" }
    static func presetColorKey(_ ctx: String) -> String { "qa_preset_color_\(ctx)" }
    static func presetSuggestedKey(_ ctx: String) -> String { "qa_preset_suggested_\(ctx)" }
    static func dayOffsetKey(_ ctx: String) -> String { "qa_day_offset_\(ctx)" }
    static func slotKey(_ ctx: String) -> String { "qa_slot_\(ctx)" }
    static func roomIdKey(_ ctx: String) -> String { "qa_room_id_\(ctx)" }
    static func customStartKey(_ ctx: String) -> String { "qa_custom_start_\(ctx)" }
    static func customEndKey(_ ctx: String) -> String { "qa_custom_end_\(ctx)" }

    static func clearWizard(_ ctx: String) {
        defaults.removeObject(forKey: stepKey(ctx))
        defaults.removeObject(forKey: presetIdKey(ctx))
        defaults.removeObject(forKey: presetTitleKey(ctx))
        defaults.removeObject(forKey: presetColorKey(ctx))
        defaults.removeObject(forKey: presetSuggestedKey(ctx))
        defaults.removeObject(forKey: dayOffsetKey(ctx))
        defaults.removeObject(forKey: slotKey(ctx))
        defaults.removeObject(forKey: roomIdKey(ctx))
        defaults.removeObject(forKey: customStartKey(ctx))
        defaults.removeObject(forKey: customEndKey(ctx))
    }

    static func currentStateToken() -> String {
        let tab = defaults.integer(forKey: selectedTabKey)
        let mStep = defaults.string(forKey: stepKey("main")) ?? ""
        let mPreset = defaults.string(forKey: presetIdKey("main")) ?? ""
        let mDay = defaults.integer(forKey: dayOffsetKey("main"))
        let mStart = defaults.integer(forKey: customStartKey("main"))
        let mEnd = defaults.integer(forKey: customEndKey("main"))
        let mSlot = defaults.string(forKey: slotKey("main")) ?? ""
        let mRoom = defaults.string(forKey: roomIdKey("main")) ?? ""
        return "\(tab)|\(mStep):\(mPreset):\(mDay):\(mStart):\(mEnd):\(mSlot):\(mRoom)"
    }

    static func defaultCustomStartMinutes() -> Int {
        let cal = Calendar.current
        let comps = cal.dateComponents([.hour, .minute], from: Date())
        let total = (comps.hour ?? 12) * 60 + (comps.minute ?? 0)
        // Round to nearest 30 minutes (e.g. 14:34 -> 14:30, 14:46 -> 15:00)
        let rounded = ((total + 15) / 30) * 30
        return min(max(rounded, 0), 1380)
    }

    static func customStartMinutes(_ ctx: String) -> Int {
        let raw = (defaults.object(forKey: customStartKey(ctx)) as? Int) ?? defaultCustomStartMinutes()
        return min(max(raw, 0), 1380)
    }

    static func customEndMinutes(_ ctx: String) -> Int {
        let start = customStartMinutes(ctx)
        let minEnd = min(start + 30, 1410)
        let rawEnd = (defaults.object(forKey: customEndKey(ctx)) as? Int) ?? min(start + 60, 1410)
        return min(max(rawEnd, minEnd), 1410)
    }

    static func formatMinutes(_ totalMinutes: Int) -> String {
        let m = ((totalMinutes % 1440) + 1440) % 1440
        let h = m / 60
        let min = m % 60
        return String(format: "%02d:%02d", h, min)
    }

    static func paddedTimeSlots(from slots: [String]) -> [String] {
        var result: [String] = []
        for s in slots where !s.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            if !result.contains(s) {
                result.append(s)
            }
        }
        let fallbacks = ["12:00-13:00", "19:00-20:00", "20:00-21:00", "09:00-10:00", "18:00-19:00"]
        for fb in fallbacks {
            if result.count >= 3 { break }
            if !result.contains(fb) {
                result.append(fb)
            }
        }
        return Array(result.prefix(3))
    }

    static func parseSlot(_ raw: String) -> (sh: Int, sm: Int, eh: Int, em: Int)? {
        let cleaned = raw.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: " ", with: "")
        let parts = cleaned.split(separator: "-")
        guard parts.count == 2 else { return nil }
        let s = parts[0].split(separator: ":")
        let e = parts[1].split(separator: ":")
        guard s.count == 2, e.count == 2,
              let sh = Int(s[0]), let sm = Int(s[1]),
              let eh = Int(e[0]), let em = Int(e[1]) else { return nil }
        return (sh, sm, eh, em)
    }

    static func sfSymbol(for iconKey: String) -> String {
        switch iconKey {
        case "sports_tennis": return "tennisball.fill"
        case "self_improvement": return "figure.mind.and.body"
        case "fitness_center": return "dumbbell.fill"
        case "directions_run": return "figure.run"
        case "pool": return "figure.pool.swim"
        case "local_cafe": return "cup.and.saucer.fill"
        case "groups": return "person.2.fill"
        case "school": return "book.fill"
        default: return "calendar"
        }
    }
}

// MARK: - App Intents (iOS 17+)

@available(iOS 16.0, *)
struct SelectWidgetTabIntent: AppIntent {
    static var title: LocalizedStringResource = "Sekme Seç"
    static var description = IntentDescription("Bugün, Bu Hafta ve Hızlı Ekle sekmeleri arasında geçiş yapar.")

    @Parameter(title: "Tab Index")
    var tabIndex: Int

    init() { self.tabIndex = 0 }
    init(tabIndex: Int) { self.tabIndex = tabIndex }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        d.set(tabIndex, forKey: WidgetStore.selectedTabKey)
        UserDefaults.standard.set(tabIndex, forKey: WidgetStore.selectedTabKey)
        if tabIndex == 2 {
            WidgetStore.clearWizard("main")
            let payload = WidgetStore.loadPayload()
            let nextStep = WidgetStore.canUseQuickAdd(payload: payload) ? "presets" : "premium"
            d.set(nextStep, forKey: WidgetStore.stepKey("main"))
        } else if tabIndex == 0 || tabIndex == 1 {
            d.set(tabIndex, forKey: WidgetStore.lastAgendaTabKey)
            WidgetStore.clearWizard("main")
        }
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddSelectPresetIntent: AppIntent {
    static var title: LocalizedStringResource = "Etkinlik Seç"

    @Parameter(title: "Context") var contextKey: String
    @Parameter(title: "Preset ID") var presetId: String
    @Parameter(title: "Title") var presetTitle: String
    @Parameter(title: "Color") var presetColor: String
    @Parameter(title: "Default Room") var defaultRoomId: String
    @Parameter(title: "Suggested") var isSuggested: Bool

    init() {
        contextKey = "main"; presetId = ""; presetTitle = ""; presetColor = ""; defaultRoomId = ""; isSuggested = false
    }

    init(contextKey: String, preset: WidgetQuickPreset) {
        self.contextKey = contextKey
        self.presetId = preset.id
        self.presetTitle = preset.title
        self.presetColor = preset.color ?? ""
        self.defaultRoomId = preset.defaultRoomId ?? ""
        self.isSuggested = preset.isSuggested ?? false
    }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        let payload = WidgetStore.loadPayload()
        if !WidgetStore.canUseQuickAdd(payload: payload) {
            d.set("premium", forKey: WidgetStore.stepKey(contextKey))
            d.synchronize()
            WidgetCenter.shared.reloadAllTimelines()
            return .result()
        }
        d.set(presetId, forKey: WidgetStore.presetIdKey(contextKey))
        d.set(presetTitle, forKey: WidgetStore.presetTitleKey(contextKey))
        if !presetColor.isEmpty { d.set(presetColor, forKey: WidgetStore.presetColorKey(contextKey)) }
        else { d.removeObject(forKey: WidgetStore.presetColorKey(contextKey)) }
        d.set(isSuggested, forKey: WidgetStore.presetSuggestedKey(contextKey))
        d.set(0, forKey: WidgetStore.dayOffsetKey(contextKey))
        let startMins = WidgetStore.defaultCustomStartMinutes()
        d.set(startMins, forKey: WidgetStore.customStartKey(contextKey))
        d.set(min(startMins + 60, 1410), forKey: WidgetStore.customEndKey(contextKey))
        if !defaultRoomId.isEmpty { d.set(defaultRoomId, forKey: WidgetStore.roomIdKey(contextKey)) }
        else { d.removeObject(forKey: WidgetStore.roomIdKey(contextKey)) }
        d.set("day_time", forKey: WidgetStore.stepKey(contextKey))
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddSelectDayIntent: AppIntent {
    static var title: LocalizedStringResource = "Gün Seç"

    @Parameter(title: "Context") var contextKey: String
    @Parameter(title: "Day Offset") var dayOffset: Int

    init() { contextKey = "main"; dayOffset = 0 }
    init(contextKey: String, dayOffset: Int) {
        self.contextKey = contextKey
        self.dayOffset = dayOffset
    }

    func perform() async throws -> some IntentResult {
        let clamped = max(0, min(60, dayOffset))
        let d = WidgetStore.defaults
        d.set(clamped, forKey: WidgetStore.dayOffsetKey(contextKey))
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddStepDayIntent: AppIntent {
    static var title: LocalizedStringResource = "Tarihi Değiştir"

    @Parameter(title: "Context") var contextKey: String
    @Parameter(title: "Delta") var delta: Int

    init() { contextKey = "main"; delta = 1 }
    init(contextKey: String, delta: Int) {
        self.contextKey = contextKey
        self.delta = delta
    }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        let current = d.integer(forKey: WidgetStore.dayOffsetKey(contextKey))
        let next = max(0, min(60, current + delta))
        d.set(next, forKey: WidgetStore.dayOffsetKey(contextKey))
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddAdjustCustomTimeIntent: AppIntent {
    static var title: LocalizedStringResource = "Saati Ayarla"

    @Parameter(title: "Context") var contextKey: String
    @Parameter(title: "Is Start") var isStart: Bool
    @Parameter(title: "Delta Minutes") var deltaMinutes: Int

    init() { contextKey = "main"; isStart = true; deltaMinutes = 30 }
    init(contextKey: String, isStart: Bool, deltaMinutes: Int) {
        self.contextKey = contextKey
        self.isStart = isStart
        self.deltaMinutes = deltaMinutes
    }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        if isStart {
            let currentStart = WidgetStore.customStartMinutes(contextKey)
            let currentEnd = WidgetStore.customEndMinutes(contextKey)
            let newStart = min(max(currentStart + deltaMinutes, 0), 1380)
            let minEnd = min(newStart + 30, 1410)
            let newEnd = currentEnd < minEnd ? minEnd : currentEnd
            d.set(newStart, forKey: WidgetStore.customStartKey(contextKey))
            d.set(newEnd, forKey: WidgetStore.customEndKey(contextKey))
        } else {
            let currentStart = WidgetStore.customStartMinutes(contextKey)
            let currentEnd = WidgetStore.customEndMinutes(contextKey)
            let minEnd = min(currentStart + 30, 1410)
            let newEnd = min(max(currentEnd + deltaMinutes, minEnd), 1410)
            d.set(newEnd, forKey: WidgetStore.customEndKey(contextKey))
        }
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddSelectTimeIntent: AppIntent {
    static var title: LocalizedStringResource = "Saat Seç"

    @Parameter(title: "Context") var contextKey: String
    @Parameter(title: "Slot") var slotStorage: String

    init() { contextKey = "main"; slotStorage = "" }
    init(contextKey: String, slotStorage: String) {
        self.contextKey = contextKey
        self.slotStorage = slotStorage
    }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        d.set(slotStorage, forKey: WidgetStore.slotKey(contextKey))
        d.set("room_confirm", forKey: WidgetStore.stepKey(contextKey))
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddSelectRoomIntent: AppIntent {
    static var title: LocalizedStringResource = "Oda Seç"

    @Parameter(title: "Context") var contextKey: String
    @Parameter(title: "Room ID") var roomId: String

    init() { contextKey = "main"; roomId = "" }
    init(contextKey: String, roomId: String) {
        self.contextKey = contextKey
        self.roomId = roomId
    }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        if roomId.isEmpty {
            d.removeObject(forKey: WidgetStore.roomIdKey(contextKey))
        } else {
            d.set(roomId, forKey: WidgetStore.roomIdKey(contextKey))
        }
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddBackIntent: AppIntent {
    static var title: LocalizedStringResource = "Geri"

    @Parameter(title: "Context") var contextKey: String

    init() { contextKey = "main" }
    init(contextKey: String) { self.contextKey = contextKey }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        let current = d.string(forKey: WidgetStore.stepKey(contextKey)) ?? "presets"
        let prev = current == "room_confirm" ? "day_time" : "presets"
        d.set(prev, forKey: WidgetStore.stepKey(contextKey))
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddCancelIntent: AppIntent {
    static var title: LocalizedStringResource = "İptal"

    @Parameter(title: "Context") var contextKey: String

    init() { contextKey = "main" }
    init(contextKey: String) { self.contextKey = contextKey }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        WidgetStore.clearWizard(contextKey)
        let lastTab = d.integer(forKey: WidgetStore.lastAgendaTabKey)
        let fallbackTab = (lastTab == 1) ? 1 : 0
        d.set(fallbackTab, forKey: WidgetStore.selectedTabKey)
        UserDefaults.standard.set(fallbackTab, forKey: WidgetStore.selectedTabKey)
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

@available(iOS 16.0, *)
struct QuickAddConfirmIntent: AppIntent {
    static var title: LocalizedStringResource = "Etkinliği Ekle"

    @Parameter(title: "Context") var contextKey: String

    init() { contextKey = "main" }
    init(contextKey: String) { self.contextKey = contextKey }

    func perform() async throws -> some IntentResult {
        let d = WidgetStore.defaults
        var payload = WidgetStore.loadPayload()

        if !WidgetStore.canUseQuickAdd(payload: payload) {
            d.set("premium", forKey: WidgetStore.stepKey(contextKey))
            d.synchronize()
            WidgetCenter.shared.reloadAllTimelines()
            return .result()
        }

        let presetId = d.string(forKey: WidgetStore.presetIdKey(contextKey)) ?? ""
        let title = d.string(forKey: WidgetStore.presetTitleKey(contextKey)) ?? ""
        let color = d.string(forKey: WidgetStore.presetColorKey(contextKey))
        let isSuggested = d.bool(forKey: WidgetStore.presetSuggestedKey(contextKey))
        let dayOffset = d.integer(forKey: WidgetStore.dayOffsetKey(contextKey))
        let slotRaw = d.string(forKey: WidgetStore.slotKey(contextKey)) ?? ""
        let roomId = d.string(forKey: WidgetStore.roomIdKey(contextKey))

        guard !title.isEmpty, let parsed = WidgetStore.parseSlot(slotRaw) else {
            WidgetStore.clearWizard(contextKey)
            d.synchronize()
            WidgetCenter.shared.reloadAllTimelines()
            return .result()
        }

        let cal = Calendar.current
        let todayStart = cal.startOfDay(for: Date())
        guard let targetDay = cal.date(byAdding: .day, value: dayOffset, to: todayStart),
              let startDate = cal.date(bySettingHour: parsed.sh, minute: parsed.sm, second: 0, of: targetDay) else {
            return .result()
        }
        let endDayOffset = (parsed.eh < parsed.sh || (parsed.eh == parsed.sh && parsed.em <= parsed.sm)) ? 1 : 0
        guard let endBaseDay = cal.date(byAdding: .day, value: endDayOffset, to: targetDay),
              let endDate = cal.date(bySettingHour: parsed.eh, minute: parsed.em, second: 0, of: endBaseDay) else {
            return .result()
        }

        let startMs = Int64(startDate.timeIntervalSince1970 * 1000.0)
        let endMs = Int64(endDate.timeIntervalSince1970 * 1000.0)
        let newTaskId = "widget_\(UUID().uuidString)"

        // 1. Append to pending_widget_tasks_json for KMP SQLite ingestion
        var pending: [PendingWidgetTaskPayload] = []
        if let rawPending = d.string(forKey: WidgetStore.pendingTasksKey),
           let data = rawPending.data(using: .utf8),
           let decoded = try? JSONDecoder().decode([PendingWidgetTaskPayload].self, from: data) {
            pending = decoded
        }
        pending.append(
            PendingWidgetTaskPayload(
                id: newTaskId,
                presetId: presetId,
                title: title,
                startTimeMs: startMs,
                endTimeMs: endMs,
                roomId: roomId,
                color: color,
                isSuggested: isSuggested
            )
        )
        if let encodedPending = try? JSONEncoder().encode(pending),
           let pendingStr = String(data: encodedPending, encoding: .utf8) {
            d.set(pendingStr, forKey: WidgetStore.pendingTasksKey)
            UserDefaults.standard.set(pendingStr, forKey: WidgetStore.pendingTasksKey)
        }

        // 2. Record local usage for immediate quota enforcement
        WidgetStore.recordLocalUsage()

        // 3. Optimistically update widget_data_json so Today/Week lists reflect the new event immediately
        if let currentPayload = payload {
            let tf = DateFormatter()
            tf.dateFormat = "HH:mm"
            tf.timeZone = TimeZone.current
            let timeRangeStr = "\(tf.string(from: startDate)) - \(tf.string(from: endDate))"

            var updatedToday = currentPayload.todayTasks ?? []
            var updatedWeek = currentPayload.weekTasks ?? []

            if dayOffset == 0 {
                updatedToday.append(
                    WidgetTaskItem(id: newTaskId, title: title, timeString: timeRangeStr, type: "EVENT", isCompleted: false)
                )
            }
            if dayOffset >= 0 && dayOffset < 7 {
                let df = DateFormatter()
                df.dateFormat = "EEE"
                df.timeZone = TimeZone.current
                updatedWeek.append(
                    WidgetTaskItem(id: newTaskId, title: title, timeString: "\(df.string(from: startDate)) • \(timeRangeStr)", type: "EVENT", isCompleted: false)
                )
            }

            let updatedPayload = WidgetDataPayload(
                todayHeader: currentPayload.todayHeader,
                weekHeader: currentPayload.weekHeader,
                tabToday: currentPayload.tabToday,
                tabWeek: currentPayload.tabWeek,
                noTasksText: currentPayload.noTasksText,
                todayDateSub: currentPayload.todayDateSub,
                todayTasks: updatedToday,
                weekTasks: updatedWeek,
                isPremium: currentPayload.isPremium,
                quickAddUsedToday: (currentPayload.quickAddUsedToday ?? 0) + 1,
                quickAddDailyLimit: currentPayload.quickAddDailyLimit,
                quickAddQuotaDate: WidgetStore.todayIsoString(),
                quickPresets: currentPayload.quickPresets,
                quickRooms: currentPayload.quickRooms,
                quickAddTitle: currentPayload.quickAddTitle,
                quickSelectEventLabel: currentPayload.quickSelectEventLabel,
                quickSelectTimeLabel: currentPayload.quickSelectTimeLabel,
                quickConfirmLabel: currentPayload.quickConfirmLabel,
                quickTodayLabel: currentPayload.quickTodayLabel,
                quickTomorrowLabel: currentPayload.quickTomorrowLabel,
                quickJustMeLabel: currentPayload.quickJustMeLabel,
                quickCancelLabel: currentPayload.quickCancelLabel,
                quickBackLabel: currentPayload.quickBackLabel,
                quickNoPresetsText: currentPayload.quickNoPresetsText,
                quickPremiumTitle: currentPayload.quickPremiumTitle,
                quickPremiumDesc: currentPayload.quickPremiumDesc,
                quickPremiumCta: currentPayload.quickPremiumCta,
                quickAddedToast: currentPayload.quickAddedToast
            )
            WidgetStore.savePayload(updatedPayload)
            payload = updatedPayload
        }

        // 4. Reset wizard & return to Today tab (1:1 with Android)
        WidgetStore.clearWizard(contextKey)
        d.set(0, forKey: WidgetStore.selectedTabKey)
        d.set(0, forKey: WidgetStore.lastAgendaTabKey)
        UserDefaults.standard.set(0, forKey: WidgetStore.selectedTabKey)
        d.synchronize()
        WidgetCenter.shared.reloadAllTimelines()
        return .result()
    }
}

// MARK: - Timeline Provider

struct PlanoraWidgetProvider: TimelineProvider {
    func placeholder(in context: Context) -> PlanoraWidgetEntry {
        PlanoraWidgetEntry(date: Date(), payload: sampleData(), stateToken: "placeholder")
    }

    func getSnapshot(in context: Context, completion: @escaping (PlanoraWidgetEntry) -> Void) {
        let entry = PlanoraWidgetEntry(
            date: Date(),
            payload: WidgetStore.loadPayload() ?? sampleData(),
            stateToken: WidgetStore.currentStateToken()
        )
        completion(entry)
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<PlanoraWidgetEntry>) -> Void) {
        let entry = PlanoraWidgetEntry(
            date: Date(),
            payload: WidgetStore.loadPayload(),
            stateToken: WidgetStore.currentStateToken()
        )
        let nextUpdate = Calendar.current.date(byAdding: .minute, value: 15, to: Date())!
        let timeline = Timeline(entries: [entry], policy: .after(nextUpdate))
        completion(timeline)
    }

    private func sampleData() -> WidgetDataPayload {
        WidgetDataPayload(
            todayHeader: "Bugün",
            weekHeader: "Bu Hafta",
            tabToday: "Bugün",
            tabWeek: "Hafta",
            noTasksText: "Planlanmış görev yok",
            todayDateSub: "1 Ağustos, Cumartesi",
            todayTasks: [
                WidgetTaskItem(id: "1", title: "Ekip Toplantısı", timeString: "14:00 - 15:30", type: "EVENT", isCompleted: false),
                WidgetTaskItem(id: "2", title: "Raporu Hazırla", timeString: "17:00", type: "TASK", isCompleted: false)
            ],
            weekTasks: [],
            isPremium: false,
            quickAddUsedToday: 0,
            quickAddDailyLimit: 1,
            quickAddQuotaDate: WidgetStore.todayIsoString(),
            quickPresets: [
                WidgetQuickPreset(id: "p1", title: "Tenis", iconKey: "sports_tennis", color: "#10B981", timeSlots: ["12:00-13:00", "19:00-20:00", "20:00-21:00"], defaultRoomId: nil, isSuggested: false),
                WidgetQuickPreset(id: "p2", title: "Pilates", iconKey: "self_improvement", color: "#EC4899", timeSlots: ["12:00-13:00", "18:30-19:30"], defaultRoomId: nil, isSuggested: false),
                WidgetQuickPreset(id: "p3", title: "Fitness", iconKey: "fitness_center", color: "#4F46E5", timeSlots: ["08:00-09:00", "19:00-20:00"], defaultRoomId: nil, isSuggested: false)
            ],
            quickRooms: [],
            quickAddTitle: "Hızlı Ekle",
            quickSelectEventLabel: "Etkinlik Seç",
            quickSelectTimeLabel: "Gün & Saat",
            quickConfirmLabel: "Ekle",
            quickTodayLabel: "Bugün",
            quickTomorrowLabel: "Yarın",
            quickJustMeLabel: "Sadece Ben",
            quickCancelLabel: "İptal",
            quickBackLabel: "Geri",
            quickNoPresetsText: "Henüz hızlı şablon yok.",
            quickPremiumTitle: "Günlük Ücretsiz Hakkın Doldu (1/1)",
            quickPremiumDesc: "Sınırsız hızlı ekleme için Planora Premium'a geç.",
            quickPremiumCta: "Premium'a Geç",
            quickAddedToast: "Eklendi"
        )
    }
}

// MARK: - Main Widget Views

struct PlanoraWidgetEntryView: View {
    @Environment(\.widgetFamily) var family
    var entry: PlanoraWidgetEntry

    var selectedTab: Int {
        WidgetStore.defaults.integer(forKey: WidgetStore.selectedTabKey)
    }

    var body: some View {
        let activePayload = WidgetStore.loadPayload() ?? entry.payload
        let currentTasks = (selectedTab == 1 ? activePayload?.weekTasks : activePayload?.todayTasks) ?? []

        switch family {
        case .systemSmall:
            SmallWidgetView(entry: entry, payload: activePayload, currentTasks: currentTasks)
        default:
            MediumOrLargeWidgetView(
                entry: entry,
                payload: activePayload,
                family: family,
                selectedTab: selectedTab,
                currentTasks: currentTasks
            )
        }
    }
}

struct SmallWidgetView: View {
    var entry: PlanoraWidgetEntry
    var payload: WidgetDataPayload?
    var currentTasks: [WidgetTaskItem]

    var nextTask: WidgetTaskItem? {
        currentTasks.first { !$0.isCompleted } ?? currentTasks.first
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(payload?.todayHeader ?? "Bugün")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundColor(.white)
                    Text(payload?.todayDateSub ?? DateFormatter.localizedString(from: Date(), dateStyle: .short, timeStyle: .none))
                        .font(.system(size: 9))
                        .foregroundColor(Color(red: 0.61, green: 0.64, blue: 0.69))
                        .lineLimit(1)
                }
                Spacer()
                Image(systemName: "calendar.badge.clock")
                    .font(.system(size: 13))
                    .foregroundColor(Color(red: 0.23, green: 0.51, blue: 0.96))
            }

            Divider()
                .background(Color.white.opacity(0.12))

            if let item = nextTask {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 4) {
                        Image(systemName: item.type == "EVENT" ? "calendar" : (item.isCompleted ? "checkmark.circle.fill" : "circle"))
                            .font(.system(size: 11))
                            .foregroundColor(item.type == "EVENT" ? Color(red: 0.96, green: 0.62, blue: 0.04) : (item.isCompleted ? Color(red: 0.06, green: 0.73, blue: 0.51) : Color(red: 0.23, green: 0.51, blue: 0.96)))

                        Text(item.type == "EVENT" ? "ETKİNLİK" : "GÖREV")
                            .font(.system(size: 9, weight: .black))
                            .foregroundColor(item.type == "EVENT" ? Color(red: 0.96, green: 0.62, blue: 0.04) : Color(red: 0.23, green: 0.51, blue: 0.96))

                        Spacer(minLength: 0)
                    }

                    Text(item.title)
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(item.isCompleted ? Color(red: 0.42, green: 0.45, blue: 0.50) : .white)
                        .lineLimit(2)
                        .strikethrough(item.isCompleted)

                    Spacer(minLength: 0)

                    HStack(spacing: 4) {
                        Image(systemName: "clock")
                            .font(.system(size: 9))
                        Text(item.timeString)
                            .font(.system(size: 10, weight: .bold))
                    }
                    .foregroundColor(item.type == "EVENT" ? Color(red: 0.96, green: 0.62, blue: 0.04) : Color(red: 0.61, green: 0.64, blue: 0.69))
                }
                .padding(8)
                .background(Color(red: 0.13, green: 0.14, blue: 0.18))
                .cornerRadius(8)
            } else {
                VStack(spacing: 2) {
                    Spacer(minLength: 0)
                    Text("🎉")
                        .font(.system(size: 18))
                    Text(payload?.noTasksText ?? "Planlanmış görev yok")
                        .font(.system(size: 10))
                        .foregroundColor(Color(red: 0.61, green: 0.64, blue: 0.69))
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity)
            }
        }
    }
}

struct MediumOrLargeWidgetView: View {
    var entry: PlanoraWidgetEntry
    var payload: WidgetDataPayload?
    var family: WidgetFamily
    var selectedTab: Int
    var currentTasks: [WidgetTaskItem]

    var maxItems: Int {
        family == .systemLarge ? 7 : 3
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(
                        selectedTab == 2
                        ? (payload?.quickAddTitle ?? "Hızlı Ekle")
                        : (selectedTab == 1 ? (payload?.weekHeader ?? "Bu Hafta") : (payload?.todayHeader ?? "Bugün"))
                    )
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(.white)

                    Text(payload?.todayDateSub ?? DateFormatter.localizedString(from: Date(), dateStyle: .medium, timeStyle: .none))
                        .font(.system(size: 10))
                        .foregroundColor(Color(red: 0.61, green: 0.64, blue: 0.69))
                }

                Spacer()

                HStack(spacing: 0) {
                    if #available(iOS 17.0, *) {
                        Button(intent: SelectWidgetTabIntent(tabIndex: 0)) {
                            Text(payload?.tabToday ?? "Bugün")
                                .font(.system(size: 10, weight: selectedTab == 0 ? .bold : .medium))
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(selectedTab == 0 ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color.clear)
                                .foregroundColor(selectedTab == 0 ? .white : Color(red: 0.61, green: 0.64, blue: 0.69))
                                .cornerRadius(6)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        Button(intent: SelectWidgetTabIntent(tabIndex: 1)) {
                            Text(payload?.tabWeek ?? "Hafta")
                                .font(.system(size: 10, weight: selectedTab == 1 ? .bold : .medium))
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(selectedTab == 1 ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color.clear)
                                .foregroundColor(selectedTab == 1 ? .white : Color(red: 0.61, green: 0.64, blue: 0.69))
                                .cornerRadius(6)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        Button(intent: SelectWidgetTabIntent(tabIndex: 2)) {
                            Image(systemName: "bolt.fill")
                                .font(.system(size: 10, weight: .bold))
                                .padding(.horizontal, 7)
                                .padding(.vertical, 4)
                                .background(selectedTab == 2 ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color.clear)
                                .foregroundColor(selectedTab == 2 ? .white : Color(red: 0.96, green: 0.62, blue: 0.04))
                                .cornerRadius(6)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    } else {
                        Text(payload?.tabToday ?? "Bugün")
                            .font(.system(size: 10, weight: .bold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(Color(red: 0.23, green: 0.51, blue: 0.96))
                            .foregroundColor(.white)
                            .cornerRadius(6)
                    }
                }
                .padding(2)
                .background(Color(red: 0.14, green: 0.15, blue: 0.19))
                .cornerRadius(8)
            }

            if selectedTab == 2 {
                if #available(iOS 17.0, *) {
                    QuickAddWizardView(entry: entry, payload: payload, contextKey: "main", showCancel: true)
                } else {
                    Text(payload?.quickNoPresetsText ?? "iOS 17+ gerekir")
                        .font(.system(size: 11))
                        .foregroundColor(.gray)
                }
            } else if currentTasks.isEmpty {
                VStack(spacing: 4) {
                    Spacer()
                    Text("🎉")
                        .font(.system(size: 22))
                    Text(payload?.noTasksText ?? "Planlanmış görev yok")
                        .font(.system(size: 11))
                        .foregroundColor(Color(red: 0.61, green: 0.64, blue: 0.69))
                    Spacer()
                }
                .frame(maxWidth: .infinity)
            } else {
                VStack(spacing: 4) {
                    ForEach(currentTasks.prefix(maxItems)) { item in
                        HStack(spacing: 6) {
                            if item.type == "EVENT" {
                                Image(systemName: "calendar")
                                    .font(.system(size: 12))
                                    .foregroundColor(Color(red: 0.96, green: 0.62, blue: 0.04))
                            } else if item.isCompleted {
                                Image(systemName: "checkmark.circle.fill")
                                    .font(.system(size: 12))
                                    .foregroundColor(Color(red: 0.06, green: 0.73, blue: 0.51))
                            } else {
                                Image(systemName: "circle")
                                    .font(.system(size: 12))
                                    .foregroundColor(Color(red: 0.23, green: 0.51, blue: 0.96))
                            }

                            Text(item.title)
                                .font(.system(size: 11))
                                .lineLimit(1)
                                .foregroundColor(item.isCompleted ? Color(red: 0.42, green: 0.45, blue: 0.50) : (item.type == "EVENT" ? Color(red: 0.99, green: 0.95, blue: 0.78) : Color(red: 0.95, green: 0.96, blue: 0.96)))
                                .strikethrough(item.isCompleted)

                            Spacer(minLength: 4)

                            Text(item.timeString)
                                .font(.system(size: 9, weight: .bold))
                                .foregroundColor(item.type == "EVENT" ? Color(red: 0.96, green: 0.62, blue: 0.04) : Color(red: 0.61, green: 0.64, blue: 0.69))
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 5)
                        .background(Color(red: 0.13, green: 0.14, blue: 0.18))
                        .cornerRadius(6)
                    }
                }
            }
        }
    }
}

// MARK: - Interactive Quick-Add Wizard

@available(iOS 17.0, *)
struct QuickAddWizardView: View {
    var entry: PlanoraWidgetEntry
    var payload: WidgetDataPayload? = nil
    var contextKey: String
    var showCancel: Bool

    private var defaults: UserDefaults { WidgetStore.defaults }
    private var activePayload: WidgetDataPayload? { payload ?? WidgetStore.loadPayload() ?? entry.payload }
    private var step: String {
        let raw = defaults.string(forKey: WidgetStore.stepKey(contextKey)) ?? "presets"
        if raw == "presets" && !WidgetStore.canUseQuickAdd(payload: activePayload) {
            return "premium"
        }
        return raw
    }
    private var presets: [WidgetQuickPreset] { activePayload?.quickPresets ?? [] }
    private var rooms: [WidgetQuickRoom] { activePayload?.quickRooms ?? [] }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            // Sub-header: Back | Step title | Cancel
            HStack(spacing: 6) {
                if step == "day_time" || step == "room_confirm" {
                    Button(intent: QuickAddBackIntent(contextKey: contextKey)) {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(Color(red: 0.16, green: 0.18, blue: 0.24))
                            .cornerRadius(6)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }

                Text(stepHeaderTitle)
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(Color(red: 0.85, green: 0.88, blue: 0.93))
                    .lineLimit(1)

                Spacer()

                if showCancel || step != "presets" {
                    Button(intent: QuickAddCancelIntent(contextKey: contextKey)) {
                        Image(systemName: "xmark")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(Color(red: 0.61, green: 0.64, blue: 0.69))
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(Color(red: 0.16, green: 0.18, blue: 0.24))
                            .cornerRadius(6)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }

            switch step {
            case "premium":
                premiumGateView
            case "day_time":
                dayAndTimeView
            case "room_confirm":
                roomAndConfirmView
            default:
                presetsGridView
            }
        }
    }

    private var stepHeaderTitle: String {
        let presetTitle = defaults.string(forKey: WidgetStore.presetTitleKey(contextKey)) ?? ""
        switch step {
        case "day_time":
            return "\(presetTitle) • \(activePayload?.quickSelectTimeLabel ?? "Gün & Saat")"
        case "room_confirm":
            return "\(presetTitle) • \(activePayload?.quickConfirmLabel ?? "Onay")"
        case "premium":
            return activePayload?.quickAddTitle ?? "Hızlı Ekle"
        default:
            return activePayload?.quickSelectEventLabel ?? "Etkinlik Seç"
        }
    }

    private var presetsGridView: some View {
        Group {
            if presets.isEmpty {
                VStack(spacing: 4) {
                    Spacer(minLength: 0)
                    Text(activePayload?.quickNoPresetsText ?? "Henüz hızlı şablon yok.")
                        .font(.system(size: 11))
                        .foregroundColor(Color(red: 0.61, green: 0.64, blue: 0.69))
                        .multilineTextAlignment(.center)
                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity)
            } else {
                let rows = stride(from: 0, to: min(presets.count, 6), by: 3).map {
                    Array(presets[$0..<min($0 + 3, min(presets.count, 6))])
                }
                VStack(spacing: 6) {
                    ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                        HStack(spacing: 6) {
                            ForEach(row) { preset in
                                Button(intent: QuickAddSelectPresetIntent(contextKey: contextKey, preset: preset)) {
                                    HStack(spacing: 4) {
                                        Image(systemName: WidgetStore.sfSymbol(for: preset.iconKey))
                                            .font(.system(size: 10))
                                            .foregroundColor(Color(red: 0.23, green: 0.51, blue: 0.96))
                                        Text(preset.title)
                                            .font(.system(size: 11, weight: .semibold))
                                            .foregroundColor(.white)
                                            .lineLimit(1)
                                    }
                                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 6)
                                    .background(Color(red: 0.14, green: 0.16, blue: 0.22))
                                    .cornerRadius(8)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
        }
    }

    private var dayAndTimeView: some View {
        let selectedDayOffset = defaults.integer(forKey: WidgetStore.dayOffsetKey(contextKey))
        let presetId = defaults.string(forKey: WidgetStore.presetIdKey(contextKey)) ?? ""
        let rawSlots = presets.first(where: { $0.id == presetId })?.timeSlots ?? []
        let readySlots = WidgetStore.paddedTimeSlots(from: rawSlots)

        let customStart = WidgetStore.customStartMinutes(contextKey)
        let customEnd = WidgetStore.customEndMinutes(contextKey)
        let customStartStr = WidgetStore.formatMinutes(customStart)
        let customEndStr = WidgetStore.formatMinutes(customEnd)
        let customSlotStorage = "\(customStartStr)-\(customEndStr)"
        let thirdDayOffset = selectedDayOffset >= 2 ? selectedDayOffset : 2

        return VStack(spacing: 6) {
            // Day Picker Row: [ < ] [ Bugün ] [ Yarın ] [ 3 Ara ] [ > ]
            HStack(spacing: 4) {
                Button(intent: QuickAddStepDayIntent(contextKey: contextKey, delta: -1)) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(selectedDayOffset > 0 ? .white : Color(red: 0.42, green: 0.45, blue: 0.50))
                        .frame(width: 24, height: 24)
                        .background(Color(red: 0.14, green: 0.16, blue: 0.22))
                        .cornerRadius(7)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                Button(intent: QuickAddSelectDayIntent(contextKey: contextKey, dayOffset: 0)) {
                    Text(dayLabel(offset: 0))
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, minHeight: 24)
                        .background(selectedDayOffset == 0 ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color(red: 0.14, green: 0.16, blue: 0.22))
                        .cornerRadius(7)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                Button(intent: QuickAddSelectDayIntent(contextKey: contextKey, dayOffset: 1)) {
                    Text(dayLabel(offset: 1))
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, minHeight: 24)
                        .background(selectedDayOffset == 1 ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color(red: 0.14, green: 0.16, blue: 0.22))
                        .cornerRadius(7)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                Button(intent: QuickAddSelectDayIntent(contextKey: contextKey, dayOffset: thirdDayOffset)) {
                    Text(dayLabel(offset: thirdDayOffset))
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, minHeight: 24)
                        .background(selectedDayOffset >= 2 ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color(red: 0.14, green: 0.16, blue: 0.22))
                        .cornerRadius(7)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                Button(intent: QuickAddStepDayIntent(contextKey: contextKey, delta: 1)) {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(.white)
                        .frame(width: 24, height: 24)
                        .background(Color(red: 0.14, green: 0.16, blue: 0.22))
                        .cornerRadius(7)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }

            // Left: Ready preset slots (>= 3) | Right: Custom Start/End +/- stepper
            HStack(spacing: 6) {
                VStack(spacing: 4) {
                    ForEach(readySlots, id: \.self) { slot in
                        Button(intent: QuickAddSelectTimeIntent(contextKey: contextKey, slotStorage: slot)) {
                            Text(slot)
                                .font(.system(size: 10, weight: .bold))
                                .foregroundColor(.white)
                                .lineLimit(1)
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .background(Color(red: 0.14, green: 0.16, blue: 0.22))
                                .cornerRadius(7)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .frame(maxWidth: .infinity)

                VStack(spacing: 4) {
                    // Row 1: Start time -/+
                    HStack(spacing: 3) {
                        Button(intent: QuickAddAdjustCustomTimeIntent(contextKey: contextKey, isStart: true, deltaMinutes: -30)) {
                            Text("-")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 24, height: 22)
                                .background(Color(red: 0.19, green: 0.22, blue: 0.30))
                                .cornerRadius(6)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        Text(customStartStr)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity)

                        Button(intent: QuickAddAdjustCustomTimeIntent(contextKey: contextKey, isStart: true, deltaMinutes: 30)) {
                            Text("+")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 24, height: 22)
                                .background(Color(red: 0.19, green: 0.22, blue: 0.30))
                                .cornerRadius(6)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }

                    // Row 2: End time -/+
                    HStack(spacing: 3) {
                        Button(intent: QuickAddAdjustCustomTimeIntent(contextKey: contextKey, isStart: false, deltaMinutes: -30)) {
                            Text("-")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 24, height: 22)
                                .background(Color(red: 0.19, green: 0.22, blue: 0.30))
                                .cornerRadius(6)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        Text(customEndStr)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity)

                        Button(intent: QuickAddAdjustCustomTimeIntent(contextKey: contextKey, isStart: false, deltaMinutes: 30)) {
                            Text("+")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 24, height: 22)
                                .background(Color(red: 0.19, green: 0.22, blue: 0.30))
                                .cornerRadius(6)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }

                    // Row 3: Apply custom range
                    Button(intent: QuickAddSelectTimeIntent(contextKey: contextKey, slotStorage: customSlotStorage)) {
                        Text("✓ \(customSlotStorage)")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(Color(red: 0.23, green: 0.51, blue: 0.96))
                            .cornerRadius(6)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
                .padding(4)
                .background(Color(red: 0.11, green: 0.13, blue: 0.18))
                .cornerRadius(8)
                .frame(maxWidth: .infinity)
            }
        }
    }

    private var roomAndConfirmView: some View {
        let title = defaults.string(forKey: WidgetStore.presetTitleKey(contextKey)) ?? ""
        let dayOffset = defaults.integer(forKey: WidgetStore.dayOffsetKey(contextKey))
        let slot = defaults.string(forKey: WidgetStore.slotKey(contextKey)) ?? ""
        let selectedRoomId = defaults.string(forKey: WidgetStore.roomIdKey(contextKey)) ?? ""

        return VStack(alignment: .leading, spacing: 6) {
            Text("\(title) • \(dayLabel(offset: dayOffset)) \(slot)")
                .font(.system(size: 11, weight: .bold))
                .foregroundColor(Color(red: 0.58, green: 0.77, blue: 0.99))
                .lineLimit(1)

            HStack(spacing: 5) {
                Button(intent: QuickAddSelectRoomIntent(contextKey: contextKey, roomId: "")) {
                    Text(activePayload?.quickJustMeLabel ?? "Sadece Ben")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(.white)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 5)
                        .padding(.horizontal, 4)
                        .background(selectedRoomId.isEmpty ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color(red: 0.14, green: 0.16, blue: 0.22))
                        .cornerRadius(7)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                ForEach(rooms.prefix(2)) { room in
                    Button(intent: QuickAddSelectRoomIntent(contextKey: contextKey, roomId: room.id)) {
                        Text(room.name)
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 5)
                            .padding(.horizontal, 4)
                            .background(selectedRoomId == room.id ? Color(red: 0.23, green: 0.51, blue: 0.96) : Color(red: 0.14, green: 0.16, blue: 0.22))
                            .cornerRadius(7)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }

            Button(intent: QuickAddConfirmIntent(contextKey: contextKey)) {
                HStack(spacing: 4) {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 12))
                    Text(activePayload?.quickConfirmLabel ?? "Ekle")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundColor(.white)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.vertical, 6)
                .background(Color(red: 0.06, green: 0.73, blue: 0.51))
                .cornerRadius(8)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    private var premiumGateView: some View {
        VStack(spacing: 4) {
            Spacer(minLength: 0)
            Text(activePayload?.quickPremiumTitle ?? "Günlük Ücretsiz Hakkın Doldu (1/1)")
                .font(.system(size: 11, weight: .bold))
                .foregroundColor(Color(red: 0.98, green: 0.75, blue: 0.14))
                .multilineTextAlignment(.center)
            Text(activePayload?.quickPremiumDesc ?? "Sınırsız hızlı ekleme için Planora Premium'a geç.")
                .font(.system(size: 10))
                .foregroundColor(Color(red: 0.61, green: 0.64, blue: 0.69))
                .multilineTextAlignment(.center)
                .lineLimit(2)
            Link(destination: URL(string: "planora://premium")!) {
                Text(activePayload?.quickPremiumCta ?? "Premium'a Geç")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(Color(red: 0.23, green: 0.51, blue: 0.96))
                    .cornerRadius(8)
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity)
    }

    private func dayLabel(offset: Int) -> String {
        switch offset {
        case 0: return activePayload?.quickTodayLabel ?? "Bugün"
        case 1: return activePayload?.quickTomorrowLabel ?? "Yarın"
        default:
            let d = Calendar.current.date(byAdding: .day, value: offset, to: Date()) ?? Date()
            let f = DateFormatter()
            f.dateFormat = "d MMM"
            f.locale = Locale.current
            return f.string(from: d)
        }
    }
}

// MARK: - Main Unified Widget

struct PlanoraWidget: Widget {
    let kind: String = "PlanoraWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: PlanoraWidgetProvider()) { entry in
            if #available(iOS 17.0, *) {
                PlanoraWidgetEntryView(entry: entry)
                    .containerBackground(Color(red: 0.08, green: 0.09, blue: 0.12), for: .widget)
            } else {
                PlanoraWidgetEntryView(entry: entry)
                    .background(Color(red: 0.08, green: 0.09, blue: 0.12))
            }
        }
        .configurationDisplayName("Planora")
        .description("Bugün, bu hafta özeti ve tek dokunuşla hızlı etkinlik ekleme.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}
