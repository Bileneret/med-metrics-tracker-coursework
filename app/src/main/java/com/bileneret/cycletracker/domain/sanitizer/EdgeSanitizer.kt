package com.bileneret.cycletracker.domain.sanitizer

import com.bileneret.cycletracker.data.SharingPolicy
import java.util.Locale

/**
 * Доменний контракт добової нотатки для Zero-Knowledge санітизації на межі клієнта.
 * Усуває циклічну залежність шару domain від Room-сутності data.local.DailyDocumentEntity.
 */
interface SanitizableDailyRecord {
    val symptoms: List<String>
    val quickSymptoms: List<String>
    val moodLevel: Int
    val energyLevel: String
    val moods: List<String>
}

object EdgeSanitizer {

    /** Канонічні ZK-категорії. Список використовується і для маскування, і для ідемпотентності. */
    private val MASKED_CATEGORIES = setOf(
        "PAIN",
        "HEAD_SENSITIVITY",
        "FATIGUE",
        "MALAISE",
        "EMOTIONAL_SENSITIVITY",
        "PHYSICAL_DISCOMFORT",
        "SKIN_CHANGES",
        "SLEEP_DISTURBANCE",
        "PHYSICAL_MALAISE",
        "GENERAL_MALAISE"
    )

    /**
     * Синтез вектора самопочуття для партнера.
     *
     * @param policy політика приватності дівчини. Якщо передана, приховані категорії
     * примусово переводяться в нейтральні значення (SAN-01 / B5-P1-01):
     * без згоди на біль/симптоми — [DiscomfortLevel.NONE] і hasPhysicalDistress=false,
     * без shareEnergy — [EnergyLevel.NORMAL], без shareMood — [EmotionalTone.CALM].
     */
    fun synthesize(
        todayDoc: SanitizableDailyRecord?,
        yesterdayDoc: SanitizableDailyRecord?,
        policy: SharingPolicy? = null
    ): DailyWellbeingVector {
        val canSharePain = policy == null || policy.sharePain || policy.shareSymptoms
        val canShareEnergy = policy == null || policy.shareEnergy
        val canShareMood = policy == null || policy.shareMood

        val discomfort = if (canSharePain) computeDiscomfort(todayDoc) else DiscomfortLevel.NONE
        val energy = if (canShareEnergy) computeEnergy(todayDoc) else EnergyLevel.NORMAL
        val emotionalTone = if (canShareMood) computeEmotion(todayDoc) else EmotionalTone.CALM

        val hasPhysicalDistress = canSharePain &&
            (discomfort == DiscomfortLevel.SEVERE || (todayDoc?.moodLevel ?: 0) >= 5)
        val isConsecutive = isDifficultDay(todayDoc, policy) && isDifficultDay(yesterdayDoc, policy)

        return DailyWellbeingVector(
            discomfort = discomfort,
            energy = energy,
            emotionalTone = emotionalTone,
            hasPhysicalDistress = hasPhysicalDistress,
            isConsecutiveDifficultDay = isConsecutive
        )
    }

    internal fun computeDiscomfort(doc: SanitizableDailyRecord?): DiscomfortLevel {
        if (doc == null) return DiscomfortLevel.NONE
        val symptoms = (doc.symptoms + doc.quickSymptoms).map { it.lowercase(Locale.ROOT) }

        val hasSeverePain = doc.moodLevel >= 5 || symptoms.any {
            it.contains("біль") || it.contains("бол") || it.contains("спазм") ||
                it.contains("мігрень") || it.contains("severe") || it.contains("pain")
        }
        if (hasSeverePain) return DiscomfortLevel.SEVERE

        // FIX-3: замість symptoms.isNotEmpty() — точкова перевірка за семантично
        // значущими ZK-категоріями. Нейтральні fallback-категорії ("GENERAL_MALAISE",
        // "SLEEP_DISTURBANCE", "SKIN_CHANGES") не викликають MILD за нормального moodLevel.
        val discomfortKeywords = listOf(
            "pain",              // категорія болю
            "біль", "бол",       // біль, болючий
            "head_sensitivity",  // чутливість голови
            "голов",             // головний біль
            "fatigue",           // втома
            "втом", "утом", "слаб",
            "malaise", "нудот",
            "emotional_sensitivity", "тривог", "сум"
        )
        // "GENERAL_MALAISE" — нейтральний ZK fallback, не повинен тригерити MILD без moodLevel
        val hasSymptomaticDiscomfort = symptoms.any { s ->
            s != "general_malaise" && discomfortKeywords.any { kw -> s.contains(kw) }
        }
        val hasMildPain = doc.moodLevel in 3..4 || hasSymptomaticDiscomfort
        if (hasMildPain) return DiscomfortLevel.MILD

        return DiscomfortLevel.NONE
    }

