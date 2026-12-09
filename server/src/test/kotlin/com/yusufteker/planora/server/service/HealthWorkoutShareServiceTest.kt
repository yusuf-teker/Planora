package com.yusufteker.planora.server.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class HealthWorkoutShareServiceTest {

    @Test
    fun `validateSharePayload deduplicates recipients and excludes sender`() {
        val req = ShareWorkoutProgramRequestDto(
            recipientUserIds = listOf(1, 2, 2, 3),
            programName = "4 Günlük Üst/Alt",
            programJson = """{"id":"p1","name":"4 Günlük Üst/Alt"}"""
        )
        val recipients = HealthWorkoutShareService.validateSharePayload(senderUserId = 1, request = req)
        assertEquals(listOf(2, 3), recipients)
    }

    @Test
    fun `validateSharePayload rejects empty recipients or invalid json`() {
        assertFailsWith<IllegalArgumentException> {
            HealthWorkoutShareService.validateSharePayload(
                senderUserId = 1,
                request = ShareWorkoutProgramRequestDto(
                    recipientUserIds = listOf(1),
                    programName = "Program",
                    programJson = """{"id":"p1"}"""
                )
            )
        }
        assertFailsWith<IllegalArgumentException> {
            HealthWorkoutShareService.validateSharePayload(
                senderUserId = 1,
                request = ShareWorkoutProgramRequestDto(
                    recipientUserIds = listOf(2),
                    programName = "Program",
                    programJson = "not-json"
                )
            )
        }
    }

    @Test
    fun `normalizeRespondAction maps valid actions and rejects unknown`() {
        assertEquals("ACCEPTED", HealthWorkoutShareService.normalizeRespondAction("accept"))
        assertEquals("ACCEPTED", HealthWorkoutShareService.normalizeRespondAction("START"))
        assertEquals("SAVED", HealthWorkoutShareService.normalizeRespondAction("save"))
        assertEquals("DECLINED", HealthWorkoutShareService.normalizeRespondAction("decline"))
        assertFailsWith<IllegalArgumentException> {
            HealthWorkoutShareService.normalizeRespondAction("unknown_action")
        }
    }
}
