package com.bileneret.cycletracker.data.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.IOException
import java.security.GeneralSecurityException

private const val TAG = "EncryptedPrefsFactory"

/**
 * Створює зашифрований SharedPreferences з використанням AES256-GCM для ключів і значень.
 * Ключ шифрування зберігається в Android Keystore — апаратно захищений на підтримуваних пристроях.
 *
 * @throws GeneralSecurityException якщо Keystore недоступний або ключ пошкоджений.
 * @throws IOException якщо файл prefs не читається/не записується.
 */
fun createEncryptedPrefs(context: Context, prefsName: String): SharedPreferences {
    val encryptedPrefs = createEncryptedPrefsInstance(context, prefsName)
    migrateToEncryptedPrefs(context, prefsName, encryptedPrefs)
    return encryptedPrefs
}

/**
 * STORAGE-01: явний контракт для викликів, яким потрібен fallback.
 * Помилка не перетворюється на «тихий null» усередині фабрики — вона логується тут рівно один раз.
 */
fun createEncryptedPrefsOrNull(context: Context, prefsName: String): SharedPreferences? {
    return try {
        createEncryptedPrefs(context, prefsName)
    } catch (e: GeneralSecurityException) {
        Log.e(TAG, "Keystore failure while opening encrypted prefs '$prefsName'", e)
        null
    } catch (e: IOException) {
        Log.e(TAG, "I/O failure while opening encrypted prefs '$prefsName'", e)
        null
    } catch (e: RuntimeException) {
        // EncryptedSharedPreferences може кинути IllegalStateException за пошкодженого файлу.
        Log.e(TAG, "Corrupted encrypted prefs '$prefsName'", e)
        null
    }
}

/**
 * Одноразова міграція даних із незашифрованих SharedPreferences у зашифровані.
 * Викликається один раз під час першого запуску після оновлення.
 */
fun migrateToEncryptedPrefs(
    context: Context,
    prefsName: String,
    encryptedPrefs: SharedPreferences = createEncryptedPrefsInstance(context, prefsName)
) {
    try {
        val migrationKey = "prefs_migration_done_v1"
        if (encryptedPrefs.getBoolean(migrationKey, false)) return

        val oldPrefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        val allEntries = oldPrefs.all
        if (allEntries.isNotEmpty()) {
            val editor = encryptedPrefs.edit()
            allEntries.forEach { (key, value) ->
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        editor.putStringSet(key, value as Set<String>)
                    }
                }
            }
            editor.putBoolean(migrationKey, true)
            editor.apply()
            oldPrefs.edit().clear().apply()
            Log.d(TAG, "Migrated ${allEntries.size} items to encrypted prefs for $prefsName")
        } else {
            encryptedPrefs.edit().putBoolean(migrationKey, true).apply()
        }
    } catch (e: Exception) {
        Log.w(TAG, "Migration to encrypted prefs failed: ${e.message}")
    }
}

private fun createEncryptedPrefsInstance(context: Context, prefsName: String): SharedPreferences {
    val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    return EncryptedSharedPreferences.create(
        context,
        "${prefsName}_enc",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
}
