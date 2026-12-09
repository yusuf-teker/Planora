package com.yusufteker.planora.server.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HealthAiServiceTest {

    @Test
    fun `resolveAiLanguage defaults to en and returns tr only for turkish requests`() {
        assertEquals("en", HealthAiService.resolveAiLanguage(null, null))
        assertEquals("en", HealthAiService.resolveAiLanguage("", ""))
        assertEquals("en", HealthAiService.resolveAiLanguage(null, "en"))
        assertEquals("en", HealthAiService.resolveAiLanguage(null, "en-US,en;q=0.9,tr;q=0.8"))
        assertEquals("en", HealthAiService.resolveAiLanguage("en", "tr"))

        assertEquals("tr", HealthAiService.resolveAiLanguage(null, "tr"))
        assertEquals("tr", HealthAiService.resolveAiLanguage(null, "tr-TR,tr;q=0.9,en;q=0.8"))
        assertEquals("tr", HealthAiService.resolveAiLanguage("tr", "en"))
        assertEquals("tr", HealthAiService.resolveAiLanguage("tr-TR", null))
    }

    @Test
    fun `food prompt uses strict english by default and turkish when requested`() {
        val enPrompt = HealthAiService.buildFoodSystemPrompt(date = "2026-11-30", isTurkish = false)
        assertTrue(enPrompt.contains("STRICTLY IN ENGLISH"))
        assertTrue(enPrompt.contains(HealthAiService.DEFAULT_FOOD_DISCLAIMER_EN))

        val trPrompt = HealthAiService.buildFoodSystemPrompt(date = "2026-11-30", isTurkish = true)
        assertTrue(trPrompt.contains("KESİNLİKLE TÜRKÇE"))
        assertTrue(trPrompt.contains(HealthAiService.DEFAULT_FOOD_DISCLAIMER_TR))
    }

    @Test
    fun `workout prompt uses strict english by default and turkish when requested`() {
        val enPrompt = HealthAiService.buildWorkoutSystemPrompt(
            weightStr = "75 kg",
            date = "2026-11-30",
            isTurkish = false
        )
        assertTrue(enPrompt.contains("STRICTLY IN ENGLISH"))
        assertTrue(enPrompt.contains(HealthAiService.DEFAULT_WORKOUT_DISCLAIMER_EN))

        val trPrompt = HealthAiService.buildWorkoutSystemPrompt(
            weightStr = "75 kg",
            date = "2026-11-30",
            isTurkish = true
        )
        assertTrue(trPrompt.contains("KESİNLİKLE TÜRKÇE"))
        assertTrue(trPrompt.contains(HealthAiService.DEFAULT_WORKOUT_DISCLAIMER_TR))
    }

    @Test
    fun `menu mode food prompt instructs itemizing distinct dishes in requested language`() {
        val trMenuPrompt = HealthAiService.buildFoodSystemPrompt(
            date = "2026-12-04",
            isTurkish = true,
            mode = "MENU"
        )
        assertTrue(trMenuPrompt.contains("KESİNLİKLE TÜRKÇE"))
        assertTrue(trMenuPrompt.contains("menü"))

        val enMenuPrompt = HealthAiService.buildFoodSystemPrompt(
            date = "2026-12-04",
            isTurkish = false,
            mode = "MENU"
        )
        assertTrue(enMenuPrompt.contains("STRICTLY IN ENGLISH"))
        assertTrue(enMenuPrompt.contains("menu"))
    }

    @Test
    fun `photo meal mode prompt instructs dish name and gram ingredient decomposition`() {
        val trPhotoPrompt = HealthAiService.buildFoodSystemPrompt(
            date = "2026-12-09",
            isTurkish = true,
            mode = "PHOTO_MEAL"
        )
        assertTrue(trPhotoPrompt.contains("KESİNLİKLE TÜRKÇE"))
        assertTrue(trPhotoPrompt.contains("dishName"))
        assertTrue(trPhotoPrompt.contains("Kremalı Mantarlı Tavuk"))

        val enPhotoPrompt = HealthAiService.buildFoodSystemPrompt(
            date = "2026-12-09",
            isTurkish = false,
            mode = "PHOTO_MEAL"
        )
        assertTrue(enPhotoPrompt.contains("STRICTLY IN ENGLISH"))
        assertTrue(enPhotoPrompt.contains("dishName"))
        assertTrue(enPhotoPrompt.contains("Creamy Mushroom Chicken"))
    }

    @Test
    fun `parseFoodResponse preserves dishName and computes exact total calories across ingredients`() {
        val rawJson = """
            ```json
            {
              "dishName": "  Kremalı Mantarlı Tavuk  ",
              "summary": "Yüksek proteinli kremalı tavuk tabağı.",
              "totalCalories": 999,
              "items": [
                { "name": "Tavuk Göğsü", "formattedPortion": "75g", "calories": 124, "proteinG": 23.2, "carbsG": 0.0, "fatG": 2.7 },
                { "name": "Mantar", "formattedPortion": "100g", "calories": 22, "proteinG": 3.1, "carbsG": 3.3, "fatG": 0.3 },
                { "name": "Krema", "formattedPortion": "50g", "calories": 170, "proteinG": 1.2, "carbsG": 1.8, "fatG": 17.5 }
              ]
            }
            ```
        """.trimIndent()

        val parsed = HealthAiService.parseFoodResponse(rawJson, isTurkish = true, mode = "PHOTO_MEAL")
        assertEquals("Kremalı Mantarlı Tavuk", parsed.dishName)
        assertEquals(3, parsed.items.size)
        assertEquals(316, parsed.totalCalories)
        assertEquals(HealthAiService.DEFAULT_FOOD_DISCLAIMER_TR, parsed.disclaimer)
    }
}
