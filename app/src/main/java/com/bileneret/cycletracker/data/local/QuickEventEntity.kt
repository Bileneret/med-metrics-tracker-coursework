package com.bileneret.cycletracker.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bileneret.cycletracker.data.QuickEvent

/**
 * Локальна Room-сутність для точкової швидкої події.
 * Primary Key: eventId.
 * Foreign Key: dailyDate посилається на DailyDocumentEntity(date) з каскадним видаленням.
 */
@Entity(
    tableName = "quick_events",
    foreignKeys = [
        ForeignKey(
            entity = DailyDocumentEntity::class,
            parentColumns = ["date"],
            childColumns = ["dailyDate"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["dailyDate"])
    ]
)
data class QuickEventEntity(
    @PrimaryKey
    val eventId: String,
    val dailyDate: String,
    val timestamp: Long = System.currentTimeMillis(),
    val type: String = "",
    val name: String = "",
    val amount: Int = 1
)

fun QuickEventEntity.toQuickEvent(): QuickEvent = QuickEvent(
    id = eventId,
    timestamp = timestamp,
    type = type,
    name = name,
    amount = amount
)

fun QuickEvent.toEntity(dailyDate: String): QuickEventEntity = QuickEventEntity(
    eventId = id,
    dailyDate = dailyDate,
    timestamp = timestamp,
    type = type,
    name = name,
    amount = amount
)
