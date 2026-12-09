package com.yusufteker.planora.server.database.tables

import org.jetbrains.exposed.dao.id.EntityID
import org.jetbrains.exposed.dao.id.IdTable
import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.javatime.timestamp

/**
 * HealthTrack Food Logs Table
 */
object HealthFoodLogsTable : IdTable<String>("health_food_logs") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val userId = reference("user_id", UsersTable).index()
    val date = varchar("date", 10).index() // YYYY-MM-DD
    val rawText = text("raw_text")
    val summary = text("summary").nullable()
    val totalCalories = integer("total_calories").default(0)
    val itemsJson = text("items_json").default("[]")
    val createdAt = timestamp("created_at")
    val updatedAt = long("updated_at").index()
    val isDeleted = bool("is_deleted").default(false)

    override val primaryKey = PrimaryKey(id)
}

/**
 * HealthTrack Nutrition Goals Table (1 per user)
 */
object HealthNutritionGoalsTable : IdTable<String>("health_nutrition_goals") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val userId = reference("user_id", UsersTable).uniqueIndex()
    val calories = integer("calories").default(2000)
    val proteinG = double("protein_g").default(80.0)
    val carbsG = double("carbs_g").default(250.0)
    val fatG = double("fat_g").default(65.0)
    val fiberG = double("fiber_g").default(30.0)
    val vitaminCMg = double("vitamin_c_mg").default(90.0)
    val vitaminDUg = double("vitamin_d_ug").default(15.0)
    val vitaminB12Ug = double("vitamin_b12_ug").default(2.4)
    val ironMg = double("iron_mg").default(14.0)
    val calciumMg = double("calcium_mg").default(1000.0)
    val magnesiumMg = double("magnesium_mg").default(350.0)
    val fitnessGoal = varchar("fitness_goal", 50).nullable()
    val heightCm = double("height_cm").nullable()
    val age = integer("age").nullable()
    val gender = varchar("gender", 20).nullable()
    val updatedAt = long("updated_at")
    val isDeleted = bool("is_deleted").default(false)

    override val primaryKey = PrimaryKey(id)
}

/**
 * HealthTrack Workouts Table
 */
object HealthWorkoutsTable : IdTable<String>("health_workouts") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val userId = reference("user_id", UsersTable).index()
    val date = varchar("date", 10).index() // YYYY-MM-DD
    val rawText = text("raw_text")
    val caloriesBurned = integer("calories_burned").default(0)
    val durationMinutes = integer("duration_minutes").default(0)
    val targetCalories = integer("target_calories").default(300)
    val targetDurationMinutes = integer("target_duration_minutes").default(45)
    val aiAnalysis = text("ai_analysis").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = long("updated_at").index()
    val isDeleted = bool("is_deleted").default(false)

    override val primaryKey = PrimaryKey(id)
}

/**
 * HealthTrack Weights Table
 */
object HealthWeightsTable : IdTable<String>("health_weights") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val userId = reference("user_id", UsersTable).index()
    val date = varchar("date", 10).index() // YYYY-MM-DD
    val weightKg = double("weight_kg")
    val targetWeightKg = double("target_weight_kg").nullable()
    val bodyFatPercent = double("body_fat_percent").nullable()
    val muscleMassKg = double("muscle_mass_kg").nullable()
    val musclePercent = double("muscle_percent").nullable()
    val note = text("note").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = long("updated_at").index()
    val isDeleted = bool("is_deleted").default(false)

    override val primaryKey = PrimaryKey(id)
}

/**
 * HealthTrack Appointments Table
 */
object HealthAppointmentsTable : IdTable<String>("health_appointments") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val userId = reference("user_id", UsersTable).index()
    val dateTime = long("date_time").index() // Epoch millis
    val doctorName = varchar("doctor_name", 255)
    val hospitalName = varchar("hospital_name", 255)
    val department = varchar("department", 255).nullable()
    val notes = text("notes").nullable()
    val reminderMinutes = integer("reminder_minutes").default(60)
    val planoraTaskId = optReference("planora_task_id", TasksTable)
    val createdAt = timestamp("created_at")
    val updatedAt = long("updated_at").index()
    val isDeleted = bool("is_deleted").default(false)

    override val primaryKey = PrimaryKey(id)
}

