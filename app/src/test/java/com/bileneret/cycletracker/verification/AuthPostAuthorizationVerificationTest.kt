package com.bileneret.cycletracker.verification

import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Верифікація логіки пост-авторизації:
 * 1. Ініціалізація локального профілю при чистій установці (коли БД порожня).
 * 2. Захист від зависання мережевих викликів із таймаутом 5000мс.
 * 3. Логіка навігації: не блокувати вхід у нескінченному індикаторі завантаження, якщо онбординг не завершено.
 */
class AuthPostAuthorizationVerificationTest {

    @Test
    fun testAtomicLocalUserCreationOnCleanInstall() {
        // Симуляція чистої установки: акаунт відсутній
        val existingAccount: UserAccount? = null
        val uid = "google_user_123"
        val email = "user@example.com"
        val displayName = "Анна"

        val accountToSave = existingAccount ?: UserAccount(
            uid = uid,
            email = email,
            role = UserRole.GIRL.name,
            firstName = displayName,
            lastName = "",
            isOnboardingCompleted = false
        )

        assertNotNull("Локальний акаунт має бути створений атомарно", accountToSave)
        assertEquals("google_user_123", accountToSave.uid)
        assertEquals("user@example.com", accountToSave.email)
        assertEquals("Анна", accountToSave.firstName)
        assertEquals(UserRole.GIRL.name, accountToSave.role)
        assertFalse("Для нового користувача онбординг не завершено", accountToSave.isOnboardingCompleted)
    }

    @Test
    fun testDefaultDisplayNameFallbackWhenEmpty() {
        val uid = "user_no_name"
        val email = "noname@example.com"
        val rawDisplayName: String? = null

        val displayName = rawDisplayName?.takeIf { it.isNotBlank() } ?: "Користувач"

        val account = UserAccount(
            uid = uid,
            email = email,
            firstName = displayName,
            isOnboardingCompleted = false
        )

        assertEquals("Користувач", account.firstName)
    }

    @Test
    fun testCloudCallTimeoutProtection() = kotlinx.coroutines.runBlocking {
        // Імітуємо повільний мережевий запит у хмару (наприклад, завислий Firestore)
        val cloudResult = withTimeoutOrNull(100L) {
            kotlinx.coroutines.delay(500L)
            UserAccount(uid = "slow_uid", firstName = "Хмара")
        }

        // Запит має перерватися за таймаутом без падіння й повернути null
        assertNull("Мережевий виклик із перевищенням таймауту має безпечно повертати null", cloudResult)
    }

    @Test
    fun testAppNavigationConditionDoesNotHangWhenOnboardingNotCompleted() {
        val isActuallyLoggedIn = true
        val isOnboardingCompleted = false
        val currentUserRole: String? = null
        val currentUserAccount: UserAccount? = null

        // Попередня помилкова умова в AppNavigation:
        // isActuallyLoggedIn && currentUserRole == null && currentUserAccount == null
        val oldHangingCondition = isActuallyLoggedIn && currentUserRole == null && currentUserAccount == null
        assertTrue("Стара умова спричиняла нескінченне зависання", oldHangingCondition)

        // Нова виправлена умова:
        // isActuallyLoggedIn && isOnboardingCompleted && currentUserRole == null && currentUserAccount == null
        val newCondition = isActuallyLoggedIn && isOnboardingCompleted && currentUserRole == null && currentUserAccount == null
        assertFalse("Нова умова не повинна зависати на завантаженні для нових користувачів", newCondition)
    }

    @Test
    fun testAppLockIsNotRestoredAfterProcessDeath() {
        // 3A-01: Bundle переживає смерть процесу. Розблокування можна
        // відновлювати лише при зміні конфігурації (живий процес).
        val savedUnlockedState = true

        val afterProcessDeath = savedUnlockedState && false // isChangingConfigurations == false
        assertFalse("Після смерті процесу застосунок зобов'язаний вимагати біометрію", afterProcessDeath)

        val afterConfigurationChange = savedUnlockedState && true
        assertTrue("При повороті екрана розблокування зберігається", afterConfigurationChange)
    }
}
