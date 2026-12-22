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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToLong

/**
 * On-demand live market valuation service for shared Plan Room finance items.
 *
 * Uses free, reliable live market data sources with a 10-minute in-memory server cache:
 * - **FX (USD, EUR, GBP -> TRY):** Official TCMB XML (`tcmb.gov.tr/kurlar/today.xml`) with Yahoo FX fallback.
 * - **Crypto (BTC, ETH, SOL, etc.):** Official Binance Public API (`api.binance.com/api/v3/ticker/price`).
 * - **Gold (Gram, Çeyrek, Yarım, Tam, Cumhuriyet):** Binance `PAXGTRY`/`PAXGUSDT` with Yahoo `GC=F` fallback.
 * - **BIST & Global Stocks:** Yahoo Finance (`v8/finance/chart`) + Gemini AI symbol resolver for unknown names.
 */
object RoomFinanceValuationService {

    private const val TROY_OUNCE_IN_GRAMS = 31.1034768
    private const val CACHE_TTL_MS = 10L * 60L * 1000L // 10 minutes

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

    private data class MarketQuote(
        val price: Double,
        val currency: String
    )

    private data class CachedEntry<T>(
        val value: T,
        val expiresAtMs: Long
    )

    private val quoteCache = ConcurrentHashMap<String, CachedEntry<MarketQuote>>()
    @Volatile
    private var tcmbRatesCache: CachedEntry<Map<String, Double>>? = null

    private sealed interface AssetSpec {
        data class Stock(val yahooSymbol: String) : AssetSpec
        data class Crypto(val baseAsset: String) : AssetSpec
        data class Gold(val gramMultiplier: Double) : AssetSpec
        data object SilverGram : AssetSpec
        data class Currency(val code: String) : AssetSpec
    }

    private val knownCrypto: List<Pair<List<String>, String>> = listOf(
        listOf("bitcoin", "btc") to "BTC",
        listOf("ethereum", "eth") to "ETH",
        listOf("solana", "sol") to "SOL",
        listOf("ripple", "xrp") to "XRP",
        listOf("binance coin", "bnb") to "BNB",
        listOf("avalanche", "avax") to "AVAX",
        listOf("dogecoin", "doge") to "DOGE",
        listOf("cardano", "ada") to "ADA",
        listOf("tether", "usdt") to "USDT"
    )

