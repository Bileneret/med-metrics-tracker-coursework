package com.bileneret.cycletracker.data

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import kotlinx.serialization.Serializable
import com.bileneret.cycletracker.domain.sanitizer.EdgeSanitizer

/**
 * Основний документ дня циклу (DailyDocument).
 * Зберігається у Firestore за шляхом: couples/{pairId}/daily/{date}
 * де ID документа — дата у форматі ISO "yyyy-MM-dd".
 */
@Keep
@IgnoreExtraProperties
data class DailyDocument(
    @get:PropertyName("date")
    @set:PropertyName("date")
    var date: String = "",

    // Прапорець менструації
    @get:PropertyName("isPeriodDay")
    @set:PropertyName("isPeriodDay")
    var isPeriodDay: Boolean = false,

    // Інтенсивність виділень: "SPOTTING", "LIGHT", "MEDIUM", "HEAVY"
    @get:PropertyName("flowIntensity")
    @set:PropertyName("flowIntensity")
    var flowIntensity: String = "",

    // Цервікальний слиз: "DRY", "STICKY", "CREAMY", "EGG_WHITE", "WATERY"
    @get:PropertyName("cervicalMucus")
    @set:PropertyName("cervicalMucus")
    var cervicalMucus: String = "",

    // Базальна температура тіла (наприклад, 36.6)
    @get:PropertyName("bbt")
    @set:PropertyName("bbt")
    var bbt: Double? = null,

    // Прапорець нетипових умов вимірювання БТТ (нічна зміна, алкоголь, недосип тощо)
    @get:PropertyName("isDisturbedTemp")
    @set:PropertyName("isDisturbedTemp")
    var isDisturbedTemp: Boolean = false,

    // Результат тесту на овуляцію: "+", "-", або null
    @get:PropertyName("ovulationTestResult")
    @set:PropertyName("ovulationTestResult")
    var ovulationTestResult: String? = null,

    // Інтеграція з Health Connect: кроки
    @get:PropertyName("stepsCount")
    @set:PropertyName("stepsCount")
    var stepsCount: Long? = null,

    // Інтеграція з Health Connect: тривалість сну в хвилинах
    @get:PropertyName("sleepMinutes")
    @set:PropertyName("sleepMinutes")
    var sleepMinutes: Long? = null,

    // Теги симптомів ПМС: "Тягнучий біль", "Спазми", "Біль у грудях", "Мігрень", "Здуття", "Набряки"
    @get:PropertyName("symptoms")
    @set:PropertyName("symptoms")
    var symptoms: List<String> = emptyList(),

    // Фактори зсуву циклу: "Безсоння", "Нічна зміна", "Сильний стрес", "Хвороба"
    @get:PropertyName("shiftFactors")
    @set:PropertyName("shiftFactors")
    var shiftFactors: List<String> = emptyList(),

    // Швидкі нотатки: настрій (індекс 0..5, -1 якщо не вибрано)
    @get:PropertyName("moodLevel")
    @set:PropertyName("moodLevel")
    var moodLevel: Int = -1,

    // Список назв настроїв дня (наприклад: "Перепади настрою", "Паніка", "Спокій")
    @get:PropertyName("moods")
    @set:PropertyName("moods")
    var moods: List<String> = emptyList(),

    // Вага тіла в кілограмах (наприклад: 55.0)
    @get:PropertyName("weightKg")
    @set:PropertyName("weightKg")
    var weightKg: Double? = null,

    // Швидкі нотатки: енергія ("LIGHTNING", "FULL", "HALF", "EMPTY", "CROSSED", "" якщо не вибрано)
    @get:PropertyName("energyLevel")
    @set:PropertyName("energyLevel")
    var energyLevel: String = "",

    // Швидкі нотатки: SOS-симптом (для зворотної сумісності)
    @get:PropertyName("sosSymptom")
    @set:PropertyName("sosSymptom")
    var sosSymptom: String = "",

    // Швидкі нотатки: список активних симптомів дня (множинний вибір)
    @get:PropertyName("quickSymptoms")
    @set:PropertyName("quickSymptoms")
    var quickSymptoms: List<String> = emptyList(),

    // Детальний лог: інтимна близькість ("PROTECTED", "UNPROTECTED", або "" якщо не було / не вказано)
    @get:PropertyName("sexType")
    @set:PropertyName("sexType")
    var sexType: String = "",

    // Детальний лог: відчуття й контекст інтимної близькості (суворо приватне поле)
    @get:PropertyName("intimacyTags")
    @set:PropertyName("intimacyTags")
    var intimacyTags: List<String> = emptyList(),

    // Швидкі події-теги: "Хочу їсти 🍕", "Втомилася 🥱", "Сумую 🥺" і кастомні
    @get:PropertyName("quickEventsTags")
    @set:PropertyName("quickEventsTags")
    var quickEventsTags: List<String> = emptyList(),

    // Добові агреговані лічильники
    @get:PropertyName("totalWater")
    @set:PropertyName("totalWater")
    var totalWater: Int = 0,

    @get:PropertyName("totalCoffee")
    @set:PropertyName("totalCoffee")
    var totalCoffee: Int = 0,

    @get:PropertyName("totalPills")
    @set:PropertyName("totalPills")
    var totalPills: Int = 0,

    @get:PropertyName("pillsSummary")
    @set:PropertyName("pillsSummary")
    var pillsSummary: List<String> = emptyList(),

    // Текстові нотатки
    @get:PropertyName("notes")
    @set:PropertyName("notes")
    var notes: String = "",

    // Час останніх відміток у лічильниках (формат "HH:mm")
    @get:PropertyName("lastWaterTime")
    @set:PropertyName("lastWaterTime")
    var lastWaterTime: String = "",

    @get:PropertyName("lastCoffeeTime")
    @set:PropertyName("lastCoffeeTime")
    var lastCoffeeTime: String = "",

    @get:PropertyName("lastPillTime")
    @set:PropertyName("lastPillTime")
    var lastPillTime: String = "",

    @get:PropertyName("lastPillName")
    @set:PropertyName("lastPillName")
    var lastPillName: String = "",

    // Історія збережень за день (кожне збереження — окремий блок)
    @get:PropertyName("historyEntries")
    @set:PropertyName("historyEntries")
    var historyEntries: List<DayHistoryEntry> = emptyList(),

    @get:PropertyName("updatedAt")
    @set:PropertyName("updatedAt")
    var updatedAt: Long = System.currentTimeMillis()
)

