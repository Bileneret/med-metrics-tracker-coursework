package com.bileneret.cycletracker.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import com.bileneret.cycletracker.ui.dashboard.state.TrackPosition
import com.bileneret.cycletracker.ui.theme.FloTextPrimary

/**
 * Єдина вертикальна іконка батареї.
 * fillFraction: 1.0f (Повна), 0.5f (Половина), 0.2f (Майже порожня).
 */
@Composable
fun VerticalEnergyBatteryIcon(
    fillFraction: Float,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = 1.5.dp.toPx()
        val corner = 2.dp.toPx()

        // Клема зверху по центру
        val capWidth = w * 0.44f
        val capHeight = h * 0.12f
        val capLeft = (w - capWidth) / 2f
        val capTop = 0f
        drawRoundRect(
            color = tint,
            topLeft = Offset(capLeft, capTop),
            size = Size(capWidth, capHeight),
            cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
        )

        // Тіло батарейки
        val bodyTop = capHeight + 1.dp.toPx()
        val bodyWidth = w * 0.85f
        val bodyHeight = h - bodyTop
        val bodyLeft = (w - bodyWidth) / 2f

        drawRoundRect(
            color = tint,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = stroke)
        )

        // Внутрішнє заповнення знизу вгору
        if (fillFraction > 0.05f) {
            val innerPadding = stroke + 1.dp.toPx()
            val maxInnerHeight = bodyHeight - innerPadding * 2
            val innerWidth = bodyWidth - innerPadding * 2
            val innerHeight = maxInnerHeight * fillFraction.coerceIn(0f, 1f)
            val fillTop = bodyTop + bodyHeight - innerPadding - innerHeight
            val fillLeft = bodyLeft + innerPadding

            drawRoundRect(
                color = tint,
                topLeft = Offset(fillLeft, fillTop),
                size = Size(innerWidth, innerHeight),
                cornerRadius = CornerRadius(1.dp.toPx(), 1.dp.toPx())
            )
        }
    }
}

/**
 * Відображення іконки енергії та підпису до неї в єдиному стилі.
 */
@Composable
fun EnergyIndicator(
    energyLevel: String,
    modifier: Modifier = Modifier
) {
    when (energyLevel) {
        "LIGHTNING" -> {
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = null,
                    tint = Color(0xFFFFD54F),
                    modifier = Modifier.size(15.dp)
                )
                Text(text = "Максимум", fontSize = 12.sp, color = FloTextPrimary)
            }
        }
        "FULL" -> {
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                VerticalEnergyBatteryIcon(
                    fillFraction = 1.0f,
                    tint = Color(0xFF66BB6A),
                    modifier = Modifier.size(11.dp, 15.dp)
                )
                Text(text = "Висока", fontSize = 12.sp, color = FloTextPrimary)
            }
        }
        "HALF" -> {
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                VerticalEnergyBatteryIcon(
                    fillFraction = 0.5f,
                    tint = Color(0xFF42A5F5),
                    modifier = Modifier.size(11.dp, 15.dp)
                )
                Text(text = "Половина", fontSize = 12.sp, color = FloTextPrimary)
            }
        }
        "EMPTY" -> {
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                VerticalEnergyBatteryIcon(
                    fillFraction = 0.2f,
                    tint = Color(0xFFFFA726),
                    modifier = Modifier.size(11.dp, 15.dp)
                )
                Text(text = "Втомлена", fontSize = 12.sp, color = FloTextPrimary)
            }
        }
        "CROSSED" -> {
            Row(
                modifier = modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = Color(0xFFEF5350),
                    modifier = Modifier.size(15.dp)
                )
                Text(text = "Занепад", fontSize = 12.sp, color = FloTextPrimary)
            }
        }
        else -> {
            Text(text = "Не вказано", fontSize = 12.sp, color = FloTextPrimary)
        }
    }
}

/**
 * Розбирає legacy-рядок виду "😀 Назва" на стікер і заголовок.
 *
 * B9-17: стікером вважається ЛИШЕ провідний графемний кластер, що є емодзі
 * (Unicode-піктограма/прапор/ZWJ-послідовність/скін-тон/keycap).
 * Українське слово «Біль» більше не перетворюється на стікер: для звичайного тексту
 * повертається пара ("", вихідний рядок).
 */
fun splitStickerAndTitle(raw: String): Pair<String, String> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return Pair("", trimmed)

    val firstClusterEnd = findFirstGraphemeClusterEnd(trimmed)
    if (firstClusterEnd <= 0 || firstClusterEnd >= trimmed.length) return Pair("", trimmed)

    val firstCluster = trimmed.substring(0, firstClusterEnd)
    if (!isEmojiCluster(firstCluster)) return Pair("", trimmed)

    val title = trimmed.substring(firstClusterEnd).trim()
    if (title.isEmpty()) return Pair("", trimmed)

    return Pair(firstCluster, title)
}

/**
 * Повертає індекс кінця першого графемного кластера (наближення UAX #29
 * для емодзі: ZWJ-послідовності, variation selectors, скін-тони, прапори, keycap).
 */