    private val knownStocks: List<Pair<List<String>, String>> = listOf(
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
        listOf("meta", "facebook") to "META"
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

            if (unresolvedItems.isNotEmpty()) {
                val aiResolvedTickers = resolveTickersViaAi(unresolvedItems)
                aiResolvedTickers.forEach { (id, ticker) ->
                    if (ticker.endsWith("-USD")) {
                        resolvedSpecs[id] = AssetSpec.Crypto(ticker.removeSuffix("-USD"))
                    } else {
                        resolvedSpecs[id] = AssetSpec.Stock(ticker)
                    }
                }
            }

            if (resolvedSpecs.isEmpty()) return@withContext emptyMap()

            val tcmbRates by lazy { getCachedTcmbRates() }

            fun getTryRate(currencyCode: String): Double? {
                val code = currencyCode.uppercase()
                if (code == "TRY") return 1.0
                return tcmbRates[code] ?: getCachedYahooQuote("${code}TRY=X")?.price
            }

            fun convertCurrency(amount: Double, fromCurrency: String, toCurrency: String): Double? {
                val from = fromCurrency.trim().uppercase()
                val to = toCurrency.trim().uppercase()
                if (from == to) return amount

                val fromRate = getTryRate(from) ?: return null
                val toRate = getTryRate(to)?.takeIf { it > 0.0 } ?: return null
                return (amount * fromRate) / toRate
            }

            val results = mutableMapOf<String, Double>()
            for (item in items) {
                val spec = resolvedSpecs[item.id] ?: continue
                val unitPriceInTarget: Double? = when (spec) {
                    is AssetSpec.Currency -> convertCurrency(1.0, spec.code, item.currency)

                    is AssetSpec.Crypto -> {
                        val binanceQuote = fetchCryptoQuote(spec.baseAsset, item.currency)
                        if (binanceQuote != null) {
                            convertCurrency(binanceQuote.price, binanceQuote.currency, item.currency)
                        } else {
                            getCachedYahooQuote("${spec.baseAsset}-USD")?.let {
                                convertCurrency(it.price, it.currency, item.currency)
                            }
                        }
                    }

                    is AssetSpec.Gold -> {
                        // Primary: Official Binance PAXG (1 troy oz physical gold), Fallback: Yahoo GC=F
                        val ozQuote = fetchBinanceQuote("PAXGTRY", "TRY")
                            ?: fetchBinanceQuote("PAXGUSDT", "USD")
                            ?: getCachedYahooQuote("GC=F")
                        if (ozQuote != null && ozQuote.price > 0.0) {
                            val unitInQuoteCurrency = (ozQuote.price / TROY_OUNCE_IN_GRAMS) * spec.gramMultiplier
                            convertCurrency(unitInQuoteCurrency, ozQuote.currency, item.currency)
                        } else null
                    }

                    is AssetSpec.SilverGram -> {
                        val silverOz = getCachedYahooQuote("SI=F")
                        if (silverOz != null && silverOz.price > 0.0) {
                            val gramPrice = silverOz.price / TROY_OUNCE_IN_GRAMS
                            convertCurrency(gramPrice, silverOz.currency, item.currency)
                        } else null
                    }

                    is AssetSpec.Stock -> {
                        val quote = getCachedYahooQuote(spec.yahooSymbol)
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
                else -> AssetSpec.Gold(1.0)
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

        // 3. Crypto (Binance Public API)
        for ((aliases, baseAsset) in knownCrypto) {
            val matched = aliases.any { alias ->
                if (alias.contains(" ")) title.contains(alias)
                else words.contains(alias) || (alias.length >= 4 && title.contains(alias))
            }
            if (matched) return AssetSpec.Crypto(baseAsset)
        }

        // 4. Built-in BIST / US Stocks
        for ((aliases, ticker) in knownStocks) {
            val matched = aliases.any { alias ->
                if (alias.contains(" ")) title.contains(alias)
                else words.contains(alias) || (alias.length >= 4 && title.contains(alias))
            }
            if (matched) return AssetSpec.Stock(ticker)
        }

        return null
    }

    /**
     * Fetches official TCMB daily FX rates (USD, EUR, GBP -> TRY) with 10-minute cache.
     */
    private fun getCachedTcmbRates(): Map<String, Double> {
        val now = System.currentTimeMillis()
        tcmbRatesCache?.let { cached ->
            if (cached.expiresAtMs > now) return cached.value
        }

        val rates = mutableMapOf<String, Double>()
        try {
            val request = HttpRequest.newBuilder()
                .uri(URI.create("https://www.tcmb.gov.tr/kurlar/today.xml"))
                .header("User-Agent", "PlanoraServer/1.0")
                .timeout(Duration.ofSeconds(8))
                .GET()
                .build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() in 200..299) {
                val xml = response.body()
                val currencyBlockRegex = Regex(
                    """CurrencyCode="(USD|EUR|GBP)"[^>]*>.*?<ForexSelling>([0-9.]+)</ForexSelling>""",
                    setOf(RegexOption.DOT_MATCHES_ALL)
                )
                currencyBlockRegex.findAll(xml).forEach { match ->
                    val code = match.groupValues[1].uppercase()
                    val value = match.groupValues[2].toDoubleOrNull()
                    if (value != null && value > 0.0) {
                        rates[code] = value
                    }
                }
            }
        } catch (e: Exception) {
            println("[RoomFinanceValuationService] TCMB fetch failed: ${e.message}")
        }

        if (rates.isNotEmpty()) {
            tcmbRatesCache = CachedEntry(rates, now + CACHE_TTL_MS)
        }
        return rates
    }

    private fun fetchCryptoQuote(baseAsset: String, targetCurrency: String): MarketQuote? {
        if (baseAsset.equals("USDT", ignoreCase = true)) {
            return MarketQuote(1.0, "USD")
        }
        val preferredTry = targetCurrency.equals("TRY", ignoreCase = true)
        return if (preferredTry) {
            fetchBinanceQuote("${baseAsset}TRY", "TRY")
                ?: fetchBinanceQuote("${baseAsset}USDT", "USD")
        } else {
            fetchBinanceQuote("${baseAsset}USDT", "USD")
                ?: fetchBinanceQuote("${baseAsset}TRY", "TRY")
        }
    }

    /**
     * Fetches official Binance public ticker price with 10-minute cache.
     */
    private fun fetchBinanceQuote(binanceSymbol: String, quoteCurrency: String): MarketQuote? {
        val cacheKey = "BINANCE:$binanceSymbol"
        val now = System.currentTimeMillis()
        quoteCache[cacheKey]?.let { cached ->
            if (cached.expiresAtMs > now) return cached.value
        }

        return try {
            val url = "https://api.binance.com/api/v3/ticker/price?symbol=$binanceSymbol"
            val request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(8))
                .GET()
                .build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) return null

            val root = json.parseToJsonElement(response.body()).jsonObject
            val price = root["price"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: return null
            if (!price.isFinite() || price <= 0.0) return null

            val quote = MarketQuote(price = price, currency = quoteCurrency)
            quoteCache[cacheKey] = CachedEntry(quote, now + CACHE_TTL_MS)
            quote
        } catch (e: Exception) {
            println("[RoomFinanceValuationService] Binance fetch failed for $binanceSymbol: ${e.message}")
            null
        }
    }

    /**
     * Fetches live market price from Yahoo Finance with 10-minute server cache.
     */
    private fun getCachedYahooQuote(symbol: String): MarketQuote? {
        val cacheKey = "YAHOO:$symbol"
        val now = System.currentTimeMillis()
        quoteCache[cacheKey]?.let { cached ->
            if (cached.expiresAtMs > now) return cached.value
        }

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
                val quote = MarketQuote(price = price, currency = currency)
                quoteCache[cacheKey] = CachedEntry(quote, now + CACHE_TTL_MS)
                quote
            } else {
                null
            }
        } catch (e: Exception) {
            println("[RoomFinanceValuationService] Yahoo fetch failed for $symbol: ${e.message}")
            null
        }
    }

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

        val apiKey = AppConfig.geminiApiKey.takeIf { it.isNotBlank() }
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
