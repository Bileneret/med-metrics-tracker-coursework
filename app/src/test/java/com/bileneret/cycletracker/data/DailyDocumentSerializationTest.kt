package com.bileneret.cycletracker.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyDocumentSerializationTest {

    @Test
    fun `serializeSharedJson strictly scrubs intimate data and notes`() {
        val doc = DailyDocument(
            date = "2026-09-23",
            sexType = "UNPROTECTED",
            intimacyTags = listOf("Pleasant", "Orgasm"),
            cervicalMucus = "Protein",
            notes = "My deeply personal health record",
            sosSymptom = "Severe ovarian pain",
            symptoms = listOf("Lower abdominal pain", "Headache"),
            quickSymptoms = listOf("Lower back pain"),
            pillsSummary = listOf("Ibuprofen 400mg"),
            lastPillName = "Ibuprofen",
            totalPills = 1,
            historyEntries = listOf(
                DayHistoryEntry(
                    notes = "History note",
                    quickSymptoms = listOf("Sharp pain"),
                    lastPillName = "Ibuprofen"
                )
            )
        )

        // Тест із дозволеними симптомами й таблетками
        val policyAllowed = SharingPolicy(
            shareSymptoms = true,
            sharePain = true,
            sharePills = true,
            shareNotes = true // Навіть якщо true, notes та intimacy НІКОЛИ не потрапляють у shared
        )

        val sharedJsonStr = doc.serializeSharedJson(policyAllowed)
        val sharedJson = JSONObject(sharedJsonStr)

        // 1. Інтим і цервікальний слиз завжди очищені
        assertEquals("", sharedJson.getString("sexType"))
        assertEquals(0, sharedJson.getJSONArray("intimacyTags").length())
        assertEquals("", sharedJson.getString("cervicalMucus"))
        assertEquals("", sharedJson.getString("notes"))
        assertEquals("", sharedJson.getString("sosSymptom"))

        // 2. Назви ліків замасковані
        assertEquals(MASKED_PILL_NAME, sharedJson.getString("lastPillName"))
        val pillsArr = sharedJson.getJSONArray("pillsSummary")
        assertEquals(1, pillsArr.length())
        assertEquals(MASKED_PILL_NAME, pillsArr.getString(0))
        assertFalse(sharedJsonStr.contains("Ibuprofen"))

        // 3. Симптоми замасковані в ключі категорій
        val symptomsArr = sharedJson.getJSONArray("symptoms")
        assertEquals(2, symptomsArr.length())
        for (i in 0 until symptomsArr.length()) {
            val item = symptomsArr.getString(i)
            assertTrue(
                "Маскована категорія має бути стабільним ключем: $item",
                item.matches(Regex("[A-Z_]+"))
            )
        }
        assertFalse(sharedJsonStr.contains("ovarian", ignoreCase = true))

        // 4. Історія очищена
        val historyArr = sharedJson.getJSONArray("historyEntries")
        val hEntry = historyArr.getJSONObject(0)
        assertEquals("", hEntry.getString("notes"))
        assertFalse(sharedJsonStr.contains("History note"))
        assertEquals(MASKED_PILL_NAME, hEntry.getString("lastPillName"))
    }

    @Test
    fun `serializeSharedJson scrubs symptoms completely when policy disables sharing`() {
        val doc = DailyDocument(
            date = "2026-09-23",
            symptoms = listOf("Lower abdominal pain"),
            quickSymptoms = listOf("Fatigue"),
            pillsSummary = listOf("Analgin")
        )

        val policyDisallowed = SharingPolicy(
            shareSymptoms = false,
            sharePain = false,
            sharePills = false
        )

        val sharedJson = JSONObject(doc.serializeSharedJson(policyDisallowed))
        assertEquals(0, sharedJson.getJSONArray("symptoms").length())
        assertEquals(0, sharedJson.getJSONArray("quickSymptoms").length())
        assertEquals(0, sharedJson.getJSONArray("pillsSummary").length())
    }

    @Test
    fun `serializeFullJson preserves all private fields for local backup`() {
        val doc = DailyDocument(
            date = "2026-09-23",
            sexType = "PROTECTED",
            intimacyTags = listOf("Tenderness"),
            cervicalMucus = "Creamy",
            notes = "Secret local notes",
            lastPillName = "Paracetamol",
            symptoms = listOf("Pain in the left side")
        )

        val fullJsonStr = doc.serializeFullJson()
        val fullJson = JSONObject(fullJsonStr)

        assertEquals("PROTECTED", fullJson.getString("sexType"))
        assertEquals("Tenderness", fullJson.getJSONArray("intimacyTags").getString(0))
        assertEquals("Creamy", fullJson.getString("cervicalMucus"))
        assertEquals("Secret local notes", fullJson.getString("notes"))
        assertEquals("Paracetamol", fullJson.getString("lastPillName"))
        assertEquals("Pain in the left side", fullJson.getJSONArray("symptoms").getString(0))
    }

    @Test
    fun `serializeSharedJson masks quickEventsTags when shareSymptoms is true`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            quickEventsTags = listOf(
                "I want pizza 🍕",      // нейтральний → GENERAL_MALAISE
                "Tired 🥱",             // "tired" → FATIGUE
                "Severe back pain"      // "pain" → PAIN
            )
        )
        val policy = SharingPolicy(shareSymptoms = true)
        val serialized = doc.serializeSharedJson(policy)
        val json = org.json.JSONObject(serialized)
        val tags = json.getJSONArray("quickEventsTags")

        // Дослівних користувацьких рядків бути не повинно
        assertFalse("quickEventsTags не повинні містити 'I want pizza'",
            serialized.contains("I want pizza", ignoreCase = true))
        assertFalse("quickEventsTags не повинні містити 'Tired'",
            serialized.contains("Tired", ignoreCase = true))
        assertFalse("quickEventsTags не повинні містити 'back pain'",
            serialized.contains("back pain", ignoreCase = true))

        // Усі значення мають бути маскованими ZK-ключами, а не дослівним текстом
        assertEquals("Три різні симптоми мають дати три різні масковані категорії", 3, tags.length())
        for (i in 0 until tags.length()) {
            val value = tags.getString(i)
            assertTrue(
                "quickEventsTags: маскована категорія має бути стабільним ключем: '$value'",
                value.matches(Regex("[A-Z_]+"))
            )
        }
    }

    @Test
    fun `serializeSharedJson clears quickEventsTags when shareSymptoms is false`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            quickEventsTags = listOf("I want pizza 🍕", "Tired 🥱")
        )
        val policy = SharingPolicy(shareSymptoms = false)
        val json = org.json.JSONObject(doc.serializeSharedJson(policy))
        assertEquals("При shareSymptoms=false quickEventsTags мають бути порожніми",
            0, json.getJSONArray("quickEventsTags").length())
    }

    @Test
    fun `serializeSharedJson masks quickEventsTags inside historyEntries`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            historyEntries = listOf(
                DayHistoryEntry(quickEventsTags = listOf("Dandruff 🤦", "Neck pain"))
            )
        )
        val policy = SharingPolicy(shareSymptoms = true)
        val serialized = doc.serializeSharedJson(policy)

        assertFalse("historyEntries.quickEventsTags не повинні містити 'Dandruff'",
            serialized.contains("Dandruff"))
        assertFalse("historyEntries.quickEventsTags не повинні містити 'Neck pain'",
            serialized.contains("Neck pain"))

        val hEntry = org.json.JSONObject(serialized)
            .getJSONArray("historyEntries").getJSONObject(0)
        assertTrue("historyEntries.quickEventsTags мають містити масковані категорії",
            hEntry.getJSONArray("quickEventsTags").length() > 0)
    }

    // --- POLICY-01: кожен прапорець політики реально керує своїми полями ---

    @Test
    fun `serializeSharedJson hides phase fields when sharePhase is false`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            isPeriodDay = true,
            flowIntensity = "HEAVY",
            historyEntries = listOf(DayHistoryEntry(isPeriodDay = true))
        )
        val json = JSONObject(doc.serializeSharedJson(SharingPolicy(sharePhase = false)))

        assertFalse("isPeriodDay не повинен передаватися без sharePhase", json.getBoolean("isPeriodDay"))
        assertEquals("", json.getString("flowIntensity"))
        assertFalse(json.getJSONArray("historyEntries").getJSONObject(0).getBoolean("isPeriodDay"))
    }

    @Test
    fun `serializeSharedJson hides sleep when shareSleep is false even with shareEnergy`() {
        val doc = DailyDocument(date = "2026-10-06", sleepMinutes = 480L, energyLevel = "FULL")

        // A7: поле зобов'язане бути присутнім як явний JSON null, інакше старе значення
        // залишиться у Firestore після update() при відкликанні згоди.
        val withoutSleep = JSONObject(doc.serializeSharedJson(SharingPolicy(shareEnergy = true, shareSleep = false)))
        assertTrue(withoutSleep.has("sleepMinutes"))
        assertTrue(withoutSleep.isNull("sleepMinutes"))
        assertEquals("FULL", withoutSleep.getString("energyLevel"))

        val withSleep = JSONObject(doc.serializeSharedJson(SharingPolicy(shareSleep = true)))
        assertEquals(480L, withSleep.getLong("sleepMinutes"))
    }

    @Test
    fun `serializeSharedJson hides water and coffee when shareHabits is false`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            totalWater = 7,
            totalCoffee = 3,
            lastWaterTime = "12:00",
            lastCoffeeTime = "09:15"
        )
        val json = JSONObject(doc.serializeSharedJson(SharingPolicy(shareHabits = false)))

        assertEquals(0, json.getInt("totalWater"))
        assertEquals(0, json.getInt("totalCoffee"))
        assertEquals("", json.getString("lastWaterTime"))
        assertEquals("", json.getString("lastCoffeeTime"))
    }

    @Test
    fun `serializeSharedJson hides mood when only sharePain is enabled`() {
        val doc = DailyDocument(date = "2026-10-06", moodLevel = 4, moods = listOf("Anxiety"))
        val json = JSONObject(doc.serializeSharedJson(SharingPolicy(sharePain = true, shareMood = false)))

        assertEquals(-1, json.getInt("moodLevel"))
        assertEquals(0, json.getJSONArray("moods").length())
    }

    @Test
    fun `serializeSharedJson never transmits weight steps ovulation result or shift factors`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            weightKg = 55.5,
            stepsCount = 9000L,
            ovulationTestResult = "+",
            isDisturbedTemp = true,
            shiftFactors = listOf("Severe stress")
        )
        val serialized = doc.serializeSharedJson(
            SharingPolicy(sharePhase = true, shareSymptoms = true, shareBbt = true)
        )
        val json = JSONObject(serialized)

        assertFalse("weightKg не повинен передаватися партнеру", json.has("weightKg"))
        assertFalse("stepsCount не повинен передаватися партнеру", json.has("stepsCount"))
        assertFalse("ovulationTestResult не повинен передаватися партнеру", json.has("ovulationTestResult"))
        assertFalse("isDisturbedTemp не повинен передаватися партнеру", json.has("isDisturbedTemp"))
        assertFalse("shiftFactors не повинні передаватися партнеру", json.has("shiftFactors"))
        assertFalse(serialized.contains("Severe stress"))
    }

    // --- POLICY-01: КОК-маркери зберігаються, інші препарати маскуються ---

    @Test
    fun `serializeSharedJson keeps COC and placebo markers but masks other pills`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            pillsSummary = listOf("$COC_ACTIVE_PILL_NAME|21:00", COC_PLACEBO_PILL_NAME, "Ibuprofen 400mg"),
            lastPillName = "Ibuprofen",
            totalPills = 3
        )
        val serialized = doc.serializeSharedJson(SharingPolicy(sharePills = true))
        val json = JSONObject(serialized)
        val pills = json.getJSONArray("pillsSummary").let { arr ->
            (0 until arr.length()).map { arr.getString(it) }
        }

        assertTrue("КОК-маркер має зберегтися з часом прийому", pills.contains("$COC_ACTIVE_PILL_NAME|21:00"))
        assertTrue("Плацебо-маркер має зберегтися", pills.contains(COC_PLACEBO_PILL_NAME))
        assertTrue("Інші препарати маскуються", pills.contains(MASKED_PILL_NAME))
        assertFalse("Назва препарату не повинна потрапити в payload", serialized.contains("Ibuprofen"))
        assertEquals(MASKED_PILL_NAME, json.getString("lastPillName"))
    }

    // --- MDL-01: COC-контракт DailyDocument ---

    @Test
    fun `withCocPillTaken adds marker without wiping other pills`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            pillsSummary = listOf("Ibuprofen"),
            lastPillName = "Ibuprofen",
            totalPills = 1
        )

        val taken = doc.withCocPillTaken(taken = true, isPlacebo = false, timeStr = "21:30")

        assertTrue("Маркер КОК додано", taken.pillsSummary.contains(COC_ACTIVE_PILL_NAME))
        assertTrue("Інші ліки не затерто", taken.pillsSummary.contains("Ibuprofen"))
        assertTrue("Прапорець прийому КОК виставлено", taken.isCocPillTaken)
        assertEquals("21:30", taken.cocTakenTime)
        assertEquals(COC_ACTIVE_PILL_NAME, taken.lastPillName)
        assertEquals(2, taken.totalPills)
    }

    @Test
    fun `withCocPillTaken works for placebo and sets minimum totalPills`() {
        val doc = DailyDocument(date = "2026-10-06")

        val taken = doc.withCocPillTaken(taken = true, isPlacebo = true, timeStr = "21:00")

        assertEquals(listOf(COC_PLACEBO_PILL_NAME), taken.pillsSummary)
        assertEquals(COC_PLACEBO_PILL_NAME, taken.lastPillName)
        assertEquals(1, taken.totalPills)
        assertTrue(taken.isCocPillTaken)
    }

    @Test
    fun `withCocPillTaken false removes only COC markers and recalcs totalPills`() {
        val doc = DailyDocument(
            date = "2026-10-06",
            pillsSummary = listOf(COC_ACTIVE_PILL_NAME, "Vitamins"),
            lastPillName = COC_ACTIVE_PILL_NAME,
            lastPillTime = "21:00",
            totalPills = 2
        )

        val resumed = doc.withCocPillTaken(taken = false, isPlacebo = false, timeStr = "")

        assertEquals(listOf("Vitamins"), resumed.pillsSummary)
        assertEquals(1, resumed.totalPills)
        assertEquals("Vitamins", resumed.lastPillName)
        assertFalse(resumed.isCocPillTaken)

        val onlyCoc = DailyDocument(
            date = "2026-10-07",
            pillsSummary = listOf(COC_PLACEBO_PILL_NAME),
            lastPillName = COC_PLACEBO_PILL_NAME,
            lastPillTime = "21:00",
            totalPills = 1
        )
        val cleared = onlyCoc.withCocPillTaken(taken = false, isPlacebo = true, timeStr = "")
        assertTrue(cleared.pillsSummary.isEmpty())
        assertEquals(0, cleared.totalPills)
        assertEquals("", cleared.lastPillName)
        assertEquals("", cleared.lastPillTime)
    }

    @Test
    fun `isCocPillTaken recognizes legacy Latin markers`() {
        val doc = DailyDocument(date = "2026-10-06", pillsSummary = listOf("COC|20:00"))
        assertTrue(doc.isCocPillTaken)
        assertEquals("20:00", doc.cocTakenTime)
    }

    // --- MDL-01: null-safe десеріалізація ---

    @Test
    fun `deserializeDailyDocument does not turn JSON null into literal null string`() {
        val json = """
            {
              "date": "2026-10-06",
              "notes": null,
              "flowIntensity": null,
              "cervicalMucus": null,
              "ovulationTestResult": null,
              "bbt": null,
              "weightKg": null,
              "stepsCount": null,
              "sleepMinutes": null,
              "sosSymptom": null
            }
        """.trimIndent()

        val doc = deserializeDailyDocument(json)

        assertTrue("Документ із null-полями зобов'язаний відновитися, а не загубитися", doc != null)
        val parsed = doc!!
        assertEquals("", parsed.notes)
        assertEquals("", parsed.flowIntensity)
        assertEquals("", parsed.cervicalMucus)
        assertNull(parsed.ovulationTestResult)
        assertNull(parsed.bbt)
        assertNull(parsed.weightKg)
        assertNull(parsed.stepsCount)
        assertNull(parsed.sleepMinutes)
        assertEquals("", parsed.sosSymptom)
        assertEquals("Відсутній updatedAt — це 0, а не 'зараз'", 0L, parsed.updatedAt)
    }

    @Test
    fun `deserializeDailyDocument rejects non-finite bbt and negative counters`() {
        val json = """
            {
              "date": "2026-10-07",
              "bbt": 999999999,
              "weightKg": "NaN",
              "stepsCount": -5,
              "sleepMinutes": -60
            }
        """.trimIndent()

        val doc = deserializeDailyDocument(json)

        assertTrue(doc != null)
        val parsed = doc!!
        assertNull(parsed.bbt)
        assertNull(parsed.weightKg)
        assertNull(parsed.stepsCount)
        assertNull(parsed.sleepMinutes)
    }
}
