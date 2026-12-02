package com.bileneret.cycletracker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.ui.theme.BorderSubtle
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceSubtle
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.viewmodel.PairingViewModel
import kotlinx.coroutines.delay

/**
 * Діалог керування приватністю («Шлюз приватності»):
 * - Екстрений режим тиші на 24 години (повна ізоляція від партнера).
 * - Гранулярна матриця шерингу даних партнеру.
 * - Картка «Що бачить партнер» — лише реально увімкнені категорії.
 *
 * Матриця жорстко відповідає [SharingPolicy] і `DailyDocument.serializeSharedJson`
 * (3B-01/3B-02): підпис перемикача ↔ прапорець ↔ передаване поле.
 */
@Composable
fun PrivacyManagementDialog(
    userAccount: UserAccount?,
    pairingViewModel: PairingViewModel,
    currentServerTimeMillis: () -> Long = { System.currentTimeMillis() },
    onDismiss: () -> Unit
) {
    if (userAccount == null) return

    // 3B-15: політика синхронізується з актуальним профілем із репозиторію.
    var currentPolicy by remember(userAccount.uid, userAccount.sharingPolicy) {
        mutableStateOf(userAccount.sharingPolicy)
    }

    // 3B-04: Emergency Mute рахується за СЕРВЕРНИМ часом і тікає, поки діалог відкритий.
    val serverTimeSource = rememberUpdatedState(currentServerTimeMillis)
    var serverNow by remember { mutableLongStateOf(currentServerTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            serverNow = serverTimeSource.value()
            delay(MUTE_COUNTDOWN_TICK_MS)
        }
    }

    val isMuted = currentPolicy.isEmergencyMuteActive(serverNow)
    val isSoloMode = userAccount.pairId.isNullOrBlank() || userAccount.pairId == "null"
    val togglesEnabled = !isMuted && !isSoloMode

    fun persistPolicy(updated: SharingPolicy) {
        currentPolicy = updated
        // 3B-15: зберігаємо через ViewModel, який застосовує політику до останньої версії профілю.
        pairingViewModel.updateSharingPolicy(userAccount, updated)
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .padding(horizontal = 4.dp)
                .border(1.dp, BorderSubtle, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Заголовок із кнопкою закриття
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = FollicularSage,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Шлюз приватності",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Закрити",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (isSoloMode) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceSubtle,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = Color(0xFF8B949E),
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Партнер не прив'язаний • Соло-режим (синхронізація вимкнена)",
                                fontSize = 12.sp,
                                color = Color(0xFF8B949E)
                            )
                        }
                    }
                }

                // 1. КАРТКА ЕКСТРЕНОГО РЕЖИМУ ТИШІ (24-Hour Silence Mute)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isMuted) Color(0xFF251317) else SurfaceSubtle,
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, if (isMuted) MenstrualRed else BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.NotificationsOff,
                                    contentDescription = null,
                                    tint = if (isMuted) MenstrualRed else Color(0xFF8B949E),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isMuted) "Режим тиші АКТИВНИЙ" else "Екстрений режим тиші (24 год)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isMuted) MenstrualRed else TextPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isMuted) {
                                    val muteUntil = currentPolicy.emergencyMuteUntil
                                    val remainingMillis = (muteUntil - serverNow).coerceAtLeast(0L)
                                    val remainingHours = remainingMillis / (1000 * 3600)
                                    val remainingMinutes = (remainingMillis % (1000 * 3600)) / (1000 * 60)
                                    val timeStr = java.time.Instant.ofEpochMilli(muteUntil)
                                        .atZone(java.time.ZoneId.systemDefault())
                                        .format(
                                            java.time.format.DateTimeFormatter.ofPattern(
                                                "d MMMM, HH:mm",
                                                java.util.Locale.forLanguageTag("uk")
                                            )
                                        )
                                    "Дані приховані режимом тиші до $timeStr (залишилось ${remainingHours} год ${remainingMinutes} хв)"
                                } else {
                                    "Приховує всі показники та фазу циклу від партнера на 24 години"
                                },
                                fontSize = 10.sp,
                                color = TextSecondary,
                                lineHeight = 14.sp
                            )
                        }
                        Switch(
                            checked = isMuted,
                            enabled = !isSoloMode,
                            onCheckedChange = { mute ->
                                // 3B-04: не використовуємо локальний годинник — лише серверну шкалу.
                                val newUntil = if (mute) {
                                    serverTimeSource.value() + 24 * 3600 * 1000L
                                } else {
                                    0L
                                }
                                persistPolicy(currentPolicy.copy(emergencyMuteUntil = newUntil))
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MenstrualRed,
                                uncheckedThumbColor = Color(0xFF8B949E),
                                uncheckedTrackColor = Color(0xFF21262D),
                                uncheckedBorderColor = Color(0xFF484F58)
                            ),
                            modifier = Modifier.scale(0.82f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // 2. ГРАНУЛЯРНА МАТРИЦЯ ШЛЮЗУ ПРИВАТНОСТІ
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceSubtle)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Шлюз приватності (що бачить партнер)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = FollicularSage,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isMuted) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Заблоковано",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MenstrualRed,
                                softWrap = false,
                                modifier = Modifier.wrapContentWidth()
                            )
                        } else if (isSoloMode) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Партнер не прив'язаний",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF8B949E),
                                softWrap = false,
                                modifier = Modifier.wrapContentWidth()
                            )
                        }
                    }
                    if (isMuted) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Шлюз тимчасово вимкнений через активний режим тиші",
                            fontSize = 10.sp,
                            color = TextSecondary
                        )
                    } else if (isSoloMode) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Шлюз неактивний: партнер не прив'язаний до акаунта",
                            fontSize = 10.sp,
                            color = TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (!togglesEnabled) Modifier.alpha(0.38f) else Modifier)
                    ) {
                        // 1. Фаза циклу та прогноз -> sharePhase
                        PrivacyToggleItem(
                            icon = Icons.Default.WaterDrop,
                            title = "Фаза циклу та прогноз",
                            subtitle = "Поточний день, назва фази та дні менструації",
                            checked = currentPolicy.sharePhase,
                            enabled = togglesEnabled,
                            onCheckedChange = { value ->
                                persistPolicy(currentPolicy.withPhaseSharing(value))
                            }
                        )

                        // 2. Рівень енергії та сон -> shareEnergy + shareSleep
                        PrivacyToggleItem(
                            icon = Icons.Default.Bolt,
                            title = "Рівень енергії та сон",
                            subtitle = "Батарейка сил, втомлюваність і хвилини сну",
                            checked = currentPolicy.shareEnergy || currentPolicy.shareSleep,
                            enabled = togglesEnabled,
                            onCheckedChange = { value ->
                                persistPolicy(currentPolicy.withEnergyAndSleepSharing(value))
                            }
                        )

                        // 3. Симптоми та дискомфорт -> sharePain + shareSymptoms
                        PrivacyToggleItem(
                            icon = Icons.Default.FavoriteBorder,
                            title = "Симптоми та дискомфорт",
                            subtitle = "Спазми, головний біль, загальне самопочуття та теги",
                            checked = currentPolicy.sharePain || currentPolicy.shareSymptoms,
                            enabled = togglesEnabled,
                            onCheckedChange = { value ->
                                persistPolicy(currentPolicy.withSymptomsSharing(value))
                            }
                        )

                        // 4. Настрій та емоції -> shareMood (окремий чесний перемикач)
                        PrivacyToggleItem(
                            icon = Icons.Default.Mood,
                            title = "Настрій та емоції",
                            subtitle = "Емоційний фон і перепади настрою",
                            checked = currentPolicy.shareMood,
                            enabled = togglesEnabled,
                            onCheckedChange = { value ->
                                persistPolicy(currentPolicy.withMoodSharing(value))
                            }
                        )

                        // 5. Приймання таблеток і КОК -> sharePills
                        PrivacyToggleItem(
                            icon = Icons.Default.Medication,
                            title = "Приймання таблеток і КОК",
                            subtitle = "Факт і час приймання таблеток і контрацепції",
                            checked = currentPolicy.sharePills,
                            enabled = togglesEnabled,
                            onCheckedChange = { value ->
                                persistPolicy(currentPolicy.withPillsSharing(value))
                            }
                        )

                        // 6. Вода та звички -> shareHabits (НЕ shareSymptoms!)
                        PrivacyToggleItem(
                            icon = Icons.Default.Opacity,
                            title = "Вода та звички",
                            subtitle = "Лічильник випитої води та кави",
                            checked = currentPolicy.shareHabits,
                            enabled = togglesEnabled,
                            onCheckedChange = { value ->
                                persistPolicy(currentPolicy.withHabitsSharing(value))
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 3. КАРТКА «ЩО БАЧИТЬ ПАРТНЕР» — лише реально увімкнені категорії
                val visibleCategories = currentPolicy.enabledPartnerCategories()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceSubtle,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Що бачить партнер",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = when {
                                isMuted -> "Дані приховані режимом тиші"
                                isSoloMode -> "Партнер не прив'язаний — дані нікому не передаються"
                                visibleCategories.isEmpty() -> "Партнер не отримує дані: всі категорії вимкнені"
                                else -> visibleCategories.joinToString(", ")
                            },
                            fontSize = 10.sp,
                            color = if (isMuted) MenstrualRed else TextSecondary,
                            lineHeight = 14.sp
                        )
                    }
                }
            }
        }
    }
}