    internal fun computeEnergy(doc: SanitizableDailyRecord?): EnergyLevel {
        val level = doc?.energyLevel?.uppercase(Locale.ROOT) ?: return EnergyLevel.NORMAL
        return when {
            level in listOf("CROSSED", "EMPTY", "LOW") -> EnergyLevel.LOW
            level in listOf("LIGHTNING", "FULL", "HIGH") -> EnergyLevel.HIGH
            else -> EnergyLevel.NORMAL
        }
    }

    internal fun computeEmotion(doc: SanitizableDailyRecord?): EmotionalTone {
        val moods = doc?.moods.orEmpty().map { it.lowercase(Locale.ROOT) }
        return when {
            moods.any { it in listOf("angry", "irritated", "furious", "роздрат", "зліст", "гнів") } -> EmotionalTone.IRRITABLE
            moods.any { it in listOf("sad", "anxious", "sensitive", "сум", "тривог", "плаксив") } -> EmotionalTone.SENSITIVE
            else -> EmotionalTone.CALM
        }
    }

    internal fun isDifficultDay(doc: SanitizableDailyRecord?, policy: SharingPolicy? = null): Boolean {
        if (doc == null) return false
        val canSharePain = policy == null || policy.sharePain || policy.shareSymptoms
        val discomfort = if (canSharePain) computeDiscomfort(doc) else DiscomfortLevel.NONE
        val energy = if (policy == null || policy.shareEnergy) computeEnergy(doc) else EnergyLevel.NORMAL
        val emotion = if (policy == null || policy.shareMood) computeEmotion(doc) else EmotionalTone.CALM
        return discomfort >= DiscomfortLevel.MILD || energy == EnergyLevel.LOW || emotion != EmotionalTone.CALM
    }

    /**
     * ZK-маскування симптомів: конвертує конкретні медичні рядки користувача
     * в узагальнені категорії для відображення на боці партнера.
     *
     * Ідемпотентна: уже замаскована категорія повертається як є й не згортається
     * в "GENERAL_MALAISE" під час повторного прогону (SAN-01 / B5-P1-06).
     *
     * Принцип fail-safe: за будь-якого збігу — "GENERAL_MALAISE".
     * Партнер ніколи не повинен бачити дослівні записи користувача.
     */
    fun maskSymptomsToCategories(rawSymptoms: List<String>): List<String> {
        if (rawSymptoms.isEmpty()) return emptyList()

        return rawSymptoms.map { symptom ->
            val trimmed = symptom.trim()
            val lower = trimmed.lowercase(Locale.ROOT)
            when {
                // Уже канонічна категорія — не перекласифікуємо повторно.
                MASKED_CATEGORIES.any { it.equals(trimmed, ignoreCase = true) } ->
                    MASKED_CATEGORIES.first { it.equals(trimmed, ignoreCase = true) }
                // Голова — перевіряємо ДО болю, бо "headache" містить "ache"
                lower.containsAny("мігрен", "голов", "headache", "head") ->
                    "HEAD_SENSITIVITY"
                // Біль / дискомфорт
                lower.containsAny("біль", "бол", "спазм", "pain", "ache", "cramp") ->
                    "PAIN"
                // Втома
                lower.containsAny("втом", "утом", "слаб", "fatigue", "tired") ->
                    "FATIGUE"
                // Шлунково-кишковий
                lower.containsAny("нудот", "блюван", "nausea", "vomit", "печі") ->
                    "MALAISE"
                // Емоційний
                lower.containsAny("настр", "тривог", "сум", "плач", "mood", "anxi", "депрес") ->
                    "EMOTIONAL_SENSITIVITY"
                // Здуття / живіт
                lower.containsAny("здут", "живіт", "bloat", "gastro") ->
                    "PHYSICAL_DISCOMFORT"
                // Шкіра
                lower.containsAny("прищ", "акне", "шкір", "acne", "skin") ->
                    "SKIN_CHANGES"
                // Сон
                lower.containsAny("сон", "безсонн", "сплю", "sleep", "insomn") ->
                    "SLEEP_DISTURBANCE"
                // Температура
                lower.containsAny("температур", "жар", "fever", "озноб") ->
                    "PHYSICAL_MALAISE"
                // Fallback — ZK fail-safe
                else -> "GENERAL_MALAISE"
            }
        }.distinct() // Дедуплікувати категорії — кілька болів → один "PAIN"
    }

    private fun String.containsAny(vararg keywords: String): Boolean =
        keywords.any { this.contains(it) }
}
