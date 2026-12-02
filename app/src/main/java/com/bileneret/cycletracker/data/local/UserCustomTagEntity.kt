package com.bileneret.cycletracker.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.bileneret.cycletracker.data.model.log.TagCategory

/**
 * Локальна Room-сутність для користувацьких кастомних тегів (симптоми й фактори зсуву).
 * Складений унікальний індекс виключає дублікати тегів у межах однієї категорії.
 */
@Entity(
    tableName = "user_custom_tags",
    indices = [
        Index(value = ["category", "title"], unique = true)
    ]
)
data class UserCustomTagEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val category: TagCategory,
    val title: String
)