/**
 * Блок окремого збереження дня в Історії.
 */
@Keep
@Serializable
@IgnoreExtraProperties
data class DayHistoryEntry(
    var timestamp: Long = System.currentTimeMillis(),
    var formattedTime: String = "", // наприклад, "4 вересня, 17:52"
    var isPeriodDay: Boolean = false,
    var moodLevel: Int = -1,
    var energyLevel: String = "",
    var quickSymptoms: List<String> = emptyList(),
    var quickEventsTags: List<String> = emptyList(),
    var totalWater: Int = 0,
    var lastWaterTime: String = "",
    var totalCoffee: Int = 0,
    var lastCoffeeTime: String = "",
    var totalPills: Int = 0,
    var lastPillTime: String = "",
    var lastPillName: String = "",
    var notes: String = ""
)

/**
 * Ім'я маркера приймання активної таблетки КОК у [DailyDocument.pillsSummary].
 * Відокремлює контрацептив від звичайних ліків без зміни схеми Room v6.
 */
const val COC_ACTIVE_PILL_NAME = "COC"

/** Ім'я маркера приймання плацебо-таблетки КОК. */
const val COC_PLACEBO_PILL_NAME = "PLACEBO"

/** Усі варіанти КОК-маркерів. */
private val COC_PILL_MARKERS = setOf("COC", "PLACEBO")

/** Замаскована назва будь-якого лікарського засобу, крім КОК-маркерів. */
const val MASKED_PILL_NAME = "MEDICATION"

/** Голова запису лікарського засобу: "COC|21:30" → "COC". */
private fun String.pillHead(): String = substringBefore("|").substringBefore(":").trim()

/**
 * Чи прийнято КОК/плацебо-таблетку цього дня.
 * Джерело правди — маркер у [DailyDocument.pillsSummary] або [DailyDocument.lastPillName].
 */
val DailyDocument.isCocPillTaken: Boolean
    get() = lastPillName.trim() in COC_PILL_MARKERS ||
        pillsSummary.any { raw -> raw.pillHead() in COC_PILL_MARKERS }

/**
 * Час приймання КОК ("HH:mm"), якщо він зафіксований у маркері виду "COC|21:30",
 * інакше — [DailyDocument.lastPillTime] за умови, що остання таблетка була КОК.
 */
