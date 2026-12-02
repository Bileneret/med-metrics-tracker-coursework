package com.bileneret.cycletracker.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import com.bileneret.cycletracker.ui.partner.DayInfoCard
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import com.bileneret.cycletracker.ui.theme.MenstrualRedBorder
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.data.SupportAction
import com.bileneret.cycletracker.ui.partner.WellbeingChipsGrid
import com.bileneret.cycletracker.ui.theme.BorderSubtle
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.LutealAmber
import com.bileneret.cycletracker.ui.theme.LutealPlum
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.MenstrualRedSoft
import com.bileneret.cycletracker.ui.theme.MuteSlate
import com.bileneret.cycletracker.ui.theme.OvulationAmber
import com.bileneret.cycletracker.ui.theme.OvulationCyan
import com.bileneret.cycletracker.ui.theme.PcosMuted
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorderSubtle
import com.bileneret.cycletracker.ui.theme.SurfaceSubtle
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.triggerClick
import androidx.compose.ui.platform.testTag
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.ui.MonthlyCalendarView
import com.bileneret.cycletracker.ui.partner.PartnerSettingsSheet
import com.bileneret.cycletracker.viewmodel.HIDDEN_PHASE_TEXT
import com.bileneret.cycletracker.viewmodel.PartnerUiState
import com.bileneret.cycletracker.viewmodel.PartnerViewModel
import com.bileneret.cycletracker.viewmodel.PartnerWellbeingSummary
import java.time.LocalDate
import java.time.YearMonth

/**
 * Screen 2 — Partner Care Dashboard («Турбота без здогадок»)
 * Повна реалізація за специфікацією Midnight Velvet Slate (Page 3):
 * - Індикатор зв'язку з партнеркою
 * - The Cycle Dial (155dp) в акцентному кольорі фази або MuteSlate при 24h Mute
 * - Картка «Стан партнерки» із зеленим акцентним бордером (#2EA043)
 * - Контекстна порада емпатії (💡 Як підтримати прямо зараз)
 * - Сітка з 6 практичних дій турботи з можливістю надіслати нотатку до 80 символів
 * - Двостороння реакція без почуття провини
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun PartnerDashboardScreen(
    viewModel: PartnerViewModel,
    pairId: String,
    currentUid: String,
    currentUserName: String,
    showCalendarSheet: Boolean = false,
    onDismissCalendarSheet: () -> Unit = {},
    showSettingsSheet: Boolean = false,
    onDismissSettingsSheet: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()

    // B4B-11: вибір дати в календарі партнера робочий — зберігаємо обраний день і показуємо його статус.
    var selectedCalendarDate by rememberSaveable { mutableStateOf(LocalDate.now()) }

    LaunchedEffect(pairId, currentUid) {
        viewModel.loadInitialState(pairId, currentUid)
    }

    val pullRefreshState = rememberPullRefreshState(
        refreshing = isRefreshing,
        onRefresh = { viewModel.refreshNow() }
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pullRefresh(pullRefreshState)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
                // СЛОТ 0: помилка завантаження/підтвердження допомоги (B5-P2-13)
                uiState.errorMessage?.let { message ->
                    PartnerErrorBanner(
                        message = message,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("partner_error_banner")
                    )
                }

                // СЛОТ 2: Mute Banner (лише при isEmergencyMute)
                AnimatedVisibility(visible = uiState.isEmergencyMute) {
                    MuteBannerCard(
                        partnerName = uiState.partnerFirstName,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // СЛОТ 3: Hero DayInfoCard
                if (!uiState.isEmergencyMute) {
                    if (uiState.isLoading && uiState.partnerAccount == null) {
                        // Fail-closed: до завантаження політики не показуємо «День 1 / Фолікулярна».
                        PartnerLoadingCard(modifier = Modifier.fillMaxWidth())
                    } else {
                        DayInfoCard(
                            uiState = uiState,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // СЛОТ 5: WellbeingChipsGrid
                WellbeingChipsGrid(
                    partnerName = uiState.partnerFirstName,
                    wellbeing = uiState.wellbeing,
                    bbtReading = uiState.bbtReading,
                    sleepHours = uiState.sleepHours,
                    // Fail-closed: без завантаженої політики не підставляємо дозвільний дефолт.
                    sharingPolicy = uiState.partnerAccount?.sharingPolicy ?: SharingPolicy.failClosed(),
                    isDataHidden = uiState.isWellbeingHidden || uiState.isEmergencyMute,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            PullRefreshIndicator(
                refreshing = isRefreshing,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = SurfaceCard,
                contentColor = OvulationCyan
            )
        }

        // Календарна шторка
        if (showCalendarSheet) {
            ModalBottomSheet(
                onDismissRequest = onDismissCalendarSheet,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = SurfaceCard,
                modifier = Modifier.testTag("calendar_bottom_sheet")
            ) {
                Column {
                    MonthlyCalendarView(
                        selectedDate = selectedCalendarDate,
                        today = LocalDate.now(),
                        calendarMarkup = uiState.calendarMarkup,
                        // B5-P0-02: за прихованої фази прогноз не передається календарю.
                        prediction = if (uiState.isPhaseShared) uiState.prediction else null,
                        onDateSelected = { selectedCalendarDate = it },
                        isPartnerMode = true,
                        minDisplayMonth = YearMonth.now(),
                        maxDisplayMonth = YearMonth.now().plusMonths(1)
                    )
                    PartnerCalendarDayStatus(
                        selectedDate = selectedCalendarDate,
                        uiState = uiState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Шторка налаштувань стилю
        if (showSettingsSheet) {
            PartnerSettingsSheet(
                currentStyle = uiState.dashboardStyle,
                onStyleSelected = { style ->
                    viewModel.setDashboardStyle(style)
                    onDismissSettingsSheet()
                },
                onDismiss = onDismissSettingsSheet
            )
        }
    }

/** Окремий composable для банера режиму тиші. */
@Composable
private fun MuteBannerCard(
    partnerName: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF1E1E28),
        border = BorderStroke(1.dp, MuteSlate),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "🔕", fontSize = 22.sp)
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = "Режим тиші",
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    fontSize = 13.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$partnerName увімкнула тимчасовий спокій. Дані приховані.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