/** Період оновлення зворотного відліку режиму тиші (3B-04). */
private const val MUTE_COUNTDOWN_TICK_MS = 30_000L

@Composable
private fun PrivacyToggleItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xFF8B949E),
                modifier = Modifier.size(18.dp)
            )
            Column {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    fontSize = 9.5.sp,
                    color = TextSecondary,
                    lineHeight = 12.sp
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = FollicularSage,
                uncheckedThumbColor = Color(0xFF8B949E),
                uncheckedTrackColor = Color(0xFF21262D),
                uncheckedBorderColor = Color(0xFF484F58)
            ),
            modifier = Modifier.scale(0.78f)
        )
    }
}

// ---------------------------------------------------------------------------
// Чисті (тестовані) операції над політикою: один підпис UI ↔ один набір прапорців.
// ---------------------------------------------------------------------------

/** Перемикач «Фаза циклу та прогноз» керує лише `sharePhase`. */
internal fun SharingPolicy.withPhaseSharing(value: Boolean): SharingPolicy =
    copy(sharePhase = value)

/** Перемикач «Рівень енергії та сон» керує `shareEnergy` і `shareSleep` разом. */
internal fun SharingPolicy.withEnergyAndSleepSharing(value: Boolean): SharingPolicy =
    copy(shareEnergy = value, shareSleep = value)

