package com.bileneret.cycletracker.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Палітра Midnight Velvet Slate для темної теми.
 *
 * B9-10/B9-11: усі ролі M3 задані явно, контейнери (*Container) — непрозорі.
 * Напівпрозорі кольори в ролях заборонені: на них накладаються state layer'и та tonal elevation.
 */
private val FloDarkColorScheme = darkColorScheme(
    primary = MenstrualRed,
    // B9-13: темний текст на червоному — 5.11:1 (WCAG AA) замість 3.40:1 у майже білого.
    onPrimary = CanvasBase,
    primaryContainer = Color(0xFF3A1B1E),
    onPrimaryContainer = MenstrualRedSoft,

    secondary = OvulationAmber,
    onSecondary = CanvasBase,
    secondaryContainer = Color(0xFF3A2A12),
    onSecondaryContainer = OvulationAmberAccent,

    tertiary = FollicularSage,
    onTertiary = CanvasBase,
    tertiaryContainer = FollicularSageBg,
    onTertiaryContainer = FollicularSageAccent,

    // B9-10: деструктивні дії мають бути брендовим червоним, а не пастельним M3.
    error = MenstrualRed,
    onError = CanvasBase,
    errorContainer = MenstrualRedBg,
    onErrorContainer = MenstrualRedSoft,

    background = CanvasBase,
    onBackground = TextPrimary,

    surface = SurfaceCard,
    onSurface = TextPrimary,

    surfaceVariant = SurfaceCardBorderSubtle,
    onSurfaceVariant = TextSecondary,

    // B9-10: без цих ролей BottomSheet/Snackbar/DatePicker отримували фіолетовий baseline M3.
    surfaceContainerLowest = SurfaceContainerLowest,
    surfaceContainerLow = SurfaceContainerLow,
    surfaceContainer = SurfaceContainer,
    surfaceContainerHigh = SurfaceContainerHigh,
    surfaceContainerHighest = SurfaceCardBorder,

    outline = SurfaceCardBorder,
    outlineVariant = SurfaceCardBorderSubtle,

    inverseSurface = TextPrimary,
    inverseOnSurface = CanvasBase,
    inversePrimary = MenstrualRedSoft,

    scrim = Scrim
)

/**
 * Безпечно дістає Activity з ланцюжка ContextWrapper
 * (діалоги та preview обгортають контекст і ламають прямий `context as Activity`).
 */
private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

@Suppress("DEPRECATION")
@Composable
fun CycleTrackerTheme(
    darkTheme: Boolean = true, // За замовчуванням завжди темна тема Flo
    dynamicColor: Boolean = false, // Вимикаємо динамічні кольори для збереження строгого авторського стилю Flo
    content: @Composable () -> Unit
) {
    val colorScheme = FloDarkColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect

            // B9-12: statusBarColor/navigationBarColor deprecated і no-op на Android 15+.
            // На API 35+ колір барів задається edge-to-edge контентом; присвоєння не робимо.
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                window.statusBarColor = colorScheme.background.toArgb()
                window.navigationBarColor = colorScheme.background.toArgb()
            }

            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = false
            insetsController.isAppearanceLightNavigationBars = false
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
