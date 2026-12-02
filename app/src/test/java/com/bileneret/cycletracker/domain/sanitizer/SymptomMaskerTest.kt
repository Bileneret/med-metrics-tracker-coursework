package com.bileneret.cycletracker.domain.sanitizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SymptomMaskerTest {

    @Test
    fun `pain keywords are masked to discomfort category`() {
        val raw = listOf("ovarian pain", "severe cramping", "Cramping severe")
        val masked = EdgeSanitizer.maskSymptomsToCategories(raw)
        // Усі больові симптоми зводяться до тієї самої категорії, що й нейтральний "pain"
        assertEquals(EdgeSanitizer.maskSymptomsToCategories(listOf("pain")), masked)
        assertFalse("Дослівні рядки не повинні потрапити в результат",
            masked.any { it.contains("ovary") || it.contains("cramp") })
    }

    @Test
    fun `specific medical text is never passed through`() {
        val raw = listOf("ovarian cyst suspicion", "atypical discharge")
        val masked = EdgeSanitizer.maskSymptomsToCategories(raw)
        masked.forEach { category ->
            assertFalse("Дослівний медичний текст не повинен передаватися партнеру: $category",
                category.contains("cyst") || category.contains("discharge") || category.length > 40)
        }
    }

    @Test
    fun `empty list returns empty result`() {
        val masked = EdgeSanitizer.maskSymptomsToCategories(emptyList())
        assertTrue(masked.isEmpty())
    }

    @Test
    fun `unknown symptom falls back to safe category`() {
        val raw = listOf("Something very specific xyz123")
        val masked = EdgeSanitizer.maskSymptomsToCategories(raw)
        assertEquals(EdgeSanitizer.maskSymptomsToCategories(listOf("qqq unknown zzz")), masked)
        assertEquals(1, masked.size)
    }

    @Test
    fun `duplicate pain symptoms deduplicated to single category`() {
        val raw = listOf("back pain", "abdominal pain", "head pain")
        val masked = EdgeSanitizer.maskSymptomsToCategories(raw)
        // Усі три → категорія болю або похідні, дедупліковані
        assertTrue("Дедуплікація: не більше 2 категорій для схожих симптомів", masked.size <= 2)
    }

    @Test
    fun `masking is idempotent and does not collapse categories into fallback`() {
        // SAN-01 / B5-P1-06: повторний прогін уже замаскованого списку не повинен нічого змінювати.
        val raw = listOf(
            "severe cramping",
            "headache",
            "fatigue",
            "nausea",
            "anxiety",
            "bloating",
            "acne",
            "insomnia",
            "fever"
        )
        val categories = EdgeSanitizer.maskSymptomsToCategories(raw)
        val once = EdgeSanitizer.maskSymptomsToCategories(categories)
        val twice = EdgeSanitizer.maskSymptomsToCategories(once)

        assertEquals("Перший прогін зобов'язаний зберегти всі категорії", categories, once)
        assertEquals("Другий прогін ідемпотентний", once, twice)
        assertEquals("Категорії не повинні схлопуватися в єдиний fallback", categories.size, twice.size)
        assertTrue(twice.size > 1)
    }
}