private fun findFirstGraphemeClusterEnd(text: String): Int {
    if (text.isEmpty()) return 0

    var index = 0
    val first = text.codePointAt(0)
    index += Character.charCount(first)

    // Прапор — пара регіональних індикаторів.
    if (first in 0x1F1E6..0x1F1FF) {
        if (index < text.length) {
            val second = text.codePointAt(index)
            if (second in 0x1F1E6..0x1F1FF) index += Character.charCount(second)
        }
        return index
    }

    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        val step = Character.charCount(codePoint)
        when {
            // ZWJ: приєднуємо наступний code point (👩‍⚕️, 👨‍👩‍👧‍👦).
            codePoint == 0x200D -> {
                index += step
                if (index < text.length) {
                    index += Character.charCount(text.codePointAt(index))
                }
            }
            // Variation selectors, скін-тони, keycap-комбінатор, tag-символи.
            codePoint == 0xFE0E || codePoint == 0xFE0F -> index += step
            codePoint in 0x1F3FB..0x1F3FF -> index += step
            codePoint == 0x20E3 -> index += step
            codePoint in 0xE0020..0xE007F -> index += step
            else -> return index
        }
    }
    return index
}

/** Чи є кластер емодзі (а не літерою/цифрою/розділовим знаком). */
private fun isEmojiCluster(cluster: String): Boolean {
    if (cluster.isEmpty()) return false
    val first = cluster.codePointAt(0)
    return when {
        // Основні блоки Unicode Emoji.
        first in 0x1F000..0x1FAFF -> true // піктограми, прапори, обличчя, транспорт
        first in 0x2600..0x27BF -> true  // Miscellaneous Symbols + Dingbats
        first in 0x2300..0x23FF -> true  // ⌚ ⌛ ⏰ ⏳
        first in 0x2B00..0x2BFF -> true  // ⬆ ⭐ ⭕
        first in 0x2190..0x21FF -> true  // ↕ ↩ ↔
        first in 0x25A0..0x25FF -> true  // ▪ ▶ ◀
        first == 0x203C || first == 0x2049 || first == 0x2122 || first == 0x2139 -> true
        first == 0x3030 || first == 0x303D || first == 0x3297 || first == 0x3299 -> true
        first == 0x00A9 || first == 0x00AE -> true
        // Keycap: "1️⃣", "#️⃣".
        cluster.endsWith("\u20E3") -> true
        else -> false
    }
}

fun formatSymptomWithEmoji(symptom: String): String {
    val defaultMap = mapOf(
        "Все добре" to "👍",
        "Тягне низ" to "⚡",
        "Мігрень" to "🤕",
        "Нудота" to "🤢",
        "Гуде спина/ноги" to "🦵"
    )
    val trimmed = symptom.trim()
    val emoji = defaultMap[trimmed]
    return if (emoji != null) {
        "$emoji $trimmed"
    } else {
        val (sticker, title) = splitStickerAndTitle(trimmed)
        if (sticker.isNotBlank() && title.isNotBlank()) {
            "$sticker $title"
        } else {
            trimmed
        }
    }
}

fun formatQuickEventWithEmoji(event: String): String {
    val defaultMap = mapOf(
        "Хочу їсти" to "🍕",
        "Втомилася" to "🥱",
        "Сумую" to "🥺"
    )
    val trimmed = event.trim()
    val emoji = defaultMap[trimmed]
    if (emoji != null) {
        return "$emoji $trimmed"
    }
    val (sticker, title) = splitStickerAndTitle(trimmed)
    if (sticker.isNotBlank() && title.isNotBlank()) {
        return "$sticker $title"
    }
    return trimmed
}


/**
 * Малювання пунктирної межі (dashedBorder) поверх фону з інсетом у половину товщини рамки.
 *
 * B9-23: довжини штрихів задаються в Dp і переводяться в px через щільність екрана,
 * а розміри клампляться — за крихітної клітинки не виникає від'ємний Size.
 */
fun Modifier.dashedBorder(
    width: Dp,
    color: Color,
    cornerRadius: Dp,
    dashLength: Dp = 3.dp,
    gapLength: Dp = 2.dp
): Modifier = this.drawWithCache {
    if (size.minDimension <= 0f || width <= 0.dp) {
        onDrawWithContent { drawContent() }
    } else {
        val strokeWidth = width.toPx()
        val halfStroke = strokeWidth / 2f
        val dashPx = dashLength.toPx().coerceAtLeast(1f)
        val gapPx = gapLength.toPx().coerceAtLeast(0.5f)
        val stroke = Stroke(
            width = strokeWidth,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashPx, gapPx), 0f)
        )
        val topLeft = Offset(halfStroke, halfStroke)
        val borderSize = Size(
            (size.width - strokeWidth).coerceAtLeast(0f),
            (size.height - strokeWidth).coerceAtLeast(0f)
        )
        val radius = CornerRadius((cornerRadius.toPx() - halfStroke).coerceAtLeast(0f))

        onDrawWithContent {
            drawContent()
            drawRoundRect(
                color = color,
                topLeft = topLeft,
                size = borderSize,
                cornerRadius = radius,
                style = stroke
            )
        }
    }
}

