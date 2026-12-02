package com.bileneret.cycletracker.ui.theme

import androidx.compose.ui.graphics.Color

// ========================================================
// Дизайн-система «Midnight Velvet Slate» (CycleTracker v2.0)
// ========================================================

// 1. Базові поверхні полотна та карток
val CanvasBase = Color(0xFF0D1117)             // Глибокий антрацит (без паразитного свічення AMOLED)
val SurfaceCard = Color(0xFF161B22)            // Матовий графіт для карток
val SurfaceCardBorder = Color(0xFF30363D)      // Контурна обводка карток (1dp)
val SurfaceCardBorderSubtle = Color(0xFF21262D)// Тонкі внутрішні розділювачі
val BorderSubtle = SurfaceCardBorder
val SurfaceSubtle = SurfaceCardBorderSubtle

// 2. Клінічні акценти фаз менструального циклу
val MenstrualRed = Color(0xFFE5534B)           // Суцільна заливка (#E5534B)
val MenstrualRedSoft = Color(0xFFFFA198)       // Пастельний акцент граната
val MenstrualRedBg = Color(0xFF2A1517)         // Фон клітинок менструації
val MenstrualRedBorder = Color(0xFFDA3633)     // Обводка активних клітинок менструації

val FollicularSage = Color(0xFF3A7D6A)         // Шавлієвий зелений (зростання сил та енергії)
val FollicularSageAccent = Color(0xFF7EE787)   // Неоновий м'ятний акцент (#7EE787)
val FollicularSageBg = Color(0xFF1F382E)       // Фон клітинок фолікулярної фази
val FollicularSageBorder = Color(0xFF2EA043)   // Обводка шавлієвих чипів
val TodayGreen = Color(0xFF3FB950)             // Зелений/шавлієвий індикатор "Сьогодні" (#3FB950)

val OvulationAmber = Color(0xFFDDA15E)         // Теплий янтар (вікно фертильності)
val OvulationAmberAccent = Color(0xFFE3B341)   // Золотистий акцент
val OvulationAmberBg = Color(0xFF341F00)       // Темно-янтарний фон
val OvulationAmberBorder = Color(0xFFBD5600)   // Обводка овуляторних чипів

// Бірюзово-блакитна гама Flo Health для вікна фертильності та піку овуляції
val FertilityTurquoise = Color(0xFF38D9A9)         // М'яка бірюза (фертильне вікно)
val FertilityTurquoiseBg = Color(0xFF132E27)       // Напівпрозорий бірюзовий фон
val FertilityTurquoiseBorder = Color(0xFF20C997)   // Обводка фертильного вікна
val OvulationPeakCyan = Color(0xFF388BFD)          // Блакитний пік овуляції (#388BFD)
val OvulationCyan = Color(0xFF388BFD)              // Точка овуляції 4dp (#388BFD)
val OvulationPeakCyanBg = Color(0xFF0E3842)        // Фон піку овуляції

val LutealPlum = Color(0xFF6D597A)             // Приглушена лаванда / слива (ПМС, дбайлива турбота)
val LutealPlumBg = Color(0xFF251E2B)           // Фон лютеїнової фази
val LutealAmber = Color(0xFFD29922)            // Янтарний акцент затримки циклу (#D29922)

val PcosMuted = Color(0xFF588157)              // Сіро-оливковий тон спостереження (СПКЯ / цикли >35 дн)
val MuteSlate = Color(0xFF484F58)              // Сіро-синій тон заглушки (Режим тиші 24 год)

// 3. Індикатори системи, мережі та кнопок
val AccentBlue = Color(0xFF58A6FF)             // Інформаційний синій
val AccentBlueDark = Color(0xFF0D2847)         // Фон синіх бейджів
val AccentBlueBorder = Color(0xFF1F6FEB)       // Обводка синіх бейджів
val WarningAmber = Color(0xFFF0883E)           // Попередження

// 4. Кольори тексту
val TextPrimary = Color(0xFFF0F6FC)            // Основний контрастний текст
val TextSecondary = Color(0xFF8B949E)          // Вторинний сірий текст
// B9-14: #6E7681 давав 3.77:1 на SurfaceCard і 4.12:1 на CanvasBase — нижче WCAG AA.
// Для дрібних підписів (12sp) використовуємо #8B949E з контрастом 5.62:1 / 6.15:1.
val TextMuted = Color(0xFF8B949E)              // Приглушені підписи та таймстемпи (AA)

// 5. Додаткові ролі M3 (непрозорі контейнери для темної теми)
val SurfaceContainerLowest = CanvasBase        // Найнижчий рівень поверхні
val SurfaceContainerLow = SurfaceCard          // Картки
val SurfaceContainer = Color(0xFF1C2129)       // BottomSheet, Snackbar, DropdownMenu
val SurfaceContainerHigh = SurfaceCardBorderSubtle // DatePicker, NavigationBar
val Scrim = Color(0xCC000000)                  // Затемнення під діалогами

// ========================================================
// Зворотна сумісність з компонентами v1
// ========================================================
val FloBackground = CanvasBase
val FloSurface = SurfaceCard
val FloSurfaceVariant = SurfaceCardBorderSubtle
val FloSurfaceHigh = SurfaceCardBorder

val FloPeriodRed = MenstrualRed
val FloPeriodRedSoft = MenstrualRedSoft
val FloOvulationYellow = OvulationAmber
val FloOvulationGold = OvulationAmberAccent
val FloFollicularViolet = FollicularSage
val FloLutealCoral = LutealPlum

val FloWaterBlue = AccentBlue
val FloCoffeeBrown = Color(0xFFD7CCC8)
val FloPillGreen = FollicularSageAccent
val FloHeartPink = Color(0xFFF06292)

val FloTextPrimary = TextPrimary
val FloTextSecondary = TextSecondary
val FloDivider = SurfaceCardBorderSubtle
