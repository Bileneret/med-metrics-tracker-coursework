package com.bileneret.cycletracker.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.domain.trends.PrePmsAlert
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.FollicularSageBg
import com.bileneret.cycletracker.ui.theme.FollicularSageBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary

/**
 * Картка радара ПМС на головному екрані (DashboardScreen).
 * Попереджає про швидкий наступ лютеїнового спаду (за 2-4 дні до старту циклу)
 * з відображенням очікуваних симптомів на основі ретроспективної історії.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrePmsAlertCard(
    alert: PrePmsAlert,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, FollicularSageBorder.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Заголовок, бейдж і кнопка закриття
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(FollicularSageBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Spa,
                            contentDescription = null,
                            tint = FollicularSageAccent,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Column {
                        Text(
                            text = "Радар ПМС: час сповільнитися",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        val daysText = when (alert.daysUntilExpectedPms) {
                            1 -> "через 1 день"
                            in 2..4 -> "через ${alert.daysUntilExpectedPms} дні"
                            else -> "через ${alert.daysUntilExpectedPms} днів"
                        }
                        Text(
                            text = "Очікується $daysText",
                            style = MaterialTheme.typography.bodySmall,
                            color = FollicularSageAccent
                        )
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Приховати",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Текст клінічної рекомендації
            Text(
                text = alert.advisoryText.ifBlank {
                    "Через 2–3 дні очікується початок лютеїнового спаду. Радимо знизити робоче навантаження, додати магній і спати не менше 8 годин."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                lineHeight = 20.sp
            )

            // Бейджі типових симптомів користувачки
            if (alert.anticipatedSymptoms.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Типові симптоми за вашими минулими циклами:",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        alert.anticipatedSymptoms.forEach { symptom ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(FollicularSageBg.copy(alpha = 0.7f))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = symptom,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = FollicularSageAccent
                                )
                            }
                        }
                    }
                }
            }

            // Кнопка "Зрозуміло"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FollicularSageBg,
                        contentColor = FollicularSageAccent
                    ),
                    border = BorderStroke(1.dp, FollicularSageBorder.copy(alpha = 0.5f)),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(
                        text = "Зрозуміло",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
