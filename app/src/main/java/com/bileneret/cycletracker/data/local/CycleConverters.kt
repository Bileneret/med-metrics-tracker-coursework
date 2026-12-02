package com.bileneret.cycletracker.data.local

import androidx.room.TypeConverter
import com.bileneret.cycletracker.data.DayHistoryEntry
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class CycleConverters {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    @TypeConverter
    fun fromStringList(list: List<String>?): String {
        if (list.isNullOrEmpty()) return "[]"
        return try {
            json.encodeToString(list)
        } catch (_: Exception) {
            "[]"
        }
    }

    @TypeConverter
    fun toStringList(data: String?): List<String> {
        if (data.isNullOrBlank() || data == "[]") return emptyList()
        return try {
            json.decodeFromString(data)
        } catch (e: Exception) {
            android.util.Log.e("CycleConverters", "Failed to decode string list from JSON: '$data', attempting fallback", e)
            runCatching {
                data.trim().removePrefix("[").removeSuffix("]")
                    .split(",")
                    .map { it.trim().trim('"', '\'') }
                    .filter { it.isNotBlank() }
            }.getOrDefault(emptyList())
        }
    }

    @TypeConverter
    fun fromHistoryEntriesList(list: List<DayHistoryEntry>?): String {
        if (list.isNullOrEmpty()) return "[]"
        return try {
            json.encodeToString(list)
        } catch (e: Exception) {
            android.util.Log.e("CycleConverters", "Failed to encode history entries list", e)
            "[]"
        }
    }

    @TypeConverter
    fun toHistoryEntriesList(data: String?): List<DayHistoryEntry> {
        if (data.isNullOrBlank() || data == "[]") return emptyList()
        return try {
            json.decodeFromString(data)
        } catch (e: Exception) {
            android.util.Log.e("CycleConverters", "Failed to decode history entries list from JSON: '$data'", e)
            emptyList()
        }
    }

    @TypeConverter
    fun fromTagCategory(category: com.bileneret.cycletracker.data.model.log.TagCategory?): String {
        return category?.name ?: com.bileneret.cycletracker.data.model.log.TagCategory.SYMPTOM.name
    }

    @TypeConverter
    fun toTagCategory(data: String?): com.bileneret.cycletracker.data.model.log.TagCategory {
        return runCatching {
            com.bileneret.cycletracker.data.model.log.TagCategory.valueOf(data.orEmpty())
        }.getOrDefault(com.bileneret.cycletracker.data.model.log.TagCategory.SYMPTOM)
    }
}
