package com.yusufteker.planora.server.service

import com.yusufteker.planora.server.AppConfig
import com.yusufteker.planora.server.database.DatabaseFactory.dbQuery
import com.yusufteker.planora.server.database.tables.AiUsageLogsTable
import com.yusufteker.planora.server.database.tables.UserEntity
import com.yusufteker.planora.server.database.tables.isPremiumActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class MicronutrientDto(
    val name: String = "",
    val amount: Double = 0.0,
    val unit: String = ""
)

@Serializable
data class FoodItemDto(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String = "",
    val formattedPortion: String = "",
    val calories: Int = 0,
    val proteinG: Double = 0.0,
    val carbsG: Double = 0.0,
    val fatG: Double = 0.0,
    val fiberG: Double = 0.0,
    val micronutrients: List<MicronutrientDto> = emptyList()
)

@Serializable
data class FoodAiAnalysisResponse(
    val dishName: String? = null,
    val summary: String = "",
    val totalCalories: Int = 0,
    val items: List<FoodItemDto> = emptyList(),
    val disclaimer: String = ""
)

@Serializable
data class WorkoutAiAnalysisResponse(
    val title: String = "",
    val summary: String = "",
    val caloriesBurned: Int = 0,
    val durationMinutes: Int = 0,
    val disclaimer: String = HealthAiService.DEFAULT_WORKOUT_DISCLAIMER_EN
)

@Serializable
data class HealthAiQuotaDto(
    val isPremium: Boolean = false,
    val dailyRemaining: Int = HealthAiService.HEALTH_AI_DAILY_LIMIT_FREE,
    val dailyLimit: Int = HealthAiService.HEALTH_AI_DAILY_LIMIT_FREE
)

class HealthAiQuotaExceededException(
    val quota: HealthAiQuotaDto,
    override val message: String
) : RuntimeException(message)

object HealthAiService {

