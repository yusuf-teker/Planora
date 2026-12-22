package com.yusufteker.planora.server.service

import com.yusufteker.planora.server.AppConfig
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.LocalDate

/**
 * On-demand AI market valuation service for shared Plan Room finance items.
 *
 * Uses Google Gemini with Google Search Grounding (`google_search`) to look up current live
 * prices for stocks (e.g. BIST tickers like BIMAS, ASELS), precious metals (gram/quarter gold),
 * foreign currencies (USD, EUR), and crypto, then calculates `quantity * unitPrice` in each
 * item's target currency.
 */
object RoomFinanceValuationService {

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val groundedModels = listOf(
        "gemini-2.5-flash",
        "gemini-2.5-flash-lite"
    )

    /**
     * Estimates current total values for the given [items] in a single batch AI call.
     *
     * @param items List of room finance items to value.
     * @return Map of `itemId -> newEstimatedTotalValue` for items that could be priced reliably.
     */
    suspend fun estimateCurrentValues(items: List<RoomFinanceItemDto>): Map<String, Double> =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext emptyMap()

            val today = LocalDate.now().toString()
            val itemsPayload = buildJsonArray {
                items.forEach { item ->
                    add(buildJsonObject {
                        put("id", item.id)
                        put("title", item.title)
                        put("quantity", item.quantity)
                        put("unit", item.unit)
                        put("currency", item.currency)
                    })
                }
            }.toString()

            val prompt = """
                Today's date is $today.
                You are a financial market data assistant. Use Google Search to find the latest live market prices for each asset below (Turkish BIST stocks like BİM/BIMAS, Aselsan/ASELS, THYAO, gram gold / gram altın, çeyrek altın, USD/TRY, EUR/TRY, crypto, etc.).

                For each item in the input array:
                - Identify the asset from `title` and `unit` (e.g. "BİM" or "BİM Hissesi" = BIMAS.IS on BIST; "Aselsan" = ASELS.IS; "Altın" with unit "gr" = Gram Altın in TRY; "Dolar" with unit "$" = USD; "Euro" with unit "€" = EUR).
                - Find the latest live unit price and convert it to the item's `currency` (e.g. TRY, USD, EUR).
                - Calculate `estimatedValue = round(quantity * unitPriceInTargetCurrency, 2)`.
                - If the asset is already cash in the exact same currency (e.g. unit "TL" and currency "TRY"), then `estimatedValue = quantity`.
                - If an item is not a recognizable market asset and cannot be priced, omit it from the response.

                Input items:
                $itemsPayload

                Respond ONLY with a valid JSON object (no markdown, no explanation) in this exact format:
                {"items":[{"id":"item_id_here","estimatedValue":12345.67}]}
            """.trimIndent()

            val apiKey = AppConfig.geminiApiKey?.takeIf { it.isNotBlank() }
            if (apiKey != null) {
                for (model in groundedModels) {
                    val result = callGeminiWithSearch(apiKey, model, prompt)
                    if (result != null && result.isNotEmpty()) {
                        return@withContext result
                    }
                }
            }

            // Fallback to OpenRouter / DeepSeek if Gemini is unavailable
            val fallbackRaw = AiFallbackClient.requestJson(
                systemPrompt = "You are a financial market valuation assistant. Respond strictly with valid JSON.",
                userPrompt = prompt,
                maxTokens = 1024,
                isPremium = true
            )
            if (fallbackRaw != null) {
                return@withContext parseValuationJson(fallbackRaw)
            }

            emptyMap()
        }

    private fun callGeminiWithSearch(
        apiKey: String,
        model: String,
        prompt: String
    ): Map<String, Double>? {
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val requestBody = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", prompt)
                            })
                        })
                    })
                })
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("google_search", buildJsonObject {})
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.1)
                })
            }.toString()

            val httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(30))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build()

            val response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString())
            println("[RoomFinanceValuationService] Gemini ($model) HTTP ${response.statusCode()}")
            if (response.statusCode() !in 200..299) {
                println("[RoomFinanceValuationService] Error body: ${response.body().take(400)}")
                return null
            }

            val root = json.parseToJsonElement(response.body()).jsonObject
            val candidates = root["candidates"]?.jsonArray ?: return null
            val parts = candidates.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray ?: return null

            val combinedText = parts.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                .joinToString("\n")
                .trim()

            if (combinedText.isBlank()) return null
            parseValuationJson(combinedText)
        } catch (e: Exception) {
            println("[RoomFinanceValuationService] Gemini ($model) exception: ${e.message}")
            null
        }
    }

    private fun parseValuationJson(raw: String): Map<String, Double> {
        val cleaned = extractJsonObject(raw) ?: return emptyMap()
        return try {
            val root = json.parseToJsonElement(cleaned).jsonObject
            val itemsArray = root["items"]?.jsonArray ?: return emptyMap()
            val result = mutableMapOf<String, Double>()
            for (element in itemsArray) {
                val obj = element as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                val value = obj["estimatedValue"]?.jsonPrimitive?.doubleOrNull
                if (value != null && value.isFinite() && value > 0.0) {
                    result[id] = value
                }
            }
            result
        } catch (e: Exception) {
            println("[RoomFinanceValuationService] JSON parse failed: ${e.message}")
            emptyMap()
        }
    }

    private fun extractJsonObject(raw: String): String? {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.substringAfter("\n", text)
            if (text.endsWith("```")) {
                text = text.substringBeforeLast("```").trim()
            }
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start == -1 || end == -1 || end <= start) return null
        return text.substring(start, end + 1)
    }
}