/**
 * Перемикач «Симптоми та дискомфорт» керує `sharePain` і `shareSymptoms`.
 * Вимкнення має скинути ОБИДВА прапорці, інакше symptoms продовжують витікати партнеру.
 */
internal fun SharingPolicy.withSymptomsSharing(value: Boolean): SharingPolicy =
    copy(sharePain = value, shareSymptoms = value)

/** Перемикач «Настрій та емоції» керує лише `shareMood`. */
internal fun SharingPolicy.withMoodSharing(value: Boolean): SharingPolicy =
    copy(shareMood = value)

/** Перемикач «Приймання таблеток і КОК» керує лише `sharePills`. */
internal fun SharingPolicy.withPillsSharing(value: Boolean): SharingPolicy =
    copy(sharePills = value)

/**
 * Перемикач «Вода та звички» керує `shareHabits` і НЕ чіпає `shareSymptoms`
 * (3B-01: раніше ввімкнення води розкривало всі симптоми партнеру).
 */
internal fun SharingPolicy.withHabitsSharing(value: Boolean): SharingPolicy =
    copy(shareHabits = value)

/**
 * Людиночитний список категорій, які реально передаються партнеру.
 * Використовується карткою «Що бачить партнер» (3B-02).
 */
internal fun SharingPolicy.enabledPartnerCategories(): List<String> = buildList {
    if (sharePhase) add("Фаза циклу та прогноз")
    if (shareEnergy) add("Рівень енергії")
    if (shareSleep) add("Сон")
    if (sharePain) add("Біль і дискомфорт")
    if (shareSymptoms) add("Симптоми")
    if (shareMood) add("Настрій та емоції")
    if (sharePills) add("Приймання таблеток і КОК")
    if (shareHabits) add("Вода та звички")
}