/**
 * HealthTrack Appointment Attachments Table (Metadata)
 */
object HealthAppointmentAttachmentsTable : IdTable<String>("health_appointment_attachments") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val appointmentId = reference("appointment_id", HealthAppointmentsTable).index()
    val fileName = varchar("file_name", 255)
    val fileType = varchar("file_type", 50)
    val localFilePath = varchar("local_file_path", 500)
    val fileSizeBytes = long("file_size_bytes").default(0L)
    val createdAt = timestamp("created_at")
    val updatedAt = long("updated_at")
    val isDeleted = bool("is_deleted").default(false)

    override val primaryKey = PrimaryKey(id)
}

/**
 * HealthTrack Workout Notification Mutes
 * (Allows a user to mute/unmute a specific friend's workout notifications)
 */
object HealthWorkoutNotificationMutesTable : org.jetbrains.exposed.dao.id.IntIdTable("health_workout_notification_mutes") {
    val userId = reference("user_id", UsersTable).index()
    val mutedUserId = reference("muted_user_id", UsersTable).index()
    val createdAt = timestamp("created_at")

    init {
        uniqueIndex(userId, mutedUserId)
    }
}

/**
 * Huawei Health Service Kit OAuth 2.0 Tokens Table (1 row per user)
 */
object HealthHuaweiTokensTable : org.jetbrains.exposed.dao.id.IntIdTable("health_huawei_tokens") {
    val userId = reference("user_id", UsersTable).uniqueIndex()
    val accessToken = text("access_token")
    val refreshToken = text("refresh_token")
    val expiresAt = long("expires_at")
    val scope = text("scope").nullable()
    val apiBaseUrl = varchar("api_base_url", 255).default("https://health-api.cloud.huawei.eu")
    val lastSyncedAt = long("last_synced_at").nullable()
    val createdAt = timestamp("created_at")
    val updatedAt = long("updated_at")
}

/**
 * HealthTrack Social Challenges Table (1v1 Duels & 2+ Group Challenges)
 */
object HealthChallengesTable : IdTable<String>("health_challenges") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val creatorId = reference("creator_id", UsersTable)
    val title = varchar("title", 120)
    val type = varchar("type", 30) // WORKOUT_DAYS | CALORIE_LIMIT
    val targetDaysPerWeek = integer("target_days_per_week")
    val minWorkoutMinutes = integer("min_workout_minutes").default(20)
    val calorieTolerancePercent = integer("calorie_tolerance_percent").default(5)
    val durationWeeks = integer("duration_weeks").default(1)
    val startDate = varchar("start_date", 10).nullable()
    val endDate = varchar("end_date", 10).nullable()
    val status = varchar("status", 20).default("PENDING").index()
    val note = varchar("note", 250).nullable()
    val winnerUserId = optReference("winner_user_id", UsersTable)
    val isTie = bool("is_tie").default(false)
    val mode = varchar("mode", 20).default("COMPETITIVE")
    val coopGoalType = varchar("coop_goal_type", 30).nullable()
    val coopTargetValue = integer("coop_target_value").default(0)
    val rewardTitle = varchar("reward_title", 160).nullable()
    val rewardEmoji = varchar("reward_emoji", 16).nullable()
    val penaltyTitle = varchar("penalty_title", 160).nullable()
    val rewardClaimedAt = long("reward_claimed_at").nullable()
    val lastMilestonePct = integer("last_milestone_pct").default(0)
    val lastKeepGoingPushAt = long("last_keep_going_push_at").nullable()
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")

    override val primaryKey = PrimaryKey(id)
}

/**
 * HealthTrack Challenge Participants Table
 */
