package com.bileneret.cycletracker.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Черга відкладеної синхронізації для офлайн-режиму.
 * Зберігає зміни, які мають бути відправлені у Firestore після появи мережі.
 */
@Entity(
    tableName = "sync_queue",
    indices = [
        Index(value = ["status", "timestamp"])
    ]
)
data class SyncQueueEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val documentId: String,
    val collectionPath: String,
    val actionType: String,      // "INSERT", "UPDATE", "DELETE"
    val payload: String,          // JSON-представлення змінених даних
    val status: String = STATUS_PENDING, // "PENDING", "IN_PROGRESS", "FAILED"
    val timestamp: Long = System.currentTimeMillis(),
    val retryCount: Int = 0
) {
    companion object {
        const val ACTION_INSERT = "INSERT"
        const val ACTION_UPDATE = "UPDATE"
        const val ACTION_DELETE = "DELETE"

        const val STATUS_PENDING = "PENDING"
        const val STATUS_IN_PROGRESS = "IN_PROGRESS"
        const val STATUS_FAILED = "FAILED"
        /**
         * Задача позначена як «мертва» після [MAX_RETRIES] невдалих спроб.
         * Не скидається автоматично. Потребує явного виклику clearDeadLetterTasks().
         * Усуває Bug 1.2 (Poison Pill): виключає безкінечний цикл повторів.
         */
        const val STATUS_DEAD_LETTER = "DEAD_LETTER"

        /**
         * Максимальна кількість спроб синхронізації перед переведенням у DEAD_LETTER.
         */
        const val MAX_RETRIES = 5
    }
}
