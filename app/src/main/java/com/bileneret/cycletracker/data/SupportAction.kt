package com.bileneret.cycletracker.data

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName

/**
 * Дія підтримки від партнера (Serverless Notification).
 * Зберігається у Firestore за шляхом: couples/{pairId}/support_actions/{id}
 */
@Keep
@IgnoreExtraProperties
data class SupportAction(
    @get:PropertyName("id")
    @set:PropertyName("id")
    var id: String = "",

    @get:PropertyName("senderUid")
    @set:PropertyName("senderUid")
    var senderUid: String = "",

    @get:PropertyName("senderName")
    @set:PropertyName("senderName")
    var senderName: String = "",

    // Тип дії: "FOOD", "HUG", "MASSAGE", "TEA"
    @get:PropertyName("actionType")
    @set:PropertyName("actionType")
    var actionType: String = "",

    @get:PropertyName("title")
    @set:PropertyName("title")
    var title: String = "",

    @get:PropertyName("message")
    @set:PropertyName("message")
    var message: String = "",

    @get:PropertyName("timestamp")
    @set:PropertyName("timestamp")
    var timestamp: Long = System.currentTimeMillis(),

    @get:PropertyName("isRead")
    @set:PropertyName("isRead")
    var isRead: Boolean = false,

    @get:PropertyName("note")
    @set:PropertyName("note")
    var note: String = ""
) {
    companion object {
        const val TYPE_FOOD = "FOOD"
        const val TYPE_HUG = "HUG"
        const val TYPE_MASSAGE = "MASSAGE"
        const val TYPE_TEA = "TEA"
        const val TYPE_MEDICINE = "MEDICINE"
        const val TYPE_DINNER = "DINNER"
        const val TYPE_REST = "REST"
        const val TYPE_PICKUP = "PICKUP"
        const val TYPE_NOTE = "NOTE"
        const val TYPE_FEEDBACK = "FEEDBACK"
    }
}