object HealthChallengeParticipantsTable : org.jetbrains.exposed.dao.id.IntIdTable("health_challenge_participants") {
    val challengeId = reference("challenge_id", HealthChallengesTable).index()
    val userId = reference("user_id", UsersTable).index()
    val role = varchar("role", 20).default("INVITEE") // CREATOR | INVITEE
    val inviteStatus = varchar("invite_status", 20).default("PENDING") // ACCEPTED | PENDING | DECLINED | LEFT
    val roundPoints = integer("round_points").default(0)
    val weekStars = integer("week_stars").default(0)
    val totalQualifiedDays = integer("total_qualified_days").default(0)
    val totalMetricValue = integer("total_metric_value").default(0)
    val joinedAt = long("joined_at").nullable()
    val respondedAt = long("responded_at").nullable()
    val lastNudgeAt = long("last_nudge_at").nullable()

    init {
        uniqueIndex(challengeId, userId)
    }
}

/**
 * HealthTrack Weekly Challenge Rounds Table (settled every 7 days)
 */
object HealthChallengeRoundsTable : org.jetbrains.exposed.dao.id.IntIdTable("health_challenge_rounds") {
    val challengeId = reference("challenge_id", HealthChallengesTable).index()
    val roundNumber = integer("round_number")
    val startDate = varchar("start_date", 10)
    val endDate = varchar("end_date", 10)
    val status = varchar("status", 20).default("ACTIVE") // ACTIVE | COMPLETED
    val starUserId = optReference("star_user_id", UsersTable)
    val resultsJson = text("results_json").default("[]")
    val completedAt = long("completed_at").nullable()

    init {
        uniqueIndex(challengeId, roundNumber)
    }
}

/**
 * Deduplication & anti-spam audit log for Challenge Smart Push Notifications
 */
object HealthChallengePushLogsTable : org.jetbrains.exposed.dao.id.IntIdTable("health_challenge_push_logs") {
    val challengeId = reference("challenge_id", HealthChallengesTable).index()
    val recipientUserId = reference("recipient_user_id", UsersTable).index()
    val actorUserId = optReference("actor_user_id", UsersTable)
    val eventType = varchar("event_type", 40)
    val dedupKey = varchar("dedup_key", 160).uniqueIndex()
    val sentAt = long("sent_at")
}

/**
 * Ephemeral low-resolution workout proof photos stored in Cloudflare R2.
 * Automatically purged when a challenge round ends, completes, or is cancelled.
 */
object HealthChallengePhotosTable : org.jetbrains.exposed.dao.id.IntIdTable("health_challenge_photos") {
    val challengeId = reference("challenge_id", HealthChallengesTable).index()
    val userId = reference("user_id", UsersTable).index()
    val roundNumber = integer("round_number")
    val date = varchar("date", 10)
    val photoKey = varchar("photo_key", 255)
    val photoUrl = text("photo_url")
    val createdAt = long("created_at")

    init {
        uniqueIndex(challengeId, userId, date)
    }
}

/**
 * In-app weekly/monthly workout programs shared between HealthTrack friends.
 */
object HealthSharedWorkoutProgramsTable : IdTable<String>("health_shared_workout_programs") {
    override val id: Column<EntityID<String>> = varchar("id", 36).entityId()
    val senderUserId = reference("sender_user_id", UsersTable).index()
    val recipientUserId = reference("recipient_user_id", UsersTable).index()
    val programName = varchar("program_name", 120)
    val note = varchar("note", 250).nullable()
    val daysPerWeek = integer("days_per_week").default(4)
    val exerciseCount = integer("exercise_count").default(0)
    val environment = varchar("environment", 20).default("GYM")
    val splitType = varchar("split_type", 30).default("CUSTOM")
    val goal = varchar("goal", 30).default("BUILD_MUSCLE")
    val level = varchar("level", 30).default("INTERMEDIATE")
    val duration = varchar("duration", 20).default("WEEKLY")
    val programJson = text("program_json")
    val status = varchar("status", 20).default("PENDING").index()
    val createdAt = long("created_at")
    val respondedAt = long("responded_at").nullable()

    override val primaryKey = PrimaryKey(id)
}
