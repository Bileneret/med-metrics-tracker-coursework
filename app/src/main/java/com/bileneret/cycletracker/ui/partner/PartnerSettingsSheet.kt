package com.bileneret.cycletracker.ui.partner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.data.PartnerDashboardStyle
import com.bileneret.cycletracker.ui.theme.BorderSubtle
import com.bileneret.cycletracker.ui.theme.OvulationCyan
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceSubtle
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartnerSettingsSheet(
    currentStyle: PartnerDashboardStyle,
    onStyleSelected: (PartnerDashboardStyle) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Стиль відображення поради",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Обери, як читати пораду дня — зрозумілою мовою або з медичними подробицями.",
                fontSize = 13.sp,
                color = TextSecondary
            )

            listOf(
                PartnerDashboardStyle.LIFESTYLE to ("Лайфстайл" to "Практичні побутові підказки"),
                PartnerDashboardStyle.CLINICAL to ("Клінічний" to "Гормональний контекст і біохімія")
            ).forEach { (style, pair) ->
                val (title, subtitle) = pair
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (currentStyle == style) OvulationCyan.copy(alpha = 0.12f) else SurfaceSubtle,
                    border = BorderStroke(
                        width = if (currentStyle == style) 1.5.dp else 1.dp,
                        color = if (currentStyle == style) OvulationCyan else BorderSubtle
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onStyleSelected(style) }
                        .testTag("style_option_${style.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        RadioButton(
                            selected = currentStyle == style,
                            onClick = { onStyleSelected(style) },
                            colors = RadioButtonDefaults.colors(selectedColor = OvulationCyan)
                        )
                        Column {
                            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Text(text = subtitle, fontSize = 12.sp, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}
