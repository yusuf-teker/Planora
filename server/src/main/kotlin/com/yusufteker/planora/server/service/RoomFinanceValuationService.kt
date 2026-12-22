package com.yusufteker.planora.server.service

import com.yusufteker.planora.server.AppConfig
import com.yusufteker.planora.shared.api.RoomFinanceItemDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import kotlin.math.roundToLong

/**
 * On-demand live market valuation service for shared Plan Room finance items.
 *
 * Uses a fast, accurate 2-layer architecture:
 * 1. Resolves each item to a market instrument (Turkish BIST stocks, global equities, gold/silver,
 *    currencies, crypto) via a built-in dictionary first, and uses AI (Gemini / fallback) to resolve
 *    Yahoo Finance ticker symbols for any unrecognized asset names.
 * 2. Fetches live real-time prices from Yahoo Finance (`v8/finance/chart`) and live FX rates
 *    (`USDTRY=X`, `EURTRY=X`, `GBPTRY=X`), then computes `quantity * liveUnitPrice` in each item's
 *    target currency.
 */
object RoomFinanceValuationService {

    private const val TROY_OUNCE_IN_GRAMS = 31.1034768

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(12))
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val aiModels = listOf(
        "gemini-2.5-flash-lite",
        "gemini-2.5-flash",
        "gemini-2.0-flash"
    )

    private sealed interface AssetSpec {
        data class YahooTicker(val symbol: String) : AssetSpec
        data class Gold(val gramMultiplier: Double) : AssetSpec
        data object SilverGram : AssetSpec
        data class Currency(val code: String) : AssetSpec
    }

    private data class YahooQuote(
        val price: Double,
        val currency: String
    )

    // Fast built-in dictionary for common Turkish BIST stocks, US stocks, and crypto (normalized keys)
    private val knownTickers: List<Pair<List<String>, String>> = listOf(
        listOf("aselsan", "asels") to "ASELS.IS",
        listOf("bim", "bimas", "bim birlesik") to "BIMAS.IS",
        listOf("thyao", "thy", "turk hava yollari") to "THYAO.IS",
        listOf("tupras", "tuprs") to "TUPRS.IS",
        listOf("garanti", "garan") to "GARAN.IS",
        listOf("akbank", "akbnk") to "AKBNK.IS",
        listOf("is bankasi", "isbank", "isctr") to "ISCTR.IS",
        listOf("yapi kredi", "ykbnk") to "YKBNK.IS",
        listOf("vakifbank", "vakbn") to "VAKBN.IS",
        listOf("halkbank", "halkb") to "HALKB.IS",
        listOf("koc holding", "kchol") to "KCHOL.IS",
        listOf("sabanci", "sahol") to "SAHOL.IS",
        listOf("eregli", "erdemir", "eregl") to "EREGL.IS",
        listOf("ford otosan", "froto") to "FROTO.IS",
        listOf("tofas", "toaso") to "TOASO.IS",
        listOf("sisecam", "sise") to "SISE.IS",
        listOf("turkcell", "tcell") to "TCELL.IS",
        listOf("turk telekom", "ttkom") to "TTKOM.IS",
        listOf("pegasus", "pgsus") to "PGSUS.IS",
        listOf("migros", "mgros") to "MGROS.IS",
        listOf("sok market", "sokm") to "SOKM.IS",
        listOf("arcelik", "arclk") to "ARCLK.IS",
        listOf("vestel", "vestl") to "VESTL.IS",
        listOf("sasa") to "SASA.IS",
        listOf("hektas", "hekts") to "HEKTS.IS",
        listOf("astor") to "ASTOR.IS",
        listOf("kontrolmatik", "kontr") to "KONTR.IS",
        listOf("enka", "enkai") to "ENKAI.IS",
        listOf("dogus", "doas") to "DOAS.IS",
        listOf("petkim", "petkm") to "PETKM.IS",
        listOf("ulker") to "ULKER.IS",
        listOf("mavi") to "MAVI.IS",
        listOf("coca cola", "ccola") to "CCOLA.IS",
        listOf("anadolu efes", "aefes") to "AEFES.IS",
        listOf("tav havalimanlari", "tavhl") to "TAVHL.IS",
        listOf("otokar", "otkar") to "OTKAR.IS",
        listOf("turk traktor", "ttrak") to "TTRAK.IS",
        listOf("koza altin", "kozal") to "KOZAL.IS",
        listOf("emlak konut", "ekgyo") to "EKGYO.IS",
        listOf("kardemir", "krdmd") to "KRDMD.IS",
        listOf("borusan", "brsan") to "BRSAN.IS",
        listOf("cimsa") to "CIMSA.IS",
        listOf("oyak cimento", "oyakc") to "OYAKC.IS",
        listOf("gubre", "gubrf") to "GUBRF.IS",
        listOf("alarko", "alark") to "ALARK.IS",
        listOf("dogan holding", "dohol") to "DOHOL.IS",
        listOf("apple", "aapl") to "AAPL",
        listOf("nvidia", "nvda") to "NVDA",
        listOf("tesla", "tsla") to "TSLA",
        listOf("microsoft", "msft") to "MSFT",
        listOf("google", "alphabet", "googl") to "GOOGL",
        listOf("amazon", "amzn") to "AMZN",
        listOf("meta", "facebook") to "META",
        listOf("bitcoin", "btc") to "BTC-USD",
        listOf("ethereum", "eth") to "ETH-USD",
        listOf("solana", "sol") to "SOL-USD"
    )

    /**
     * Estimates current total values for the given [items] using live market prices.
     *
     * @param items List of room finance items to value.
     * @return Map of `itemId -> newEstimatedTotalValue` for items that could be priced reliably.
     */
    suspend fun estimateCurrentValues(items: List<RoomFinanceItemDto>): Map<String, Double> =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext emptyMap()

            // 1. Resolve built-in specs first
            val resolvedSpecs = mutableMapOf<String, AssetSpec>()
            val unresolvedItems = mutableListOf<RoomFinanceItemDto>()

            for (item in items) {
                val spec = resolveBuiltInSpec(item.title, item.unit)
                if (spec != null) {
                    resolvedSpecs[item.id] = spec
                } else {
                    unresolvedItems.add(item)
                }
            }

            // 2. For any unrecognized asset names, ask AI to map them to Yahoo Finance ticker symbols
            if (unresolvedItems.isNotEmpty()) {
                val aiResolvedTickers = resolveTickersViaAi(unresolvedItems)
                aiResolvedTickers.forEach { (id, ticker) ->
                    resolvedSpecs[id] = AssetSpec.YahooTicker(ticker)
                }
            }

            if (resolvedSpecs.isEmpty()) return@withContext emptyMap()

            // 3. Cache Yahoo quotes & FX rates per batch request
            val quoteCache = mutableMapOf<String, YahooQuote?>()
            fun getQuote(symbol: String): YahooQuote? = quoteCache.getOrPut(symbol) {
                fetchYahooQuote(symbol)
            }

            val usdTry by lazy { getQuote("USDTRY=X")?.price }
            val eurTry by lazy { getQuote("EURTRY=X")?.price }
            val gbpTry by lazy { getQuote("GBPTRY=X")?.price }

            fun convertCurrency(amount: Double, fromCurrency: String, toCurrency: String): Double? {
                val from = fromCurrency.trim().uppercase()
                val to = toCurrency.trim().uppercase()
                if (from == to) return amount

                // Convert `from` -> TRY first, then TRY -> `to`
                val inTry = when (from) {
                    "TRY" -> amount
                    "USD" -> usdTry?.let { amount * it }
                    "EUR" -> eurTry?.let { amount * it }
                    "GBP" -> gbpTry?.let { amount * it }
                    else -> null
                } ?: return null

                return when (to) {
                    "TRY" -> inTry
                    "USD" -> usdTry?.takeIf { it > 0.0 }?.let { inTry / it }
                    "EUR" -> eurTry?.takeIf { it > 0.0 }?.let { inTry / it }
                    "GBP" -> gbpTry?.takeIf { it > 0.0 }?.let { inTry / it }
                    else -> null
                }
            }

            // 4. Calculate live total value for each resolved item
            val results = mutableMapOf<String, Double>()
            for (item in items) {
                val spec = resolvedSpecs[item.id] ?: continue
                val unitPriceInTarget: Double? = when (spec) {
                    is AssetSpec.Currency -> convertCurrency(1.0, spec.code, item.currency)
                    is AssetSpec.Gold -> {
                        val goldOzUsd = getQuote("GC=F")?.price
                        if (goldOzUsd != null && goldOzUsd > 0.0) {
                            val unitUsd = (goldOzUsd / TROY_OUNCE_IN_GRAMS) * spec.gramMultiplier
                            convertCurrency(unitUsd, "USD", item.currency)
                        } else null
                    }
                    is AssetSpec.SilverGram -> {
                        val silverOzUsd = getQuote("SI=F")?.price
                        if (silverOzUsd != null && silverOzUsd > 0.0) {
                            val gramUsd = silverOzUsd / TROY_OUNCE_IN_GRAMS
                            convertCurrency(gramUsd, "USD", item.currency)
                        } else null
                    }
                    is AssetSpec.YahooTicker -> {
                        val quote = getQuote(spec.symbol)
                        if (quote != null && quote.price > 0.0) {
                            convertCurrency(quote.price, quote.currency, item.currency)
                        } else null
                    }
                }

                if (unitPriceInTarget != null && unitPriceInTarget.isFinite() && unitPriceInTarget > 0.0) {
                    val total = item.quantity * unitPriceInTarget
                    val rounded = (total * 100.0).roundToLong() / 100.0
                    if (rounded > 0.0) {
                        results[item.id] = rounded
                    }
                }
            }

            println("[RoomFinanceValuationService] Valued ${results.size}/${items.size} items.")
            results
        }

    private fun resolveBuiltInSpec(rawTitle: String, rawUnit: String): AssetSpec? {
        val title = normalizeTurkish(rawTitle)
        val unit = normalizeTurkish(rawUnit)
        val words = title.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.toSet()

        // 1. Gold & Silver
        if (title.contains("altin") || title.contains("gold") || title.contains("xau")) {
            return when {
                title.contains("ceyrek") -> AssetSpec.Gold(1.63)
                title.contains("yarim") -> AssetSpec.Gold(3.26)
                title.contains("cumhuriyet") || title.contains("ata") -> AssetSpec.Gold(6.72)
                title.contains("tam") -> AssetSpec.Gold(6.52)
                else -> AssetSpec.Gold(1.0) // Gram Altın
            }
        }
        if (title.contains("gumus") || title.contains("silver") || title.contains("xag")) {
            return AssetSpec.SilverGram
        }

        // 2. Currencies / Cash
        if (title.contains("dolar") || title.contains("usd") || rawTitle.contains("$") ||
            (unit == "$" && words.size <= 1)
        ) {
            return AssetSpec.Currency("USD")
        }
        if (title.contains("euro") || title.contains("eur") || rawTitle.contains("€") ||
            (unit == "€" && words.size <= 1)
        ) {
            return AssetSpec.Currency("EUR")
        }
        if (title.contains("sterlin") || title.contains("gbp") || rawTitle.contains("£")) {
            return AssetSpec.Currency("GBP")
        }
        if (title == "tl" || title == "try" || title == "nakit" || title == "nakit tl" || title == "turk lirasi") {
            return AssetSpec.Currency("TRY")
        }

        // 3. Built-in BIST / US Stocks / Crypto dictionary
        for ((aliases, ticker) in knownTickers) {
            val matched = aliases.any { alias ->
                if (alias.contains(" ")) {
                    title.contains(alias)
                } else {
                    words.contains(alias) || (alias.length >= 4 && title.contains(alias))
                }
            }
            if (matched) return AssetSpec.YahooTicker(ticker)
        }

        return null
    }

    /**
     * Fetches the latest live market price and currency for a Yahoo Finance symbol.
     */
    private fun fetchYahooQuote(symbol: String): YahooQuote? {
        return try {
            val encoded = URLEncoder.encode(symbol, StandardCharsets.UTF_8)
            val url = "https://query1.finance.yahoo.com/v8/finance/chart/$encoded?interval=1d&range=1d"
            val request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "Mozilla/5.0 (compatible; PlanoraServer/1.0)")
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build()

            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) {
                println("[RoomFinanceValuationService] Yahoo HTTP ${response.statusCode()} for $symbol")
                return null
            }

            val root = json.parseToJsonElement(response.body()).jsonObject
            val meta = root["chart"]?.jsonObject
                ?.get("result")?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("meta")?.jsonObject ?: return null

            val price = meta["regularMarketPrice"]?.jsonPrimitive?.doubleOrNull
                ?: meta["chartPreviousClose"]?.jsonPrimitive?.doubleOrNull
                ?: return null
            val currency = meta["currency"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "USD"

            if (price.isFinite() && price > 0.0) {
                YahooQuote(price = price, currency = currency)
            } else {
                null
            }
        } catch (e: Exception) {
            println("[RoomFinanceValuationService] Yahoo fetch failed for $symbol: ${e.message}")
            null
        }
    }

    /**
     * Uses Gemini (or fallback LLM) to resolve unrecognized asset titles into Yahoo Finance tickers
     * (e.g. "Tofaş" -> "TOASO.IS", "Palantir" -> "PLTR").
     */
    private fun resolveTickersViaAi(items: List<RoomFinanceItemDto>): Map<String, String> {
        val payload = buildJsonArray {
            items.forEach { item ->
                add(buildJsonObject {
                    put("id", item.id)
                    put("title", item.title)
                    put("unit", item.unit)
                })
            }
        }.toString()

        val prompt = """
            Map each financial asset below to its exact Yahoo Finance ticker symbol.
            - For Turkish BIST stocks, append `.IS` (e.g. "BİM" -> "BIMAS.IS", "Aselsan" -> "ASELS.IS", "Koç Holding" -> "KCHOL.IS").
            - For US stocks, use standard symbol (e.g. "Apple" -> "AAPL", "Nvidia" -> "NVDA").
            - For crypto, use `SYMBOL-USD` (e.g. "Ripple" -> "XRP-USD").
            - Omit any item that is not a publicly traded asset.

            Input:
            $payload

            Respond ONLY with valid JSON:
            {"tickers":[{"id":"item_id","symbol":"TICKER"}]}
        """.trimIndent()

        val apiKey = AppConfig.geminiApiKey?.takeIf { it.isNotBlank() }
        if (apiKey != null) {
            for (model in aiModels) {
                val parsed = callGeminiForTickers(apiKey, model, prompt)
                if (parsed != null) return parsed
            }
        }

        val fallbackRaw = AiFallbackClient.requestJson(
            systemPrompt = "You map financial asset names to Yahoo Finance ticker symbols. Respond strictly with valid JSON.",
            userPrompt = prompt,
            maxTokens = 512,
            isPremium = true
        )
        if (fallbackRaw != null) {
            return parseTickersJson(fallbackRaw)
        }

        return emptyMap()
    }

    private fun callGeminiForTickers(apiKey: String, model: String, prompt: String): Map<String, String>? {
        return try {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val requestBody = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", prompt) })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.0)
                    put("responseMimeType", "application/json")
                })
            }.toString()

            val request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(15))
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .build()

            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) {
                println("[RoomFinanceValuationService] Gemini ticker resolve ($model) HTTP ${response.statusCode()}")
                return null
            }

            val root = json.parseToJsonElement(response.body()).jsonObject
            val text = root["candidates"]?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray
                ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("\n")
                ?.trim() ?: return null

            parseTickersJson(text)
        } catch (e: Exception) {
            println("[RoomFinanceValuationService] Gemini ticker resolve ($model) exception: ${e.message}")
            null
        }
    }

    private fun parseTickersJson(raw: String): Map<String, String> {
        val cleaned = extractJsonObject(raw) ?: return emptyMap()
        return try {
            val root = json.parseToJsonElement(cleaned).jsonObject
            val arr = root["tickers"]?.jsonArray ?: return emptyMap()
            val map = mutableMapOf<String, String>()
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val id = obj["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: continue
                val symbol = obj["symbol"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase()?.takeIf { it.isNotBlank() } ?: continue
                map[id] = symbol
            }
            map
        } catch (_: Exception) {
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

    private fun normalizeTurkish(input: String): String {
        return input.trim()
            .replace('İ', 'i')
            .replace('I', 'i')
            .replace('ı', 'i')
            .lowercase()
            .replace('ş', 's')
            .replace('ğ', 'g')
            .replace('ü', 'u')
            .replace('ö', 'o')
            .replace('ç', 'c')
    }
}
