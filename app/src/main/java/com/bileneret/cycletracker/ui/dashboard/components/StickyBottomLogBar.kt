package com.bileneret.cycletracker.ui.dashboard.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary

/**
 * Фіксована кнопка швидкого логування (Thumb Zone) у Scaffold(bottomBar).
 * Висота 56 dp, заокруглення 16 dp, відступи 16 dp по горизонталі та 12 dp знизу над navigation bar.
 */
@Composable
fun StickyBottomLogBar(
    isFutureSelected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        // B4B-13: системний navigation bar inset уже застосований зовнішнім Scaffold
        // (NavHost(Modifier.padding(innerPadding))), тому вдруге його не додаємо.
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp)
    ) {
        Surface(
            onClick = onClick,
            enabled = !isFutureSelected,
            shape = RoundedCornerShape(16.dp),
            color = if (isFutureSelected) SurfaceCard.copy(alpha = 0.6f) else SurfaceCard,
            border = BorderStroke(1.dp, SurfaceCardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isFutureSelected) Color(0xFF21262D) else Color(0xFFE5534B).copy(alpha = 0.18f),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = if (isFutureSelected) TextMuted else Color(0xFFFF7B72),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Column {
                        Text(
                            text = if (isFutureSelected) "Лог у майбутньому недоступний" else "Детальний лог дня",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isFutureSelected) TextMuted else TextPrimary,
                            maxLines = 1
                        )
                        Text(
                            text = if (isFutureSelected) "Оберіть сьогоднішню або минулу дату" else "Кровотеча, БТТ, слиз, інтим",
                            fontSize = 11.sp,
                            color = if (isFutureSelected) Color(0xFFFF7B72) else TextSecondary,
                            maxLines = 1
                        )
                    }
                }

                if (!isFutureSelected) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "Відкрити",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