/**
 * Розрахунок форми заокруглення для безперервного треку-капсули (Flo Capsule Shape).
 */
fun getTrackShape(trackPosition: TrackPosition, cornerRadius: Dp = 16.dp): RoundedCornerShape = when (trackPosition) {
    TrackPosition.SINGLE -> RoundedCornerShape(cornerRadius)
    TrackPosition.START -> RoundedCornerShape(topStart = cornerRadius, bottomStart = cornerRadius, topEnd = 0.dp, bottomEnd = 0.dp)
    TrackPosition.MIDDLE -> RoundedCornerShape(0.dp)
    TrackPosition.END -> RoundedCornerShape(topEnd = cornerRadius, bottomEnd = cornerRadius, topStart = 0.dp, bottomStart = 0.dp)
}

/**
 * Малювання безперервного контуру треку (суцільного або пунктирного) без внутрішніх перегородок у MIDDLE.
 * B9-23: довжини штрихів у Dp, радіус і розміри клампляться від від'ємних значень.
 */
fun Modifier.trackContour(
    strokeWidth: Dp,
    color: Color,
    trackPosition: TrackPosition,
    cornerRadius: Dp = 16.dp,
    isDashed: Boolean = false,
    dashLength: Dp = 3.dp,
    gapLength: Dp = 2.dp
): Modifier = this.drawWithCache {
    if (color == Color.Transparent || strokeWidth <= 0.dp || size.minDimension <= 0f) {
        onDrawWithContent {
            drawContent()
        }
    } else {
        val strokePx = strokeWidth.toPx()
        val halfStroke = strokePx / 2f
        val w = size.width
        val h = size.height
        val r = (cornerRadius.toPx() - halfStroke)
            .coerceIn(0f, minOf(w, h) / 2f)

        val stroke = Stroke(
            width = strokePx,
            pathEffect = if (isDashed) {
                PathEffect.dashPathEffect(
                    floatArrayOf(
                        dashLength.toPx().coerceAtLeast(1f),
                        gapLength.toPx().coerceAtLeast(0.5f)
                    ),
                    0f
                )
            } else {
                null
            }
        )

        when (trackPosition) {
            TrackPosition.SINGLE -> {
                val topLeft = Offset(halfStroke, halfStroke)
                val roundRectSize = Size(
                    (w - strokePx).coerceAtLeast(0f),
                    (h - strokePx).coerceAtLeast(0f)
                )
                val cornerRadiusObj = CornerRadius(r, r)
                onDrawWithContent {
                    drawContent()
                    drawRoundRect(
                        color = color,
                        topLeft = topLeft,
                        size = roundRectSize,
                        cornerRadius = cornerRadiusObj,
                        style = stroke
                    )
                }
            }
            TrackPosition.START -> {
                val path = Path().apply {
                    moveTo(w, halfStroke)
                    lineTo(r + halfStroke, halfStroke)
                    arcTo(
                        rect = Rect(halfStroke, halfStroke, halfStroke + 2 * r, halfStroke + 2 * r),
                        startAngleDegrees = -90f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                    lineTo(halfStroke, h - halfStroke - r)
                    arcTo(
                        rect = Rect(halfStroke, h - halfStroke - 2 * r, halfStroke + 2 * r, h - halfStroke),
                        startAngleDegrees = 180f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                    lineTo(w, h - halfStroke)
                }
                onDrawWithContent {
                    drawContent()
                    drawPath(path = path, color = color, style = stroke)
                }
            }
            TrackPosition.MIDDLE -> {
                val startTop = Offset(0f, halfStroke)
                val endTop = Offset(w, halfStroke)
                val startBottom = Offset(0f, h - halfStroke)
                val endBottom = Offset(w, h - halfStroke)
                val pathEffect = stroke.pathEffect
                onDrawWithContent {
                    drawContent()
                    drawLine(
                        color = color,
                        start = startTop,
                        end = endTop,
                        strokeWidth = strokePx,
                        pathEffect = pathEffect
                    )
                    drawLine(
                        color = color,
                        start = startBottom,
                        end = endBottom,
                        strokeWidth = strokePx,
                        pathEffect = pathEffect
                    )
                }
            }
            TrackPosition.END -> {
                val path = Path().apply {
                    moveTo(0f, h - halfStroke)
                    lineTo(w - halfStroke - r, h - halfStroke)
                    arcTo(
                        rect = Rect(w - halfStroke - 2 * r, h - halfStroke - 2 * r, w - halfStroke, h - halfStroke),
                        startAngleDegrees = 90f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                    lineTo(w - halfStroke, r + halfStroke)
                    arcTo(
                        rect = Rect(w - halfStroke - 2 * r, halfStroke, w - halfStroke, halfStroke + 2 * r),
                        startAngleDegrees = 0f,
                        sweepAngleDegrees = -90f,
                        forceMoveTo = false
                    )
                    lineTo(0f, halfStroke)
                }
                onDrawWithContent {
                    drawContent()
                    drawPath(path = path, color = color, style = stroke)
                }
            }
        }
    }
}
