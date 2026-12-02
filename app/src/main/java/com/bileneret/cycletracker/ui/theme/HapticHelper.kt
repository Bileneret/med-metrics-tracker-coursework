package com.bileneret.cycletracker.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Глобальна функція тактильного відгуку (Haptic Feedback)
 * для всіх кнопок, перемикачів і лічильників.
 */
@Composable
fun rememberAppHaptic(): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) {
        {
            // Легкий tap-відгук, а не довге натискання.
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
}

/**
 * Легкий тактильний клац для звичайних натискань.
 * B9-15: TextHandleMove семантично відповідає tap-haptics Android 12+,
 * тоді як LongPress помилково відчувався як довге натискання.
 */
fun HapticFeedback.triggerClick() {
    performHapticFeedback(HapticFeedbackType.TextHandleMove)
}

/** Одиночний акцентний тактильний імпульс успіху/підтвердження. */
fun HapticFeedback.triggerSuccess() {
    performHapticFeedback(HapticFeedbackType.LongPress)
}

/**
 * Подвійний акцентний імпульс попередження.
 *
 * B9-15: функція більше не suspend і не містить delay(120) — бізнес-дія
 * (наприклад, надсилання SOS-сигналу) не повинна чекати на тактильний відгук.
 */
fun HapticFeedback.triggerWarningDouble() {
    performHapticFeedback(HapticFeedbackType.LongPress)
    performHapticFeedback(HapticFeedbackType.LongPress)
}
