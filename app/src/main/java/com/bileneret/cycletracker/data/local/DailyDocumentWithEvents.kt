package com.bileneret.cycletracker.data.local

import androidx.room.Embedded
import androidx.room.Relation

/**
 * Відношення 1-до-багатьох: день циклу з усіма пов'язаними точковими подіями (QuickEvents).
 */
data class DailyDocumentWithEvents(
    @Embedded
    val daily: DailyDocumentEntity,

    @Relation(
        parentColumn = "date",
        entityColumn = "dailyDate"
    )
    val events: List<QuickEventEntity> = emptyList()
)
