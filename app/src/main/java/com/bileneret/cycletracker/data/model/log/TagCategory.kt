package com.bileneret.cycletracker.data.model.log

import kotlinx.serialization.Serializable

/**
 * Категорії кастомних користувацьких тегів.
 */
@Serializable
enum class TagCategory {
    SYMPTOM,
    SHIFT_FACTOR
}