/** Банер помилки завантаження/підтвердження допомоги (B5-P2-13). */
@Composable
private fun PartnerErrorBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MenstrualRed.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, MenstrualRed.copy(alpha = 0.4f)),
        modifier = modifier
    ) {
        Text(
            text = "⚠️ $message",
            fontSize = 12.sp,
            color = MenstrualRedSoft,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

/**
 * Fail-closed скелетон до завантаження профілю/політики (B5-P0-04, B5-P3-06).
 * Навмисно не показує ні дня циклу, ні фази.
 */
@Composable
private fun PartnerLoadingCard(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.testTag("partner_loading_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Завантажуємо дані партнерки…",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Поки профіль і налаштування приватності не отримано, дані циклу не відображаються.",
                fontSize = 12.sp,
                color = TextSecondary,
                lineHeight = 17.sp
            )
        }
    }
}

/** Статус обраного в календарі дня (B4B-11) з урахуванням політики приватності. */
@Composable
private fun PartnerCalendarDayStatus(
    selectedDate: LocalDate,
    uiState: PartnerUiState,
    modifier: Modifier = Modifier
) {
    val statusText = when {
        !uiState.isPhaseShared -> HIDDEN_PHASE_TEXT
        selectedDate in uiState.calendarMarkup.loggedPeriodDates -> "Позначена менструація"
        selectedDate in uiState.calendarMarkup.ovulationDates -> "Прогноз овуляції"
        selectedDate in uiState.calendarMarkup.fertileDates -> "Фертильний день (прогноз)"
        selectedDate in uiState.calendarMarkup.predictedPeriodDates -> "Прогноз менструації"
        else -> "Немає позначок і прогнозів"
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SurfaceSubtle,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.testTag("partner_calendar_day_status")
    ) {
        Text(
            text = "${selectedDate.dayOfMonth}.${selectedDate.monthValue}: $statusText",
            fontSize = 12.sp,
            color = if (!uiState.isPhaseShared) TextMuted else TextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