val DailyDocument.cocTakenTime: String
    get() {
        val tagged = pillsSummary.firstOrNull { raw ->
            raw.pillHead() in COC_PILL_MARKERS && (raw.contains("|") || raw.contains(":"))
        }
        if (tagged != null) {
            val timePart = if (tagged.contains("|")) tagged.substringAfter("|") else tagged.substringAfter(":")
            if (timePart.isNotBlank()) return timePart.trim()
        }
        return if (lastPillName.trim() in COC_PILL_MARKERS) lastPillTime else ""
    }

/**
 * Позначає приймання КОК-таблетки (активної або плацебо), не стираючи інші ліки дня.
 *
 * @param taken true — таблетку прийнято, false — відмітку знімають.
 * @param isPlacebo true для плацебо-таблетки схеми.
 * @param timeStr час приймання "HH:mm".
 */
fun DailyDocument.withCocPillTaken(taken: Boolean, isPlacebo: Boolean, timeStr: String): DailyDocument {
    val marker = if (isPlacebo) COC_PLACEBO_PILL_NAME else COC_ACTIVE_PILL_NAME
    val otherPills = pillsSummary.filterNot { it.pillHead() in COC_PILL_MARKERS }

    return if (taken) {
        val summary = (otherPills + marker).distinct()
        copy(
            pillsSummary = summary,
            lastPillName = marker,
            lastPillTime = timeStr,
            // КОК завжди вважається прийнятими ліками, навіть якщо лічильник був порожній.
            totalPills = maxOf(totalPills, summary.size, 1)
        )
    } else {
        if (otherPills.isEmpty()) {
            copy(pillsSummary = emptyList(), totalPills = 0, lastPillName = "", lastPillTime = "")
        } else {
            copy(
                pillsSummary = otherPills,
                totalPills = otherPills.size,
                lastPillName = otherPills.last()
            )
        }
    }
}

/**
 * Повна серіалізація з усіма приватними полями.
 * ЛИШЕ для локального backup/export на пристрої користувачки.
 * ЗАБОРОНЕНО використовувати для відправлення у Firestore або партнеру.
 */
fun DailyDocument.serializeFullJson(): String {
    val obj = org.json.JSONObject()
    obj.put("date", date)
    obj.put("isPeriodDay", isPeriodDay)
    obj.put("flowIntensity", flowIntensity)
    obj.put("cervicalMucus", cervicalMucus)
    bbt?.let { obj.put("bbt", it) }
    obj.put("isDisturbedTemp", isDisturbedTemp)
    ovulationTestResult?.let { obj.put("ovulationTestResult", it) }
    stepsCount?.let { obj.put("stepsCount", it) }
    sleepMinutes?.let { obj.put("sleepMinutes", it) }
    obj.put("symptoms", org.json.JSONArray(symptoms))
    obj.put("shiftFactors", org.json.JSONArray(shiftFactors))
    obj.put("moodLevel", moodLevel)
    obj.put("moods", org.json.JSONArray(moods))
    weightKg?.let { obj.put("weightKg", it) }
    obj.put("energyLevel", energyLevel)
    obj.put("sosSymptom", sosSymptom)
    obj.put("quickSymptoms", org.json.JSONArray(quickSymptoms))
    obj.put("sexType", sexType)
    obj.put("intimacyTags", org.json.JSONArray(intimacyTags))
    obj.put("quickEventsTags", org.json.JSONArray(quickEventsTags))
    obj.put("totalWater", totalWater)
    obj.put("totalCoffee", totalCoffee)
    obj.put("totalPills", totalPills)
    obj.put("pillsSummary", org.json.JSONArray(pillsSummary))
    obj.put("notes", notes)
    obj.put("lastWaterTime", lastWaterTime)
    obj.put("lastCoffeeTime", lastCoffeeTime)
    obj.put("lastPillTime", lastPillTime)
    obj.put("lastPillName", lastPillName)
    val historyArr = org.json.JSONArray()
    for (entry in historyEntries) {
        val hObj = org.json.JSONObject()
        hObj.put("timestamp", entry.timestamp)
        hObj.put("formattedTime", entry.formattedTime)
        hObj.put("isPeriodDay", entry.isPeriodDay)
        hObj.put("moodLevel", entry.moodLevel)
        hObj.put("energyLevel", entry.energyLevel)
        hObj.put("quickSymptoms", org.json.JSONArray(entry.quickSymptoms))
        hObj.put("quickEventsTags", org.json.JSONArray(entry.quickEventsTags))
        hObj.put("totalWater", entry.totalWater)
        hObj.put("lastWaterTime", entry.lastWaterTime)
        hObj.put("totalCoffee", entry.totalCoffee)
        hObj.put("lastCoffeeTime", entry.lastCoffeeTime)
        hObj.put("totalPills", entry.totalPills)
        hObj.put("lastPillTime", entry.lastPillTime)
        hObj.put("lastPillName", entry.lastPillName)
        hObj.put("notes", entry.notes)
        historyArr.put(hObj)
    }
    obj.put("historyEntries", historyArr)
    obj.put("updatedAt", updatedAt)
    return obj.toString()
}

