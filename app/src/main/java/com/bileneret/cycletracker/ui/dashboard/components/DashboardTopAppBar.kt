package com.bileneret.cycletracker.ui.dashboard.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.ui.dashboard.state.TopBarState
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.WarningAmber

/**
 * Верхній бар Dashboard 2.0 (TopAppBar):
 * Висота 48 dp:
 * - Зліва: статус зв'язування з партнером (пульсуюча зелена точка #7EE787 або «Офлайн-режим»)
 * - По центру: місяць і рік (14sp SemiBold #F0F6FC)
 * - Справа: виклик календаря (48x48 dp) та аватар профілю / перехід у налаштування (48x48 dp)
 */
@Composable
fun DashboardTopAppBar(
    state: TopBarState,
    onOpenCalendar: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    syncErrorCount: Int = 0,
    onOpenSyncStatus: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dotAlpha = if (state.isPaired) {
        val infiniteTransition = rememberInfiniteTransition(label = "pulse_transition")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_alpha"
        )
        alpha
    } else {
        1.0f
    }

    Surface(
        color = CanvasBase,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Зліва: статус зв'язування
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (state.isPaired) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(FollicularSageAccent.copy(alpha = dotAlpha))
                    )
                    Text(
                        text = if (state.partnerName.isNotBlank()) state.partnerName else "У парі ❤️",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(TextMuted)
                    )
                    Text(
                        text = "Офлайн-режим",
                        fontSize = 12.sp,
                        color = TextMuted,
                        maxLines = 1
                    )
                }
            }

            // По центру: Місяць і Рік
            Text(
                text = state.monthYearTitle,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                maxLines = 1
            )

            // Справа: Календар і Профіль / Налаштування (48×48 dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.weight(1f)
            ) {
                // B4B-09: бейдж помилок синхронізації — точка входу в SyncStatusDialog.
                if (syncErrorCount > 0 && onOpenSyncStatus != null) {
                    Surface(
                        onClick = onOpenSyncStatus,
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF3A1D0B),
                        border = BorderStroke(1.dp, WarningAmber),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .height(26.dp)
                    ) {
                        Text(
                            text = "⚠ $syncErrorCount",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = WarningAmber,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onOpenCalendar,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DateRange,
                        contentDescription = "Календар",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (onOpenSettings != null) {
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Налаштування",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