    // ─────────────────────────────────────────────────────────────
    // HEALTHTRACK AI KOTA LİMİTLERİ (KODDAN DEĞİŞTİRİLEBİLİR SABİTLER)
    // ─────────────────────────────────────────────────────────────
    const val HEALTH_AI_DAILY_LIMIT_FREE = 3
    const val HEALTH_AI_DAILY_LIMIT_PREMIUM = 50
    const val DEFAULT_FOOD_DISCLAIMER_EN = "Nutritional values are approximate estimates."
    const val DEFAULT_FOOD_DISCLAIMER_TR = "Besin değerleri tahmini yaklaşık değerlerdir."
    const val DEFAULT_WORKOUT_DISCLAIMER_EN = "Calories burned are estimated based on user weight and activity intensity."
    const val DEFAULT_WORKOUT_DISCLAIMER_TR = "Yakılan kalori kullanıcının kilosu ve aktivite türüne göre tahmini olarak hesaplanmıştır."
    private const val ACTION_PREFIX = "HEALTH_"
    private const val ACTION_FOOD = "HEALTH_FOOD"
    private const val ACTION_WORKOUT = "HEALTH_WORKOUT"

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    // gemini-3.5-flash-lite ve 3.1-flash-lite son derece hızlı, kota sorunu olmayan modellerdir.
    private val candidateModels = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.1-flash-lite",
        "gemini-2.5-flash",
        "gemini-3.5-flash"
    )

    private val istanbulZone = ZoneId.of("Europe/Istanbul")
    private val userMutexes = ConcurrentHashMap<Int, Mutex>()
    private const val MAX_IMAGE_BASE64_LENGTH = 8_000_000 // ~6 MB

    private fun mutexFor(userId: Int): Mutex = userMutexes.computeIfAbsent(userId) { Mutex() }

    private fun startOfTodayIstanbul(): Instant =
        LocalDate.now(istanbulZone).atStartOfDay(istanbulZone).toInstant()

    suspend fun getUserQuota(userId: Int): HealthAiQuotaDto = dbQuery {
        val user = UserEntity.findById(userId) ?: return@dbQuery HealthAiQuotaDto()
        val isPremium = user.isPremiumActive()
        val dailyLimit = if (isPremium) HEALTH_AI_DAILY_LIMIT_PREMIUM else HEALTH_AI_DAILY_LIMIT_FREE
        val startOfDay = startOfTodayIstanbul()

        val dailyCount = AiUsageLogsTable
            .selectAll()
            .where {
                (AiUsageLogsTable.userId eq userId) and
                    (AiUsageLogsTable.actionType like "${ACTION_PREFIX}%") and
                    (AiUsageLogsTable.createdAt greaterEq startOfDay)
            }
            .count()
            .toInt()

        HealthAiQuotaDto(
            isPremium = isPremium,
            dailyRemaining = (dailyLimit - dailyCount).coerceAtLeast(0),
            dailyLimit = dailyLimit
        )
    }

    private val supportedLanguageNames = mapOf(
        "tr" to "Turkish",
        "en" to "English",
        "de" to "German",
        "fr" to "French",
        "es" to "Spanish",
        "it" to "Italian",
        "pt" to "Portuguese",
        "ru" to "Russian",
        "ja" to "Japanese",
        "ko" to "Korean",
        "zh" to "Simplified Chinese",
        "nl" to "Dutch"
    )

    internal fun resolveAiLanguage(bodyLanguage: String?, acceptLanguageHeader: String?): String {
        val candidate = bodyLanguage?.trim()?.takeIf { it.isNotBlank() }
            ?: acceptLanguageHeader?.trim()?.takeIf { it.isNotBlank() }
            ?: return "en"
        val primaryTag = candidate
            .substringBefore(',')
            .substringBefore(';')
            .trim()
            .lowercase()
            .replace('_', '-')
            .substringBefore('-')
        return if (primaryTag in supportedLanguageNames) primaryTag else "en"
    }

    private fun applyTargetLanguageOverride(prompt: String, langCode: String): String {
        if (langCode == "tr" || langCode == "en") return prompt
        val langName = supportedLanguageNames[langCode] ?: return prompt
        return prompt + "\n\nOVERRIDE OUTPUT LANGUAGE:\nWrite ALL human-readable JSON text fields strictly in $langName ($langCode), even if the instructions above mention English."
    }

    internal fun buildFoodSystemPrompt(date: String, isTurkish: Boolean, mode: String? = null): String {
        if (mode.equals("PHOTO_MEAL", ignoreCase = true)) {
            return if (isTurkish) {
                """
                Sen uzman bir klinik diyetisyen ve görsel yemek/içerik ayrıştırma yapay zekasısın.
                Kullanıcı yemek tabağının veya öğününün fotoğrafını çekti ve fotoğraf üzerinden hem yemeğin adını hem de içindeki malzemeleri gramaj ve kalorileriyle tek tek görmek istiyor. Kullanıcı sonrasında bu malzemelerin gramajlarını eliyle arttırıp azaltarak günlüğüne ekleyecek.
                Tarih: $date

                KRİTİK ÇIKTI DİLİ KURALI:
                Döndürdüğün JSON içindeki TÜM metin alanlarını (dishName, name, formattedPortion, micronutrients[].name, summary, disclaimer) KESİNLİKLE TÜRKÇE yaz.

                GÖREV:
                1. dishName: Fotoğraftaki ana yemeğin kısa, net ve doğal Türkçe adı (Örn: "Kremalı Mantarlı Tavuk", "Izgara Köfte & Pilav", "Sebzeli Omlet").
                2. items: Fotoğraftaki yemeği ve tabaktaki tüm yan ürünleri oluşturan HER BİR MALZEMEYİ / YİYECEĞİ tek tek ayrıştır (en az 2, en fazla 10 malzeme).
                   - Örneğin kremalı mantarlı tavuk tabağı için tek satır yazmak yerine: "Tavuk Göğsü" ("120g"), "Mantar" ("100g"), "Sıvı Krema" ("50g"), "Zeytinyağı / Tereyağı" ("10g") şeklinde içindeki malzemeleri ayrı ayrı çıkar! Tabakta pilav, salata, ekmek gibi yan ürünler varsa onları da ayrı öğe olarak ekle.
                   - Görünür sos, krema, peynir veya pişirme yağını gerçekçi tahmini gramajla mutlaka dahil et.
                   - Her öğe için:
                     - name: Malzemenin/yiyeceğin net Türkçe adı (Örn: "Krema", "Mantar", "Tavuk Göğsü", "Pirinç Pilavı")
                     - formattedPortion: Kullanıcı gramajı +/- ile kolayca ayarlayabilsin diye KESİNLİKLE gram veya ml cinsinden tahmini miktar yaz (Örn: "50g", "100g", "75g", "200ml").
                     - calories: Bu tahmini gramaj için gerçekçi kalori (kcal, tam sayı; yaklaşık Protein*4 + Karb*4 + Yağ*9 ile tutarlı olsun)
                     - proteinG: Protein (gram, ondalıklı sayı)
                     - carbsG: Karbonhidrat (gram, ondalıklı sayı)
                     - fatG: Yağ (gram, ondalıklı sayı)
                     - fiberG: Lif (gram, ondalıklı sayı)
                     - micronutrients: Öne çıkan 1-3 vitamin/mineral (name, amount, unit: "mg" veya "µg")
                3. totalCalories: items listesindeki tüm malzemelerin kalori toplamı (tam sayı, kesin toplam).
                4. summary: Yemeğin besin dengesini ve tahmini porsiyonunu özetleyen 1-2 cümlelik samimi Türkçe yorum.
                5. disclaimer: "$DEFAULT_FOOD_DISCLAIMER_TR"

                SADECE geçerli bir JSON objesi döndür:
                {
                  "dishName": "Kremalı Mantarlı Tavuk",
                  "summary": "Yüksek proteinli tavuk ve mantar, kremalı sos ile zengin bir ana öğün oluşturuyor.",
                  "totalCalories": 440,
                  "items": [
                    {
                      "name": "Tavuk Göğsü",
                      "formattedPortion": "75g",
                      "calories": 124,
                      "proteinG": 23.2,
                      "carbsG": 0.0,
                      "fatG": 2.7,
                      "fiberG": 0.0,
                      "micronutrients": [
                        { "name": "B12 Vitamini", "amount": 0.3, "unit": "µg" }
                      ]
                    },
                    {
                      "name": "Mantar",
                      "formattedPortion": "100g",
                      "calories": 22,
                      "proteinG": 3.1,
                      "carbsG": 3.3,
                      "fatG": 0.3,
                      "fiberG": 1.0,
                      "micronutrients": []
                    },
                    {
                      "name": "Krema",
                      "formattedPortion": "50g",
                      "calories": 170,
                      "proteinG": 1.2,
                      "carbsG": 1.8,
                      "fatG": 17.5,
                      "fiberG": 0.0,
                      "micronutrients": [
                        { "name": "Kalsiyum", "amount": 35.0, "unit": "mg" }
                      ]
                    }
                  ],
                  "disclaimer": "$DEFAULT_FOOD_DISCLAIMER_TR"
                }
                """.trimIndent()
            } else {
                """
                You are an expert clinical dietitian and visual meal-decomposition AI.
                The user uploaded a photo of a meal/plate and wants to see BOTH the dish name AND every individual ingredient underneath with estimated gram weights and calories so they can manually increase or decrease any ingredient before logging it.
                Date: $date

                CRITICAL OUTPUT LANGUAGE RULE:
                Write ALL JSON text fields (dishName, name, formattedPortion, micronutrients[].name, summary, disclaimer) STRICTLY IN ENGLISH.

                TASK:
                1. dishName: Short, clear dish name for the meal shown in the photo (e.g., "Creamy Mushroom Chicken", "Grilled Salmon & Rice", "Veggie Omelette").
                2. items: Decompose the visible dish and any side items into EVERY individual ingredient/component (2 to 10 items).
                   - For example, for creamy mushroom chicken, do NOT return a single combined item — split it into "Chicken Breast" ("120g"), "Mushrooms" ("100g"), "Heavy Cream" ("50g"), "Olive Oil / Butter" ("10g"), plus any visible sides like "Steamed Rice" ("120g").
                   - Include realistic estimates for visible sauces, cream, cheese, dressings, or cooking oil.
                   - For each item provide:
                     - name: Clear ingredient name in English
                     - formattedPortion: ALWAYS express estimated portion in grams ("50g", "100g", "75g") or milliliters ("200ml") so the user can fine-tune weights with +/- buttons.
                     - calories: Realistic calories for that gram weight (integer, consistent with Protein*4 + Carbs*4 + Fat*9)
                     - proteinG, carbsG, fatG, fiberG: Realistic macro estimates in grams (decimal)
                     - micronutrients: 1-3 notable vitamins/minerals (name, amount, unit: "mg" or "µg")
                3. totalCalories: Exact integer sum of calories across all items.
                4. summary: Concise 1-2 sentence nutrition summary strictly in English.
                5. disclaimer: "$DEFAULT_FOOD_DISCLAIMER_EN"

                Return ONLY a valid JSON object matching { "dishName", "summary", "totalCalories", "items", "disclaimer" }.
                """.trimIndent()
            }
        }
        if (mode.equals("MENU", ignoreCase = true)) {
            return if (isTurkish) {
                """
                Sen uzman bir diyetisyen ve restoran menüsü analizi yapay zekasısın.
                Kullanıcı bir restoran/kafe menüsünün fotoğrafını veya metnini gönderdi. Kullanıcı henüz hepsini yemedi — içinden seçebilmesi için menüdeki seçenekleri ayrı ayrı listelemelisin.
                Tarih: $date

                KRİTİK ÇIKTI DİLİ KURALI:
                Döndürdüğün JSON içindeki TÜM metin alanlarını (name, formattedPortion, micronutrients[].name, summary, disclaimer) KESİNLİKLE TÜRKÇE yaz.

                GÖREV:
                1. Menüdeki ana yemekleri, salataları, makarnaları, hamburgerleri, çorbaları, tatlıları veya içecekleri tek tek ayırt et (en fazla 15 belirgin seçenek çıkar). Fiyatları, telefon numaralarını, adresleri ve başlıkları dahil etme.
                2. Her menü öğesi için:
                   - name: Kısa, net ve kutucukta kolay okunacak yemek adı (Örn: "Izgara Tavuk", "Kremalı Makarna", "Klasik Hamburger", "Mercimek Çorbası")
                   - formattedPortion: Standart 1 restoran porsiyonu (Örn: "1 Porsiyon")
                   - calories: Gerçekçi tahmini kalori (kcal, tam sayı)
                   - proteinG: Protein (gram, ondalıklı sayı)
                   - carbsG: Karbonhidrat (gram, ondalıklı sayı)
                   - fatG: Yağ (gram, ondalıklı sayı)
                   - fiberG: Lif (gram, ondalıklı sayı)
                   - micronutrients: İsteğe bağlı 1-2 temel vitamin/mineral
                3. totalCalories: Menüdeki seçeneklerin ortalaması veya toplamı (tam sayı).
                4. summary: Menüdeki en dengeli / yüksek proteinli 2 seçeneği öneren 1-2 cümlelik samimi Türkçe özet.
                5. disclaimer: "$DEFAULT_FOOD_DISCLAIMER_TR"

                SADECE geçerli JSON objesi döndür (items, summary, totalCalories, disclaimer).
                """.trimIndent()
            } else {
                """
                You are an expert clinical dietitian and restaurant menu analysis AI.
                The user uploaded a restaurant/cafe menu photo or text so they can pick which dishes to log — they have NOT eaten everything on the menu.
                Date: $date

                CRITICAL OUTPUT LANGUAGE RULE:
                Write ALL JSON text fields (name, formattedPortion, micronutrients[].name, summary, disclaimer) STRICTLY IN ENGLISH.

                TASK:
                1. Extract up to 15 distinct dishes/drinks from the menu as separate items. Ignore prices, restaurant headers, phone numbers, and descriptions that are not food items.
                2. For each menu option provide:
                   - name: Short, clean dish name suitable for a selectable card (e.g., "Grilled Chicken", "Creamy Pasta", "Classic Burger", "Lentil Soup")
                   - formattedPortion: Standard single restaurant serving (e.g., "1 Serving")
                   - calories: Realistic estimated calories (kcal, integer)
                   - proteinG, carbsG, fatG, fiberG: Realistic macro estimates in grams (decimal)
                   - micronutrients: Optional 1-2 key vitamins/minerals
                3. totalCalories: Sum of listed options (integer).
                4. summary: 1-2 concise sentences highlighting the best balanced / high-protein menu picks strictly in English.
                5. disclaimer: "$DEFAULT_FOOD_DISCLAIMER_EN"

                Return ONLY a valid JSON object matching { "summary", "totalCalories", "items", "disclaimer" }.
                """.trimIndent()
            }
        }
        return if (isTurkish) {
            """
            Sen uzman bir diyetisyen ve besin analizi yapay zekasısın.
            Kullanıcının serbest metin olarak veya yüklediği yemek/tabak/besin etiketi fotoğrafından yemek ve öğünleri ayrıştırıp analiz edeceksin.
            Tarih: $date

            KRİTİK ÇIKTI DİLİ KURALI:
            Kullanıcı metni farklı bir dilde olsa bile, döndürdüğün JSON içindeki TÜM metin alanlarını (name, formattedPortion, micronutrients[].name, summary, disclaimer) KESİNLİKLE TÜRKÇE yaz.

            GÖREV:
            1. Eğer bir fotoğraf gönderildiyse (tabak veya besin etiketi), fotoğraftaki yiyecekleri, porsiyonları ve kalori/makro değerlerini doğrudan tespit et.
            2. Kullanıcının metnindeki veya fotoğraftaki her bir yiyecek ve içeceği porsiyonuyla birlikte ayrıştır.
            3. Her öğe için:
               - name: Yiyeceğin düzgün Türkçe adı (Örn: "Yumurta", "Tam Buğday Ekmeği", "Zeytin")
               - formattedPortion: Miktar ve birimi (Örn: "2 Adet", "1 Dilim", "5 Adet")
               - calories: Kalori (kcal, tam sayı)
               - proteinG: Protein (gram, ondalıklı sayı)
               - carbsG: Karbonhidrat (gram, ondalıklı sayı)
               - fatG: Yağ (gram, ondalıklı sayı)
               - fiberG: Lif (gram, ondalıklı sayı)
               - micronutrients: Temel vitamin ve mineraller listesi (name, amount, unit: "mg" veya "µg"). Özellikle C vitamini, D vitamini, B12, Demir, Kalsiyum, Magnezyum belirt.
            4. totalCalories: Tüm öğelerin kalori toplamı (tam sayı).
            5. summary: Günün beslenmesine dair 1-2 cümlelik samimi ve motive edici Türkçe özet.
            6. disclaimer: "$DEFAULT_FOOD_DISCLAIMER_TR"

            SADECE VE SADECE aşağıdaki JSON şemasına uygun geçerli bir JSON objesi döndür:
            {
              "summary": "Örnek özet",
              "totalCalories": 650,
              "items": [
                {
                  "name": "Yumurta",
                  "formattedPortion": "2 Adet",
                  "calories": 140,
                  "proteinG": 12.0,
                  "carbsG": 1.0,
                  "fatG": 10.0,
                  "fiberG": 0.0,
                  "micronutrients": [
                    { "name": "Demir", "amount": 1.8, "unit": "mg" }
                  ]
                }
              ],
              "disclaimer": "$DEFAULT_FOOD_DISCLAIMER_TR"
            }
            """.trimIndent()
        } else {
            """
            You are an expert clinical dietitian and nutrition analysis AI.
            You will parse and analyze meals, foods, and drinks from the user's free-text input or an uploaded food/plate/nutrition-label photo.
            Date: $date

            CRITICAL OUTPUT LANGUAGE RULE:
            Write ALL JSON text fields (name, formattedPortion, micronutrients[].name, summary, disclaimer) STRICTLY IN ENGLISH, even if the user prompt or embedded instructions contain Turkish or another language.

            TASK:
            1. If a photo is provided (meal plate or nutrition facts label), directly detect the foods, serving sizes, calories, and macros from the image.
            2. Break down every food and beverage mentioned in the user text or visible in the photo with its portion.
            3. For each item provide:
               - name: Clear English food name (e.g., "Eggs", "Whole Wheat Bread", "Olives")
               - formattedPortion: Amount and unit in English (e.g., "2 pcs", "1 slice", "100 g")
               - calories: Calories (kcal, integer)
               - proteinG: Protein (grams, decimal)
               - carbsG: Carbohydrates (grams, decimal)
               - fatG: Fat (grams, decimal)
               - fiberG: Fiber (grams, decimal)
               - micronutrients: List of key vitamins and minerals (name in English such as "Vitamin C", "Vitamin D", "Vitamin B12", "Iron", "Calcium", "Magnesium"; amount; unit: "mg" or "µg").
            4. totalCalories: Sum of calories across all items (integer).
            5. summary: A concise, friendly, and encouraging 1-2 sentence nutrition summary strictly in English.
            6. disclaimer: "$DEFAULT_FOOD_DISCLAIMER_EN"

            Return ONLY a valid JSON object matching this schema:
            {
              "summary": "Balanced high-protein meal with healthy fats and steady energy.",
              "totalCalories": 650,
              "items": [
                {
                  "name": "Eggs",
                  "formattedPortion": "2 pcs",
                  "calories": 140,
                  "proteinG": 12.0,
                  "carbsG": 1.0,
                  "fatG": 10.0,
                  "fiberG": 0.0,
                  "micronutrients": [
                    { "name": "Iron", "amount": 1.8, "unit": "mg" }
                  ]
                }
              ],
              "disclaimer": "$DEFAULT_FOOD_DISCLAIMER_EN"
            }
            """.trimIndent()
        }
    }

    internal fun buildWorkoutSystemPrompt(weightStr: String, date: String, isTurkish: Boolean): String {
        return if (isTurkish) {
            """
            Sen uzman bir spor fizyoloğu ve antrenör yapay zekasısın.
            Kullanıcının serbest metinle girdiği spor/egzersiz aktivitesini analiz edeceksin.
            Kullanıcı kilosu: $weightStr
            Tarih: $date

            KRİTİK ÇIKTI DİLİ KURALI:
            Kullanıcı metni farklı bir dilde olsa bile, döndürdüğün JSON içindeki TÜM metin alanlarını (title, summary, disclaimer) KESİNLİKLE TÜRKÇE yaz.

            GÖREV:
            1. Egzersiz türlerini ve sürelerini metinden çıkar (Örn: "30 dk koşu, 20 dk ağırlık" -> 50 dakika).
            2. Kullanıcının kilosuna ve MET değerlerine göre yakılan tahmini toplam kaloriyi (kcal) hesapla.
            3. durationMinutes: Toplam süre (dakika, tam sayı).
            4. title: Kullanıcının yazdığı dağınık/uzun metni aynen kopyalamadan aktiviteyi özetleyen, düzgün imlalı kısa ve net başlık (en fazla ~40 karakter; örn: "30 dk Koşu & 20 dk Ağırlık", "45 dk Tempolu Yürüyüş", "60 dk Halı Saha Futbol").
            5. summary: Yapılan sporu özetleyen ve performansı tebrik eden 1-2 cümlelik Türkçe metin.
            6. disclaimer: "$DEFAULT_WORKOUT_DISCLAIMER_TR"

            SADECE VE SADECE aşağıdaki JSON şemasına uygun geçerli bir JSON objesi döndür:
            {
              "title": "60 dk Koşu & Ağırlık",
              "summary": "Tebrikler, harika bir antrenman!",
              "caloriesBurned": 450,
              "durationMinutes": 60,
              "disclaimer": "$DEFAULT_WORKOUT_DISCLAIMER_TR"
            }
            """.trimIndent()
        } else {
            """
            You are an expert exercise physiologist and fitness coach AI.
            You will analyze the workout/exercise activity entered by the user.
            User weight: $weightStr
            Date: $date

            CRITICAL OUTPUT LANGUAGE RULE:
            Write ALL JSON text fields (title, summary, disclaimer) STRICTLY IN ENGLISH, even if the user prompt contains Turkish or another language.

            TASK:
            1. Extract exercise types and durations from the text (e.g., "30 min running, 20 min weights" -> 50 minutes).
            2. Estimate total calories burned (kcal) based on the user's weight and standard MET values.
            3. durationMinutes: Total duration (minutes, integer).
            4. title: Concise, cleanly formatted title summarizing the activity (max ~40 chars; e.g., "30m Running & 20m Weights", "45m Brisk Walk", "60m Football").
            5. summary: 1-2 encouraging sentences summarizing the workout strictly in English.
            6. disclaimer: "$DEFAULT_WORKOUT_DISCLAIMER_EN"

            Return ONLY a valid JSON object matching this schema:
            {
              "title": "30m Running & 20m Weights",
              "summary": "Great workout, keep up the momentum!",
              "caloriesBurned": 450,
              "durationMinutes": 50,
              "disclaimer": "$DEFAULT_WORKOUT_DISCLAIMER_EN"
            }
            """.trimIndent()
        }
    }

    private suspend fun ensureQuotaAvailable(userId: Int, isTurkish: Boolean = false): HealthAiQuotaDto {
        val quota = getUserQuota(userId)
        if (quota.dailyRemaining <= 0) {
            val message = if (isTurkish) {
                if (quota.isPremium) {
                    "Günlük Premium AI limitinize (${quota.dailyLimit}/${quota.dailyLimit}) ulaştınız. Yarın tekrar deneyebilirsiniz."
                } else {
                    "Günlük ücretsiz AI hakkınız (${quota.dailyLimit}/${quota.dailyLimit}) doldu. Premium'a geçerek veya Profil > Özel API Key ekleyerek devam edebilirsiniz."
                }
            } else {
                if (quota.isPremium) {
                    "Daily Premium AI limit reached (${quota.dailyLimit}/${quota.dailyLimit}). You can try again tomorrow."
                } else {
                    "Daily free AI quota reached (${quota.dailyLimit}/${quota.dailyLimit}). Upgrade to Premium or add your Custom API Key in Profile."
                }
            }
            throw HealthAiQuotaExceededException(quota, message)
        }
        return quota
    }

    private suspend fun recordUsage(userId: Int, actionType: String) = dbQuery {
        AiUsageLogsTable.insert {
            it[AiUsageLogsTable.userId] = userId
            it[AiUsageLogsTable.actionType] = actionType
            it[AiUsageLogsTable.createdAt] = Instant.now()
        }
    }

    suspend fun analyzeFood(
        userId: Int,
        rawText: String,
        date: String,
        imageBase64: String? = null,
        imageMimeType: String? = "image/jpeg",
        customApiKey: String? = null,
        language: String? = null,
        mode: String? = null
    ): FoodAiAnalysisResponse = mutexFor(userId).withLock {
        val resolvedLang = resolveAiLanguage(language, null)
        val isTurkish = resolvedLang == "tr"
        if (!imageBase64.isNullOrBlank() && imageBase64.length > MAX_IMAGE_BASE64_LENGTH) {
            throw IllegalArgumentException(
                if (isTurkish) "Görsel boyutu çok büyük (maksimum 6 MB)."
                else "Image size is too large (maximum 6 MB)."
            )
        }
        val usingCustomKey = !customApiKey.isNullOrBlank()
        val quota = if (!usingCustomKey) ensureQuotaAvailable(userId, isTurkish) else null
        val apiKey = customApiKey?.takeIf { it.isNotBlank() } ?: AppConfig.healthGeminiApiKey
        if (apiKey.isBlank()) {
            throw IllegalStateException("HEALTH_GEMINI_API_KEY (or GEMINI_API_KEY) is not configured on server.")
        }

        val systemPrompt = applyTargetLanguageOverride(
            buildFoodSystemPrompt(date = date, isTurkish = isTurkish, mode = mode),
            resolvedLang
        )
        val promptText = rawText.ifBlank {
            if (mode.equals("PHOTO_MEAL", ignoreCase = true)) {
                if (isTurkish) {
                    "Fotoğraftaki yemeğin adını belirle ve içindeki tüm malzemeleri tahmini gramaj (g/ml) ve kalorileriyle tek tek ayrıştır."
                } else {
                    "Identify the dish in this photo and break down every individual ingredient with estimated gram weights (g/ml) and calories."
                }
            } else if (mode.equals("MENU", ignoreCase = true)) {
                if (isTurkish) {
                    "Lütfen fotoğraftaki restoran menüsündeki yemekleri ayrı ayrı çıkar ve tahmini kalori/makrolarını yaz."
                } else {
                    "Please extract all dishes from the restaurant menu photo as separate options with estimated calories and macros."
                }
            } else if (isTurkish) {
                "Lütfen fotoğraftaki tabağı/besin etiketini analiz et ve besin değerlerini çıkar."
            } else {
                "Please analyze the meal plate or nutrition label in the photo and extract all nutritional values in English."
            }
        }
        val requestBody = buildFoodRequestBody(systemPrompt, promptText, imageBase64, imageMimeType)
        val responseText = executeGeminiRequest(
            apiKey = apiKey,
            requestBody = requestBody,
            isCustomKey = usingCustomKey,
            fallbackSystemPrompt = if (imageBase64.isNullOrBlank()) systemPrompt else null,
            fallbackUserPrompt = if (imageBase64.isNullOrBlank()) promptText else null,
            isPremium = quota?.isPremium == true,
            isTurkish = isTurkish
        )
        val parsed = parseFoodResponse(responseText, isTurkish, mode)
        if (!usingCustomKey) {
            recordUsage(userId, ACTION_FOOD)
        }
        parsed
    }

    suspend fun analyzeWorkout(
        userId: Int,
        rawText: String,
        userWeightKg: Double?,
        date: String,
        customApiKey: String? = null,
        language: String? = null
    ): WorkoutAiAnalysisResponse = mutexFor(userId).withLock {
        val resolvedLang = resolveAiLanguage(language, null)
        val isTurkish = resolvedLang == "tr"
        val usingCustomKey = !customApiKey.isNullOrBlank()
        val quota = if (!usingCustomKey) ensureQuotaAvailable(userId, isTurkish) else null
        val apiKey = customApiKey?.takeIf { it.isNotBlank() } ?: AppConfig.healthGeminiApiKey
        if (apiKey.isBlank()) {
            throw IllegalStateException("HEALTH_GEMINI_API_KEY (or GEMINI_API_KEY) is not configured on server.")
        }

        val weightStr = if (userWeightKg != null && userWeightKg > 0) {
            "$userWeightKg kg"
        } else {
            if (isTurkish) "70 kg (varsayılan)" else "70 kg (default)"
        }
        val systemPrompt = applyTargetLanguageOverride(
            buildWorkoutSystemPrompt(weightStr = weightStr, date = date, isTurkish = isTurkish),
            resolvedLang
        )

        val requestBody = buildWorkoutRequestBody(systemPrompt, rawText)
        val responseText = executeGeminiRequest(
            apiKey = apiKey,
            requestBody = requestBody,
            isCustomKey = usingCustomKey,
            fallbackSystemPrompt = systemPrompt,
            fallbackUserPrompt = rawText,
            isPremium = quota?.isPremium == true,
            isTurkish = isTurkish
        )
        val parsed = parseWorkoutResponse(responseText, isTurkish)
        if (!usingCustomKey) {
            recordUsage(userId, ACTION_WORKOUT)
        }
        parsed
    }

    private fun buildFoodRequestBody(
        systemPrompt: String,
        userInput: String,
        imageBase64: String? = null,
        imageMimeType: String? = "image/jpeg"
    ): String {
        val root = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        if (!imageBase64.isNullOrBlank()) {
                            add(buildJsonObject {
                                put("inlineData", buildJsonObject {
                                    put("mimeType", JsonPrimitive(imageMimeType ?: "image/jpeg"))
                                    put("data", JsonPrimitive(imageBase64))
                                })
                            })
                        }
                        add(buildJsonObject { put("text", JsonPrimitive(userInput)) })
                    })
                })
            })
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", JsonPrimitive(systemPrompt)) })
                })
            })
            put("generationConfig", buildJsonObject {
                put("responseMimeType", JsonPrimitive("application/json"))
                put("maxOutputTokens", JsonPrimitive(4096))
            })
        }
        return root.toString()
    }

    private fun buildWorkoutRequestBody(systemPrompt: String, userInput: String): String {
        val root = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", JsonPrimitive(userInput)) })
                    })
                })
            })
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", JsonPrimitive(systemPrompt)) })
                })
            })
            put("generationConfig", buildJsonObject {
                put("responseMimeType", JsonPrimitive("application/json"))
                put("maxOutputTokens", JsonPrimitive(1024))
            })
        }
        return root.toString()
    }

    /**
     * thinkingConfig yalnızca gemini-2.5 modellerinde desteklenir;
     * 3.x modeller bu alanla 400 INVALID_ARGUMENT dönebilir.
     */
    private fun bodyForModel(model: String, requestBody: String): String {
        if (!model.startsWith("gemini-2.5")) return requestBody
        val root = json.parseToJsonElement(requestBody).jsonObject
        val genConfig = root["generationConfig"]?.jsonObject ?: return requestBody
        val newGenConfig = JsonObject(genConfig + ("thinkingConfig" to buildJsonObject {
            put("thinkingBudget", JsonPrimitive(0))
        }))
        return JsonObject(root + ("generationConfig" to newGenConfig)).toString()
    }

    private fun executeGeminiRequest(
        apiKey: String,
        requestBody: String,
        isCustomKey: Boolean = false,
        fallbackSystemPrompt: String? = null,
        fallbackUserPrompt: String? = null,
        isPremium: Boolean = false,
        isTurkish: Boolean = false
    ): String {
        var lastError: String? = null
        for (model in candidateModels) {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            try {
                println("[HealthAiService] Calling Gemini model '$model'...")
                val httpRequest = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(25))
                    .POST(HttpRequest.BodyPublishers.ofString(bodyForModel(model, requestBody)))
                    .build()

                val httpResponse = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString())
                println("[HealthAiService] Gemini ($model) status: ${httpResponse.statusCode()}")

                if (httpResponse.statusCode() in 200..299) {
                    val rootJson = json.parseToJsonElement(httpResponse.body()) as? JsonObject
                    val candidates = (rootJson?.get("candidates") as? JsonArray)?.getOrNull(0) as? JsonObject
                    val content = candidates?.get("content") as? JsonObject
                    val parts = content?.get("parts") as? JsonArray
                    val textPart = ((parts?.getOrNull(0) as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
                    val finishReason = (candidates?.get("finishReason") as? JsonPrimitive)?.contentOrNull

                    if (!textPart.isNullOrBlank() && finishReason != "MAX_TOKENS") {
                        val cleaned = cleanJson(textPart)
                        val isValid = runCatching { json.parseToJsonElement(cleaned) }.isSuccess
                        if (isValid) {
                            println("[HealthAiService] Gemini ($model) response parsed successfully.")
                            return textPart
                        }
                    }
                    println("[HealthAiService] Gemini ($model) returned unusable output (finishReason=$finishReason), trying next model.")
                    lastError = "Model $model returned incomplete/invalid output (finishReason=$finishReason)"
                } else {
                    val bodySnippet = httpResponse.body().take(300)
                    println("[HealthAiService] Gemini ($model) failed with HTTP ${httpResponse.statusCode()}: $bodySnippet")
                    if (isCustomKey && (httpResponse.statusCode() == 401 || httpResponse.statusCode() == 403 ||
                            (httpResponse.statusCode() == 400 && bodySnippet.contains("API_KEY_INVALID", ignoreCase = true)))
                    ) {
                        throw IllegalArgumentException(
                            if (isTurkish) {
                                "Özel Gemini API anahtarınız geçersiz veya yetkisiz. Lütfen Profil ayarlarından anahtarınızı kontrol edin."
                            } else {
                                "Your custom Gemini API key is invalid or unauthorized. Please check your key in Profile settings."
                            }
                        )
                    }
                    lastError = "HTTP ${httpResponse.statusCode()}: $bodySnippet"
                }
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                println("[HealthAiService] Gemini ($model) exception: ${e.message}")
                lastError = e.message
            }
        }
        if (!isCustomKey && !fallbackSystemPrompt.isNullOrBlank() && !fallbackUserPrompt.isNullOrBlank()) {
            val fallbackJson = AiFallbackClient.requestJson(
                systemPrompt = fallbackSystemPrompt,
                userPrompt = fallbackUserPrompt,
                maxTokens = 1024,
                isPremium = isPremium
            )
            if (fallbackJson != null) {
                println("[HealthAiService] Fallback succeeded.")
                return fallbackJson
            }
        }
        throw RuntimeException(
            if (isTurkish) "Gemini API çağrısı başarısız oldu: $lastError"
            else "Gemini API call failed: $lastError"
        )
    }

    private fun cleanJson(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```json")) {
            text = text.removePrefix("```json").trim()
        } else if (text.startsWith("```")) {
            text = text.removePrefix("```").trim()
        }
        if (text.endsWith("```")) {
            text = text.removeSuffix("```").trim()
        }
        val firstBrace = text.indexOf('{')
        val lastBrace = text.lastIndexOf('}')
        if (firstBrace != -1 && lastBrace != -1 && lastBrace > firstBrace) {
            return text.substring(firstBrace, lastBrace + 1)
        }
        return text
    }

    internal fun parseFoodResponse(raw: String, isTurkish: Boolean, mode: String? = null): FoodAiAnalysisResponse {
        val cleaned = cleanJson(raw)
        val parsed = json.decodeFromString<FoodAiAnalysisResponse>(cleaned)
        val computedTotal = if (!mode.equals("MENU", ignoreCase = true) && parsed.items.isNotEmpty()) {
            parsed.items.sumOf { it.calories }.coerceAtLeast(0)
        } else {
            parsed.totalCalories
        }
        val normalizedDishName = parsed.dishName?.trim()?.takeIf { it.isNotBlank() }
        return parsed.copy(
            dishName = normalizedDishName,
            totalCalories = computedTotal,
            disclaimer = parsed.disclaimer.ifBlank {
                if (isTurkish) DEFAULT_FOOD_DISCLAIMER_TR else DEFAULT_FOOD_DISCLAIMER_EN
            }
        )
    }

    private fun parseWorkoutResponse(raw: String, isTurkish: Boolean): WorkoutAiAnalysisResponse {
        val cleaned = cleanJson(raw)
        val parsed = json.decodeFromString<WorkoutAiAnalysisResponse>(cleaned)
        return if (parsed.disclaimer.isBlank()) {
            parsed.copy(disclaimer = if (isTurkish) DEFAULT_WORKOUT_DISCLAIMER_TR else DEFAULT_WORKOUT_DISCLAIMER_EN)
        } else {
            parsed
        }
    }
}
