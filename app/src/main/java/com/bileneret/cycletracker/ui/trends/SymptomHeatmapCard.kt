package com.bileneret.cycletracker.ui.trends

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.domain.trends.SymptomPhaseFrequency
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.MenstrualRedSoft
import com.bileneret.cycletracker.ui.theme.OvulationAmber
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorderSubtle
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary

/**
 * Картка теплової карти розподілу симптомів за 4 клінічними фазами циклу.
 * Рядки — топ-6 симптомів за частотою прояву.
 * Стовпці — Менструальна, Фолікулярна, Овуляторна, Лютеїнова фази.
 */
@Composable
fun SymptomHeatmapCard(
    frequencies: List<SymptomPhaseFrequency>,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Заголовок картки
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Матриця симптомів",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Розподіл за 4 фазами циклу",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Text(
                    text = "Дні",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FollicularSageAccent
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (frequencies.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Поки немає відзначених симптомів в історії.\nЗаповнюйте щоденні нотатки для побудови карти.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                // Топ-6 частих симптомів
                val topSymptoms = frequencies.take(6)

                // Шапка таблиці (колонки)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Симптом",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier.width(128.dp)
                    )
                    PhaseHeaderCell(title = "Менстр.", emoji = "🩸", modifier = Modifier.weight(1f))
                    PhaseHeaderCell(title = "Фолік.", emoji = "🌒", modifier = Modifier.weight(1f))
                    PhaseHeaderCell(title = "Овуляц.", emoji = "✨", modifier = Modifier.weight(1f))
                    PhaseHeaderCell(title = "Лютеїн.", emoji = "🌙", modifier = Modifier.weight(1f))
                }

                HorizontalDivider(color = SurfaceCardBorderSubtle)
                Spacer(modifier = Modifier.height(8.dp))

                topSymptoms.forEach { item ->
                    val maxVal = maxOf(item.menstrualCount, item.follicularCount, item.ovulatoryCount, item.lutealCount, 1)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.symptomName,
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .width(128.dp)
                                .padding(end = 4.dp)
                        )

                        // Клітинка менструальної фази (шляхетний м'який коралово-рожевий)
                        HeatmapCell(
                            count = item.menstrualCount,
                            maxCount = maxVal,
                            baseColor = Color(0xFFE06C75),
                            description = "Менструальна фаза, ${item.symptomName}: ${item.menstrualCount} дн.",
                            modifier = Modifier.weight(1f)
                        )

                        // Клітинка фолікулярної фази (спокійний шавлієвий)
                        HeatmapCell(
                            count = item.follicularCount,
                            maxCount = maxVal,
                            baseColor = FollicularSageAccent,
                            description = "Фолікулярна фаза, ${item.symptomName}: ${item.follicularCount} дн.",
                            modifier = Modifier.weight(1f)
                        )

                        // Клітинка овуляторної фази (м'який янтар)
                        HeatmapCell(
                            count = item.ovulatoryCount,
                            maxCount = maxVal,
                            baseColor = Color(0xFFE5C07B),
                            description = "Овуляторна фаза, ${item.symptomName}: ${item.ovulatoryCount} дн.",
                            modifier = Modifier.weight(1f)
                        )

                        // Клітинка лютеїнової фази (шляхетна лаванда)
                        HeatmapCell(
                            count = item.lutealCount,
                            maxCount = maxVal,
                            baseColor = Color(0xFFC678DD),
                            description = "Лютеїнова фаза, ${item.symptomName}: ${item.lutealCount} дн.",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = SurfaceCardBorderSubtle)
                Spacer(modifier = Modifier.height(8.dp))

                // Підказка легенди відповідає фактичній кодифікації клітинок:
                // у клітинці число днів, колір нормалізовано за максимумом цього рядка (B8A-15)
                Text(
                    text = "У клітинці — число днів із симптомом. Колір — відносно найчастішого дня цього симптому, а не відсоток за фазою.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                // Дні поза межами відомих циклів не мають достовірної фази:
                // попереджаємо, щоб матриця не читалася як точний фазовий профіль (B8A-16)
                Text(
                    text = "Фаза визначається за найближчим стартом циклу: дні до першого та після останнього відомого старту віднесено умовно.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted.copy(alpha = 0.8f),
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun PhaseHeaderCell(
    title: String,
    emoji: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = emoji, fontSize = 12.sp)
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary,
            fontSize = 10.sp,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun HeatmapCell(
    count: Int,
    maxCount: Int,
    baseColor: Color,
    description: String,
    modifier: Modifier = Modifier
) {
    val alpha = if (count > 0) {
        (0.12f + 0.73f * (count.toFloat() / maxCount.toFloat())).coerceIn(0.12f, 0.85f)
    } else 0f

    val backgroundColor = if (count > 0) baseColor.copy(alpha = alpha) else Color.Transparent

    Box(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(backgroundColor)
            .border(
                width = 0.5.dp,
                color = if (count > 0) baseColor.copy(alpha = 0.4f) else SurfaceCardBorderSubtle,
                shape = RoundedCornerShape(6.dp)
            )
            // Колір — не єдиний носій сенсу: клітинка читається TalkBack (B8A-18)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (count > 0) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (alpha > 0.4f) TextPrimary else TextSecondary,
                fontSize = 12.sp
            )
        } else {
            Text(
                text = "—",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted.copy(alpha = 0.5f),
                fontSize = 11.sp
            )
        }
    }
}
