package com.yusufteker.planora.server.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HealthChallengeServiceTest {

    @Test
    fun `workout day filters daily steps and requires min duration`() {
        assertTrue(HealthChallengeService.isStepWorkoutRow("w1_steps", "8400 Adım • Günlük Hareket"))
        assertTrue(HealthChallengeService.isStepWorkoutRow("daily_steps_2026", "5000 Steps • Daily Activity"))
        assertFalse(HealthChallengeService.isStepWorkoutRow("w_run_1", "30 dk koşu"))

        val belowMin = HealthChallengeService.evaluateWorkoutDay(totalWorkoutMinutes = 19, minWorkoutMinutes = 20)
        assertFalse(belowMin.isQualified)
        assertEquals(19, belowMin.actualValue)
        assertEquals(20, belowMin.targetValue)

        val exactMin = HealthChallengeService.evaluateWorkoutDay(totalWorkoutMinutes = 20, minWorkoutMinutes = 20)
        assertTrue(exactMin.isQualified)
        assertEquals(20, exactMin.adherenceMetric)

        val aboveMin = HealthChallengeService.evaluateWorkoutDay(totalWorkoutMinutes = 45, minWorkoutMinutes = 20)
        assertTrue(aboveMin.isQualified)
        assertEquals(45, aboveMin.adherenceMetric)
    }

    @Test
    fun `calorie day enforces tolerance and rejects zero-meal days`() {
        // Anti-cheat: 0 meals logged never counts even though 0 <= maxAllowed
        val zeroMeals = HealthChallengeService.evaluateCalorieDay(
            mealCount = 0,
            totalCalories = 0,
            goalCalories = 2000,
            calorieTolerancePercent = 5
        )
        assertFalse(zeroMeals.isQualified)

        // 0% tolerance: 2000 goal -> max 2000
        val exactZeroTol = HealthChallengeService.evaluateCalorieDay(
            mealCount = 2,
            totalCalories = 2000,
            goalCalories = 2000,
            calorieTolerancePercent = 0
        )
        assertTrue(exactZeroTol.isQualified)
        assertEquals(2000, exactZeroTol.targetValue)
        assertEquals(100, exactZeroTol.adherenceMetric)

        // 5% tolerance: 2000 goal -> max 2100
        val withinFivePct = HealthChallengeService.evaluateCalorieDay(
            mealCount = 3,
            totalCalories = 2100,
            goalCalories = 2000,
            calorieTolerancePercent = 5
        )
        assertTrue(withinFivePct.isQualified)
        assertEquals(2100, withinFivePct.targetValue)

        val overFivePct = HealthChallengeService.evaluateCalorieDay(
            mealCount = 3,
            totalCalories = 2101,
            goalCalories = 2000,
            calorieTolerancePercent = 5
        )
        assertFalse(overFivePct.isQualified)

        // 10% tolerance: 2000 goal -> max 2200
        val withinTenPct = HealthChallengeService.evaluateCalorieDay(
            mealCount = 3,
            totalCalories = 2200,
            goalCalories = 2000,
            calorieTolerancePercent = 10
        )
        assertTrue(withinTenPct.isQualified)
        assertEquals(2200, withinTenPct.targetValue)
    }

    @Test
    fun `round evaluation awards +1 point to everyone meeting target and week star to sole leader`() {
        val inputs = listOf(
            HealthChallengeService.RoundParticipantInput(userId = 1, name = "Yusuf", qualifiedDays = 4, metricValue = 160),
            HealthChallengeService.RoundParticipantInput(userId = 2, name = "Ahmet", qualifiedDays = 3, metricValue = 120),
            HealthChallengeService.RoundParticipantInput(userId = 3, name = "Elif", qualifiedDays = 2, metricValue = 90)
        )
        val (starUserId, results) = HealthChallengeService.evaluateRoundResults(inputs, targetDaysPerWeek = 3)
        assertEquals(1, starUserId)
        assertEquals(1, results.first { it.userId == 1 }.earnedPoint)
        assertTrue(results.first { it.userId == 1 }.isWeekStar)
        assertEquals(1, results.first { it.userId == 2 }.earnedPoint)
        assertFalse(results.first { it.userId == 2 }.isWeekStar)
        assertEquals(0, results.first { it.userId == 3 }.earnedPoint)
        assertFalse(results.first { it.userId == 3 }.isWeekStar)
    }

    @Test
    fun `round evaluation leaves week star null on exact tie at top`() {
        val inputs = listOf(
            HealthChallengeService.RoundParticipantInput(userId = 1, name = "Yusuf", qualifiedDays = 3, metricValue = 90),
            HealthChallengeService.RoundParticipantInput(userId = 2, name = "Ahmet", qualifiedDays = 3, metricValue = 90)
        )
        val (starUserId, results) = HealthChallengeService.evaluateRoundResults(inputs, targetDaysPerWeek = 3)
        assertNull(starUserId)
        assertTrue(results.all { it.earnedPoint == 1 && !it.isWeekStar })
    }

    @Test
    fun `overall winner uses round points then qualified days then metric value`() {
        val tieBreakByDays = HealthChallengeService.determineOverallWinner(
            listOf(
                HealthChallengeService.OverallWinnerCandidate(userId = 1, roundPoints = 3, totalQualifiedDays = 14, totalMetricValue = 400),
                HealthChallengeService.OverallWinnerCandidate(userId = 2, roundPoints = 3, totalQualifiedDays = 16, totalMetricValue = 380)
            )
        )
        assertEquals(2, tieBreakByDays.winnerUserId)
        assertFalse(tieBreakByDays.isTie)

        val exactTie = HealthChallengeService.determineOverallWinner(
            listOf(
                HealthChallengeService.OverallWinnerCandidate(userId = 1, roundPoints = 2, totalQualifiedDays = 10, totalMetricValue = 300),
                HealthChallengeService.OverallWinnerCandidate(userId = 2, roundPoints = 2, totalQualifiedDays = 10, totalMetricValue = 300)
            )
        )
        assertNull(exactTie.winnerUserId)
        assertTrue(exactTie.isTie)
    }

    @Test
    fun `computeNudgeCooldown enforces 6 hour window and returns remaining seconds`() {
        val (nullUnlock, nullSec) = HealthChallengeService.computeNudgeCooldown(null, 1_000_000L)
        assertNull(nullUnlock)
        assertEquals(0L, nullSec)

        val now = 1_700_000_000_000L
        val lastNudge = now - (5L * 60L * 60L * 1000L) // 5 hours ago -> 1 hour left
        val (activeUnlock, activeSec) = HealthChallengeService.computeNudgeCooldown(lastNudge, now)
        assertEquals(lastNudge + HealthChallengeService.NUDGE_COOLDOWN_MS, activeUnlock)
        assertEquals(3600L, activeSec)

        val expiredLastNudge = now - HealthChallengeService.NUDGE_COOLDOWN_MS - 1L
        val (expiredUnlock, expiredSec) = HealthChallengeService.computeNudgeCooldown(expiredLastNudge, now)
        assertNull(expiredUnlock)
        assertEquals(0L, expiredSec)
    }

    @Test
    fun `detectCrossedMilestone returns highest crossed milestone and respects lastMilestonePct`() {
        assertNull(HealthChallengeService.detectCrossedMilestone(currentPct = 20, lastMilestonePct = 0))
        assertEquals(25, HealthChallengeService.detectCrossedMilestone(currentPct = 30, lastMilestonePct = 0))
        assertEquals(50, HealthChallengeService.detectCrossedMilestone(currentPct = 68, lastMilestonePct = 25))
        assertNull(HealthChallengeService.detectCrossedMilestone(currentPct = 68, lastMilestonePct = 50))
        assertEquals(100, HealthChallengeService.detectCrossedMilestone(currentPct = 100, lastMilestonePct = 90))
    }

    @Test
    fun `formatMetricNumber and coopUnitLabel format Co-op metrics cleanly`() {
        assertEquals("850", HealthChallengeService.formatMetricNumber(850))
        assertEquals("10.000", HealthChallengeService.formatMetricNumber(10_000))
        assertEquals("100.000", HealthChallengeService.formatMetricNumber(100_000))
        assertEquals("kcal", HealthChallengeService.coopUnitLabel("CALORIES_BURNED"))
        assertEquals("dk", HealthChallengeService.coopUnitLabel("WORKOUT_MINUTES"))
        assertEquals("gün", HealthChallengeService.coopUnitLabel("WORKOUT_DAYS"))
    }

    @Test
    fun `isChallengePushQuietHours blocks late night and early morning`() {
        assertTrue(HealthChallengeService.isChallengePushQuietHours(java.time.LocalTime.of(22, 30)))
        assertTrue(HealthChallengeService.isChallengePushQuietHours(java.time.LocalTime.of(3, 15)))
        assertTrue(HealthChallengeService.isChallengePushQuietHours(java.time.LocalTime.of(7, 59)))
        assertFalse(HealthChallengeService.isChallengePushQuietHours(java.time.LocalTime.of(8, 0)))
        assertFalse(HealthChallengeService.isChallengePushQuietHours(java.time.LocalTime.of(19, 45)))
    }
}