/**
 * ZK-безпечна серіалізація для синхронізації з Firestore і відправлення партнеру.
 * Автоматично фільтрує приватні поля згідно з [policy].
 * ZK-контракт вбудований в API — неможливо випадково обійти.
 *
 * @param policy Політика приватності користувачки (визначає, що дозволено шарити).
 */
fun DailyDocument.serializeSharedJson(policy: SharingPolicy): String {
    val obj = org.json.JSONObject()
    obj.put("date", date)

    // POLICY-01: фаза й кровотеча передаються лише за явного sharePhase.
    obj.put("isPeriodDay", if (policy.sharePhase) isPeriodDay else false)
    obj.put("flowIntensity", if (policy.sharePhase) flowIntensity else "")

    // ZK: приватні поля ЗАВЖДИ порожні в shared-версії
    obj.put("cervicalMucus", "")
    obj.put("sexType", "")
    obj.put("intimacyTags", org.json.JSONArray())
    obj.put("notes", "")
    obj.put("sosSymptom", "")

    // BBT передається лише за окремої згоди shareBbt.
    // A7: під час відкликання згоди (або відсутності значення) поле зобов'язане ЯВНО піти як null,
    // інакше старе значення залишиться у Firestore після docRef.update(payload):
    // firestore.rules дозволяє null для bbt і sleepMinutes.
    if (policy.shareBbt) {
        obj.put("bbt", bbt ?: org.json.JSONObject.NULL)
    } else {
        obj.put("bbt", org.json.JSONObject.NULL)
    }
    // POLICY-01: вага, кроки, тест на овуляцію, перешкода БТТ і фактори зсуву
    // не передаються партнеру за жодної політики (немає окремої згоди).
    if (policy.shareSleep) {
        obj.put("sleepMinutes", sleepMinutes ?: org.json.JSONObject.NULL)
    } else {
        obj.put("sleepMinutes", org.json.JSONObject.NULL)
    }

    // Симптоми — лише якщо policy дозволяє, і лише через ZK-маскування
    if (policy.shareSymptoms) {
        obj.put("symptoms", org.json.JSONArray(EdgeSanitizer.maskSymptomsToCategories(symptoms)))
        obj.put("quickSymptoms", org.json.JSONArray(EdgeSanitizer.maskSymptomsToCategories(quickSymptoms)))
    } else {
        obj.put("symptoms", org.json.JSONArray())
        obj.put("quickSymptoms", org.json.JSONArray())
    }

    // POLICY-01: настрій — строго за shareMood (без || sharePain).
    obj.put("moodLevel", if (policy.shareMood) moodLevel else -1)
    obj.put("moods", org.json.JSONArray(if (policy.shareMood) moods else emptyList<String>()))
    obj.put("energyLevel", if (policy.shareEnergy) energyLevel else "")
    // ZK FIX-2: quickEventsTags маскуються так само, як symptoms і quickSymptoms.
    // Кастомні теги подій (користувацькі рядки) не потрапляють партнеру дослівно.
    obj.put(
        "quickEventsTags",
        org.json.JSONArray(
            if (policy.shareSymptoms) EdgeSanitizer.maskSymptomsToCategories(quickEventsTags)
            else emptyList<String>()
        )
    )
    // B5-P2-06: вода/кава належать до звичок і гейтяться окремим shareHabits.
    obj.put("totalWater", if (policy.shareHabits) totalWater else 0)
    obj.put("totalCoffee", if (policy.shareHabits) totalCoffee else 0)

    // Ліки маскуються (назви приховано) строго за дозволу політики.
    // КОК/плацебо зберігаються як є: екран партнера зобов'язаний знати статус контрацепції.
    val canSharePills = policy.sharePills
    obj.put("totalPills", if (canSharePills) totalPills else 0)
    obj.put("pillsSummary", org.json.JSONArray(if (canSharePills) pillsSummary.map { maskPillName(it) } else emptyList<String>()))
    obj.put("lastWaterTime", if (policy.shareHabits) lastWaterTime else "")
    obj.put("lastCoffeeTime", if (policy.shareHabits) lastCoffeeTime else "")
    obj.put("lastPillTime", if (canSharePills) lastPillTime else "")
    obj.put("lastPillName", if (canSharePills && lastPillName.isNotBlank()) maskPillName(lastPillName) else "")

    // Історія — очищується від приватних даних за тими самими правилами, що й сам день.
    val historyArr = org.json.JSONArray()
    for (entry in historyEntries) {
        val hObj = org.json.JSONObject()
        hObj.put("timestamp", entry.timestamp)
        hObj.put("formattedTime", entry.formattedTime)
        hObj.put("isPeriodDay", if (policy.sharePhase) entry.isPeriodDay else false)
        hObj.put("moodLevel", if (policy.shareMood) entry.moodLevel else -1)
        hObj.put("energyLevel", if (policy.shareEnergy) entry.energyLevel else "")
        if (policy.shareSymptoms) {
            hObj.put("quickSymptoms", org.json.JSONArray(EdgeSanitizer.maskSymptomsToCategories(entry.quickSymptoms)))
        } else {
            hObj.put("quickSymptoms", org.json.JSONArray())
        }
        // ZK FIX-2: аналогічне маскування в історичному блоці
        hObj.put(
            "quickEventsTags",
            org.json.JSONArray(
                if (policy.shareSymptoms) EdgeSanitizer.maskSymptomsToCategories(entry.quickEventsTags)
                else emptyList<String>()
            )
        )
        hObj.put("totalWater", if (policy.shareHabits) entry.totalWater else 0)
        hObj.put("lastWaterTime", if (policy.shareHabits) entry.lastWaterTime else "")
        hObj.put("totalCoffee", if (policy.shareHabits) entry.totalCoffee else 0)
        hObj.put("lastCoffeeTime", if (policy.shareHabits) entry.lastCoffeeTime else "")
        hObj.put("totalPills", if (canSharePills) entry.totalPills else 0)
        hObj.put("lastPillTime", if (canSharePills) entry.lastPillTime else "")
        hObj.put("lastPillName", if (canSharePills && entry.lastPillName.isNotBlank()) maskPillName(entry.lastPillName) else "")
        hObj.put("notes", "") // ZK: завжди порожньо в shared
        historyArr.put(hObj)
    }
    obj.put("historyEntries", historyArr)
    obj.put("updatedAt", updatedAt)
    return obj.toString()
}

