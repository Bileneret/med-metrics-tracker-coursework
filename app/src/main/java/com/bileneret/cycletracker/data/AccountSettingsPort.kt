package com.bileneret.cycletracker.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Мінімальний порт для операцій профілю й налаштувань, які
 * потрібні [com.bileneret.cycletracker.viewmodel.AccountViewModel].
 *
 * Відокремлення інтерфейсу від конкретної реалізації (SettingsManager / DataStore)
 * дозволяє підміняти його в JVM-юніт-тестах без Android-залежностей.
 */
interface AccountSettingsPort {
    suspend fun setPcosMode(enabled: Boolean)
    suspend fun setBiometricEnabled(enabled: Boolean)

    /**
     * Health Connect видалено з продукту: потік завжди false.
     * Залишено як міжблочний контракт для UI і тестів.
     */
    val isHealthConnectEnabled: Flow<Boolean>
        get() = flowOf(false)

    /**
     * Health Connect видалено з продукту. Метод збережено як no-op,
     * щоб не ламати компіляцію наявних місць виклику й тестів.
     */
    @Deprecated(
        message = "Health Connect видалено з продукту. Метод залишено no-op як міжблочний контракт.",
        level = DeprecationLevel.WARNING
    )
    suspend fun setHealthConnectEnabled(enabled: Boolean)

    suspend fun updateFirstName(name: String)
    suspend fun updateLastName(name: String)
    suspend fun updateAvatarUri(uri: String)
    suspend fun clearAll()
}
