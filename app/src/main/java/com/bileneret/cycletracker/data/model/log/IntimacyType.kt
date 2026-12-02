package com.bileneret.cycletracker.data.model.log

import kotlinx.serialization.Serializable

/**
 * Факт інтимної близькості (суворо приватна категорія).
 */
@Serializable
enum class IntimacyType(val title: String) {
    NONE("Не було"),
    PROTECTED("Захищений контакт"),
    UNPROTECTED("Незахищений контакт"),
    MASTURBATION("Соло / Мастурбація");

    companion object {
        fun fromValue(value: String?): IntimacyType {
            if (value.isNullOrBlank()) return NONE
            val trimmed = value.trim()
            val normalized = trimmed.lowercase()
            val byNameOrTitle = entries.firstOrNull {
                it.name.equals(trimmed, ignoreCase = true) || it.title.equals(trimmed, ignoreCase = true)
            }
            if (byNameOrTitle != null) return byNameOrTitle
            return when {
                normalized == "protected" -> PROTECTED
                normalized == "unprotected" -> UNPROTECTED
                normalized == "solo" -> MASTURBATION
                else -> NONE
            }
        }
    }
}