/**
 * Маскує назву препарату для партнера, зберігаючи КОК-маркери
 * (без них партнер не дізнається, що таблетку контрацепції прийнято).
 */
internal fun maskPillName(raw: String): String {
    val head = raw.pillHead()
    return when {
        head in COC_PILL_MARKERS -> {
            val marker = when (head) {
                COC_PLACEBO_PILL_NAME -> COC_PLACEBO_PILL_NAME
                else -> COC_ACTIVE_PILL_NAME
            }
            // Зберігаємо час приймання з маркера "COC|21:30".
            if (raw.contains("|")) "$marker|${raw.substringAfter("|").trim()}" else marker
        }
        else -> MASKED_PILL_NAME
    }
}

@Deprecated(
    message = "Використовуйте serializeFullJson() для локального експорту або serializeSharedJson(policy) для синхронізації",
    replaceWith = ReplaceWith("serializeFullJson()")
)
fun DailyDocument.serializeToJson(): String = serializeFullJson()

/**
 * Безпечне читання рядка з org.json: JSON-null і літерал "null" ніколи не стають
 * значенням поля (MDL-01). Єдиний помічник для всіх серіалізаторів проєкту.
 */
internal fun org.json.JSONObject.optCleanString(key: String, default: String = ""): String {
    if (isNull(key)) return default
    val value = optString(key, default)
    return if (value == "null") default else value
}

/** Безпечне читання nullable-Double: відкидає NaN/Infinity, JSON-null і неправдоподібні значення. */
internal fun org.json.JSONObject.optFiniteDouble(key: String): Double? =
    optDouble(key, Double.NaN).takeIf { !it.isNaN() && it.isFinite() }

/** Біомаркер у клінічно допустимому діапазоні (як у firestore.rules): інакше значення відкидається. */
internal fun org.json.JSONObject.optPlausibleDouble(key: String, min: Double, max: Double): Double? =
    optFiniteDouble(key)?.takeIf { it in min..max }

