package com.bileneret.cycletracker.data

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName

/**
 * Точкова швидка подія, що зберігається в підколекцію дня:
 * couples/{pairId}/daily/{date}/events/{eventId}
 */
@Keep
@IgnoreExtraProperties
data class QuickEvent(
    @get:PropertyName("id")
    @set:PropertyName("id")
    var id: String = "",

    @get:PropertyName("timestamp")
    @set:PropertyName("timestamp")
    var timestamp: Long = System.currentTimeMillis(),

    // Тип події: "WATER", "COFFEE", "PILL", "MOOD", "ENERGY", "SOS", "TAG"
    @get:PropertyName("type")
    @set:PropertyName("type")
    var type: String = "",

    // Опис / назва (наприклад, "Вітаміни", "Знеболювальне", "Секс: захищений")
    @get:PropertyName("name")
    @set:PropertyName("name")
    var name: String = "",

    // Кількість (наприклад, +1 склянка, 1 таблетка)
    @get:PropertyName("amount")
    @set:PropertyName("amount")
    var amount: Int = 1
)