/** Безпечне читання невід'ємного Long: JSON-null не валить весь документ. */
internal fun org.json.JSONObject.optNonNegativeLong(key: String): Long? {
    if (isNull(key) || !has(key)) return null
    return optLong(key, -1L).takeIf { it >= 0L }
}

private fun org.json.JSONObject.stringList(key: String): List<String> {
    val arr = optJSONArray(key) ?: return emptyList()
    val result = mutableListOf<String>()
    for (i in 0 until arr.length()) {
        val item = arr.optString(i, "")
        if (item.isNotBlank() && item != "null") result.add(item)
    }
    return result
}

fun deserializeDailyDocument(jsonStr: String): DailyDocument? {
    return try {
        val obj = org.json.JSONObject(jsonStr)

        val historyEntriesList = mutableListOf<DayHistoryEntry>()
        val historyArr = obj.optJSONArray("historyEntries")
        if (historyArr != null) {
            for (i in 0 until historyArr.length()) {
                val hObj = historyArr.optJSONObject(i) ?: continue
                historyEntriesList.add(
                    DayHistoryEntry(
                        // MDL-01: відсутня позначка не повинна «омолоджувати» запис історії.
                        timestamp = hObj.optLong("timestamp", 0L),
                        formattedTime = hObj.optCleanString("formattedTime"),
                        isPeriodDay = hObj.optBoolean("isPeriodDay", false),
                        moodLevel = hObj.optInt("moodLevel", -1),
                        energyLevel = hObj.optCleanString("energyLevel"),
                        quickSymptoms = hObj.stringList("quickSymptoms"),
                        quickEventsTags = hObj.stringList("quickEventsTags"),
                        totalWater = hObj.optInt("totalWater", 0),
                        lastWaterTime = hObj.optCleanString("lastWaterTime"),
                        totalCoffee = hObj.optInt("totalCoffee", 0),
                        lastCoffeeTime = hObj.optCleanString("lastCoffeeTime"),
                        totalPills = hObj.optInt("totalPills", 0),
                        lastPillTime = hObj.optCleanString("lastPillTime"),
                        lastPillName = hObj.optCleanString("lastPillName"),
                        notes = hObj.optCleanString("notes")
                    )
                )
            }
        }

        DailyDocument(
            date = obj.optCleanString("date"),
            isPeriodDay = obj.optBoolean("isPeriodDay", false),
            flowIntensity = obj.optCleanString("flowIntensity"),
            cervicalMucus = obj.optCleanString("cervicalMucus"),
            bbt = obj.optPlausibleDouble("bbt", 30.0, 45.0),
            isDisturbedTemp = obj.optBoolean("isDisturbedTemp", false),
            ovulationTestResult = obj.optCleanString("ovulationTestResult").ifBlank { null },
            stepsCount = obj.optNonNegativeLong("stepsCount"),
            sleepMinutes = obj.optNonNegativeLong("sleepMinutes"),
            symptoms = obj.stringList("symptoms"),
            shiftFactors = obj.stringList("shiftFactors"),
            moodLevel = obj.optInt("moodLevel", -1),
            moods = obj.stringList("moods"),
            weightKg = obj.optPlausibleDouble("weightKg", 20.0, 350.0),
            energyLevel = obj.optCleanString("energyLevel"),
            sosSymptom = obj.optCleanString("sosSymptom"),
            quickSymptoms = obj.stringList("quickSymptoms"),
            sexType = obj.optCleanString("sexType"),
            intimacyTags = obj.stringList("intimacyTags"),
            quickEventsTags = obj.stringList("quickEventsTags"),
            totalWater = obj.optInt("totalWater", 0),
            totalCoffee = obj.optInt("totalCoffee", 0),
            totalPills = obj.optInt("totalPills", 0),
            pillsSummary = obj.stringList("pillsSummary"),
            notes = obj.optCleanString("notes"),
            lastWaterTime = obj.optCleanString("lastWaterTime"),
            lastCoffeeTime = obj.optCleanString("lastCoffeeTime"),
            lastPillTime = obj.optCleanString("lastPillTime"),
            lastPillName = obj.optCleanString("lastPillName"),
            historyEntries = historyEntriesList,
            // IMPORT-01: відсутній updatedAt — це «невідомо» (0), а не «зараз».
            updatedAt = obj.optLong("updatedAt", 0L)
        )
    } catch (e: Exception) {
        null
    }
}
