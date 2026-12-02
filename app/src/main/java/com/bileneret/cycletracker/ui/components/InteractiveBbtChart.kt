package com.bileneret.cycletracker.ui.components

import android.graphics.Paint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.services.BbtChartModel
import com.bileneret.cycletracker.services.BbtPoint
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.FollicularSageBg
import com.bileneret.cycletracker.ui.theme.FollicularSageBorder
import com.bileneret.cycletracker.ui.theme.OvulationAmber
import com.bileneret.cycletracker.ui.theme.OvulationAmberAccent
import com.bileneret.cycletracker.ui.theme.OvulationAmberBg
import com.bileneret.cycletracker.ui.theme.OvulationAmberBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorderSubtle
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.WarningAmber
import com.bileneret.cycletracker.ui.theme.triggerClick
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Інтерактивний двофазний симптомотермальний графік БТТ (Sensiplan BBT Chart).
 * Реалізований на Jetpack Compose Canvas з ізоляцією горизонтальних жестів,
 * фільтрацією перешкод (outliers), лінією прикриття (coverline) і спливаючими тултипами.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InteractiveBbtChart(
    chartModel: BbtChartModel?,
    modifier: Modifier = Modifier,
    onNavigateToLog: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val today = remember { java.time.LocalDate.now() }
    val rawPoints = chartModel?.points.orEmpty().filter { !it.date.isAfter(today) }
    val coverline = chartModel?.coverline
    val ovulationDay = chartModel?.ovulationDay

    // Єдиний клінічний діапазон введення/відображення (B4C-04).
    val clinicalMinTemp = 35.0
    val clinicalMaxTemp = 42.0

    // B4C-03: вісь Y масштабується за валідними (невикидними) точками,
    // щоб двофазний зсув +0.20 °C був візуально розрізнюваним.
    val inlierTemps = rawPoints
        .filter { !it.isOutlier && it.temp in clinicalMinTemp..38.0 }
        .map { it.temp }
    val inlierMin = inlierTemps.minOrNull() ?: 36.2
    val inlierMax = inlierTemps.maxOrNull() ?: 37.2
    val anchorMin = minOf(inlierMin, coverline ?: inlierMin)
    val anchorMax = maxOf(inlierMax, coverline ?: inlierMax)

    var axisMin = (anchorMin - 0.15).coerceAtLeast(clinicalMinTemp)
    var axisMax = (anchorMax + 0.15).coerceAtMost(clinicalMaxTemp)
    // Мінімальна висота вікна ~0.8 °C: інакше за майже плоского графіка стрибок
    // виглядає перебільшеним, а підписи осі злипаються.
    val minWindow = 0.8
    if (axisMax - axisMin < minWindow) {
        val center = (axisMax + axisMin) / 2.0
        axisMin = (center - minWindow / 2.0).coerceAtLeast(clinicalMinTemp)
        axisMax = (axisMin + minWindow).coerceAtMost(clinicalMaxTemp)
        if (axisMax - axisMin < minWindow) {
            axisMin = (axisMax - minWindow).coerceAtLeast(clinicalMinTemp)
        }
    }
    val minTemp = axisMin
    val maxTemp = axisMax

    // Викиди (жар/перешкода) позначаємо, але вихідну температуру зберігаємо для тултипа.
    val points = rawPoints.map { pt ->
        val isAutoOutlier = pt.temp > 38.0 || pt.temp < 35.5
        pt.copy(isOutlier = pt.isOutlier || isAutoOutlier)
    }

    // Для малювання викиди притискаються до межі вікна, але в тултипі залишається реальний замір.
    fun plottedTemp(temp: Double): Double = temp.coerceIn(minTemp, maxTemp)

    var scrollOffset by remember { mutableFloatStateOf(0f) }
    var selectedPoint by remember { mutableStateOf<BbtPoint?>(null) }
    var tooltipPosition by remember { mutableStateOf<Offset?>(null) }
    var hasAutoScrolled by remember { mutableStateOf(false) }

    // B4C-30: при оновленні моделі обрана точка та тултип скидаються.
    LaunchedEffect(points) {
        selectedPoint = null
        tooltipPosition = null
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, SurfaceCardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Заголовок картки та статус фази
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = OvulationAmberBg,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Thermostat,
                                contentDescription = null,
                                tint = OvulationAmber,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Базальна температура",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = if (coverline != null) {
                                "Лінія прикриття: ${String.format(Locale.US, "%.2f", coverline)}°C"
                            } else {
                                "Симптомотермальний метод Sensiplan"
                            },
                            fontSize = 12.sp,
                            color = if (coverline != null) OvulationAmberAccent else TextSecondary
                        )
                    }
                }

                // Індикатор підтвердженої овуляції
                if (ovulationDay != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = OvulationAmberBg,
                        border = BorderStroke(1.dp, OvulationAmberBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = "🥚", fontSize = 12.sp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "День $ovulationDay",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = OvulationAmber
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (points.isEmpty()) {
                // Порожній стан (замірів ще немає)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceCardBorderSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Немає замірів БТТ у поточному циклі",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Відзначайте ранкову температуру в «Детальному лозі дня». Алгоритм автоматично відфільтрує перешкоди та побудує лінію прикриття.",
                            fontSize = 12.sp,
                            color = TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        if (onNavigateToLog != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = OvulationAmberBg,
                                border = BorderStroke(1.dp, OvulationAmberBorder),
                                modifier = Modifier.clickable {
                                    haptic.triggerClick()
                                    onNavigateToLog()
                                }
                            ) {
                                Text(
                                    text = "Внести замір БТТ",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = OvulationAmber,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                // Графік із фіксованою шкалою Y (Sticky Y-Axis) і прокручуваною областю
                val paddingRight = with(density) { 16.dp.toPx() }
                val paddingTop = with(density) { 26.dp.toPx() }
                val paddingBottom = with(density) { 32.dp.toPx() }
                val daySpacingPx = with(density) { 26.dp.toPx() }

                val maxCycleDay = maxOf(28, points.maxOf { it.cycleDay } + 3)

                val labelPaint = remember {
                    Paint().apply {
                        color = android.graphics.Color.parseColor("#8B949E")
                        textSize = 28f
                        isAntiAlias = true
                        textAlign = Paint.Align.RIGHT
                    }
                }

                val coverlinePaint = remember {
                    Paint().apply {
                        color = android.graphics.Color.parseColor("#94A3B8")
                        textSize = 26f
                        isAntiAlias = true
                        textAlign = Paint.Align.LEFT
                    }
                }

                val dayTextPaint = remember {
                    Paint().apply {
                        color = android.graphics.Color.parseColor("#6E7681")
                        textSize = 26f
                        isAntiAlias = true
                        textAlign = Paint.Align.CENTER
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                ) {
                    // 1. Статичний лівий Canvas (44.dp) зі шкалою температур (Sticky Y-Axis)
                    Canvas(
                        modifier = Modifier
                            .width(44.dp)
                            .height(230.dp)
                    ) {
                        val chartHeight = size.height - paddingTop - paddingBottom
                        val tempRange = (maxTemp - minTemp).coerceAtLeast(1.0)
                        fun tempToY(temp: Double): Float {
                            val ratio = ((temp - minTemp) / tempRange).toFloat().coerceIn(0f, 1f)
                            return paddingTop + chartHeight * (1f - ratio)
                        }

                        var curTemp = (kotlin.math.ceil(minTemp * 5.0) / 5.0)
                        while (curTemp <= maxTemp + 0.01) {
                            val y = tempToY(curTemp)
                            drawContext.canvas.nativeCanvas.drawText(
                                String.format(Locale.US, "%.1f°", curTemp),
                                size.width - 6f,
                                y + 10f,
                                labelPaint
                            )
                            curTemp += 0.2
                        }
                    }

                    // 2. Прокручувана права область із кривою та точками, ізольована clipToBounds
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .height(230.dp)
                            .clipToBounds()
                    ) {
                        val chartWidthPx = with(density) { maxWidth.toPx() }

                        // B4C-26 / B4C-30: при першому показі прокручуємо до останніх замірів,
                        // а при оновленні моделі затискаємо offset у допустимий діапазон.
                        LaunchedEffect(points.size, maxCycleDay, chartWidthPx) {
                            val contentWidth = maxOf(chartWidthPx, maxCycleDay * daySpacingPx)
                            val minScroll = -(contentWidth - chartWidthPx).coerceAtLeast(0f)
                            if (!hasAutoScrolled && minScroll < 0f && points.isNotEmpty()) {
                                scrollOffset = minScroll
                                hasAutoScrolled = true
                            } else {
                                scrollOffset = scrollOffset.coerceIn(minScroll, 0f)
                            }
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(points, maxCycleDay) {
                                    detectHorizontalDragGestures { change, dragAmount ->
                                        change.consume()
                                        val chartWidth = size.width - paddingRight
                                        val contentWidth = maxOf(chartWidth, maxCycleDay * daySpacingPx)
                                        val minScroll = -(contentWidth - chartWidth).coerceAtLeast(0f)
                                        scrollOffset = (scrollOffset + dragAmount).coerceIn(minScroll, 0f)
                                        selectedPoint = null
                                        tooltipPosition = null
                                    }
                                }
                                .pointerInput(points, maxCycleDay, scrollOffset) {
                                    detectTapGestures { tapOffset ->
                                        val chartHeight = size.height - paddingTop - paddingBottom
                                        val tempRange = (maxTemp - minTemp).coerceAtLeast(1.0)
                                        val dayOffsetPx = with(density) { 16.dp.toPx() }
                                        var closestPoint: BbtPoint? = null
                                        var closestDist = Float.MAX_VALUE
                                        var pointPos = Offset.Zero

                                        points.forEach { pt ->
                                            val px = scrollOffset + (pt.cycleDay - 1) * daySpacingPx + dayOffsetPx
                                            val py = paddingTop + chartHeight * (1f - (((plottedTemp(pt.temp) - minTemp) / tempRange).toFloat().coerceIn(0f, 1f)))
                                            val dist = kotlin.math.hypot((tapOffset.x - px).toDouble(), (tapOffset.y - py).toDouble()).toFloat()
                                            if (dist < closestDist && dist < 36.dp.toPx()) {
                                                closestDist = dist
                                                closestPoint = pt
                                                pointPos = Offset(px, py)
                                            }
                                        }

                                        if (closestPoint != null) {
                                            haptic.triggerClick()
                                            selectedPoint = closestPoint
                                            tooltipPosition = pointPos
                                        } else {
                                            selectedPoint = null
                                            tooltipPosition = null
                                        }
                                    }
                                }
                        ) {
                            val chartWidth = size.width
                            val chartHeight = size.height - paddingTop - paddingBottom
                            val tempRange = (maxTemp - minTemp).coerceAtLeast(1.0)

                            fun tempToY(temp: Double): Float {
                                val ratio = ((temp - minTemp) / tempRange).toFloat().coerceIn(0f, 1f)
                                return paddingTop + chartHeight * (1f - ratio)
                            }

                            fun dayToX(day: Int): Float {
                                return scrollOffset + (day - 1) * daySpacingPx + 16.dp.toPx()
                            }

                            // 1. Горизонтальна сітка температури
                            var curTemp = (kotlin.math.ceil(minTemp * 5.0) / 5.0)
                            while (curTemp <= maxTemp + 0.01) {
                                val y = tempToY(curTemp)
                                drawLine(
                                    color = SurfaceCardBorderSubtle,
                                    start = Offset(0f, y),
                                    end = Offset(chartWidth, y),
                                    strokeWidth = 1.dp.toPx()
                                )
                                curTemp += 0.2
                            }

                            // 2. Вертикальна сітка днів циклу (кожні 5 днів)
                            for (day in 1..maxCycleDay step 5) {
                                val x = dayToX(day)
                                if (x in -20f..(chartWidth + 20f)) {
                                    drawLine(
                                        color = SurfaceCardBorderSubtle.copy(alpha = 0.5f),
                                        start = Offset(x, paddingTop),
                                        end = Offset(x, paddingTop + chartHeight),
                                        strokeWidth = 1.dp.toPx()
                                    )
                                    drawContext.canvas.nativeCanvas.drawText(
                                        "День $day",
                                        x,
                                        paddingTop + chartHeight + 22.dp.toPx(),
                                        dayTextPaint
                                    )
                                }
                            }

                            // 3. Лінія прикриття (Coverline)
                            if (coverline != null) {
                                val coverY = tempToY(coverline)
                                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f), 0f)
                                drawLine(
                                    color = Color(0xFF94A3B8),
                                    start = Offset(0f, coverY),
                                    end = Offset(chartWidth, coverY),
                                    strokeWidth = 1.5.dp.toPx(),
                                    pathEffect = dashEffect
                                )
                                drawContext.canvas.nativeCanvas.drawText(
                                    "Лінія прикриття ${String.format(Locale.US, "%.2f", coverline)}°",
                                    12f,
                                    coverY - 8f,
                                    coverlinePaint
                                )
                            }

                            // 4. Вертикальна лінія овуляції
                            if (ovulationDay != null) {
                                val ovX = dayToX(ovulationDay)
                                if (ovX in -20f..(chartWidth + 20f)) {
                                    drawLine(
                                        color = OvulationAmber.copy(alpha = 0.85f),
                                        start = Offset(ovX, paddingTop),
                                        end = Offset(ovX, paddingTop + chartHeight),
                                        strokeWidth = 2.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
                                    )
                                }
                            }

                            // 5. Малювання двофазної кривої
                            val sortedPoints = points.sortedBy { it.cycleDay }
                            for (i in 0 until sortedPoints.size - 1) {
                                val p1 = sortedPoints[i]
                                val p2 = sortedPoints[i + 1]
                                // B4C-31: розриваємо криву за будь-якого пропущеного дня,
                                // щоб лінія не передбачала неіснуючий замір.
                                if (p2.cycleDay - p1.cycleDay > 1) continue

                                val x1 = dayToX(p1.cycleDay)
                                val y1 = tempToY(plottedTemp(p1.temp))
                                val x2 = dayToX(p2.cycleDay)
                                val y2 = tempToY(plottedTemp(p2.temp))

                                val isOutlierSegment = p1.isOutlier || p2.isOutlier
                                val isPostShiftSegment = p1.isPostShift && p2.isPostShift

                                val strokeColor = when {
                                    isOutlierSegment -> WarningAmber.copy(alpha = 0.6f)
                                    isPostShiftSegment -> OvulationAmberAccent
                                    else -> FollicularSageAccent
                                }

                                val pathEffect = if (isOutlierSegment) {
                                    PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                                } else null

                                drawLine(
                                    color = strokeColor,
                                    start = Offset(x1, y1),
                                    end = Offset(x2, y2),
                                    strokeWidth = if (isOutlierSegment) 1.5.dp.toPx() else 2.5.dp.toPx(),
                                    pathEffect = pathEffect
                                )
                            }

                            // 6. Малювання точок замірів
                            sortedPoints.forEach { pt ->
                                val x = dayToX(pt.cycleDay)
                                val y = tempToY(plottedTemp(pt.temp))

                                if (x in -15f..(chartWidth + 15f)) {
                                    if (pt.isOutlier) {
                                        // Викид / Нетиповий замір
                                        drawCircle(
                                            color = CanvasBase,
                                            radius = 6.dp.toPx(),
                                            center = Offset(x, y)
                                        )
                                        drawCircle(
                                            color = WarningAmber,
                                            radius = 6.dp.toPx(),
                                            center = Offset(x, y),
                                            style = Stroke(
                                                width = 2.dp.toPx(),
                                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f)
                                            )
                                        )
                                        drawCircle(
                                            color = WarningAmber,
                                            radius = 2.dp.toPx(),
                                            center = Offset(x, y)
                                        )
                                    } else {
                                        // Валідний замір: двофазний колір
                                        val pointColor = if (pt.isPostShift) OvulationAmberAccent else FollicularSageAccent
                                        drawCircle(
                                            color = CanvasBase,
                                            radius = 5.5.dp.toPx(),
                                            center = Offset(x, y)
                                        )
                                        drawCircle(
                                            color = pointColor,
                                            radius = 4.5.dp.toPx(),
                                            center = Offset(x, y)
                                        )
                                    }
                                }
                            }
                        }

                        // 7. Спливаючий інтерактивний тултип над обраною точкою
                        selectedPoint?.let { pt ->
                            tooltipPosition?.let { pos ->
                                // SENSI-08: Ховаємо тултип при виході точки за межі видимої області Canvas
                                if (pos.x in 0f..chartWidthPx) {
                                    val tooltipWidthPx = with(density) { 160.dp.toPx() }
                                    val tooltipX = (pos.x - tooltipWidthPx / 2f).coerceIn(
                                        with(density) { 4.dp.toPx() },
                                        (chartWidthPx - tooltipWidthPx - with(density) { 4.dp.toPx() }).coerceAtLeast(with(density) { 4.dp.toPx() })
                                    )
                                    val tooltipY = (pos.y - 64.dp.toPx(density)).coerceAtLeast(4.dp.toPx(density))

                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = SurfaceCard,
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = if (pt.isOutlier) WarningAmber else FollicularSageBorder
                                        ),
                                        shadowElevation = 6.dp,
                                        modifier = Modifier
                                            .offset { IntOffset(tooltipX.roundToInt(), tooltipY.roundToInt()) }
                                            .clickable {
                                                selectedPoint = null
                                                tooltipPosition = null
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "День ${pt.cycleDay}: ",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = TextPrimary
                                                    )
                                                    // SENSI-09: Форматування з двома знаками після коми за Sensiplan
                                                    Text(
                                                        text = "${String.format(Locale.US, "%.2f", pt.temp)}°C",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (pt.isOutlier) WarningAmber else TextPrimary
                                                    )
                                                }
                                                if (pt.isOutlier) {
                                                    Text(
                                                        text = "⚠️ Перешкода / Жар (виключено з розрахунку)",
                                                        fontSize = 10.sp,
                                                        color = WarningAmber
                                                    )
                                                } else if (coverline != null && pt.temp > coverline + 1e-4) {
                                                    // B4C-25: «вище лінії прикриття» — лише за фактичною температурою.
                                                    Text(
                                                        text = "✨ Вище лінії прикриття",
                                                        fontSize = 10.sp,
                                                        color = OvulationAmberAccent
                                                    )
                                                } else if (pt.isPostShift) {
                                                    Text(
                                                        text = "✨ Лютеїнова фаза (після зсуву)",
                                                        fontSize = 10.sp,
                                                        color = OvulationAmberAccent
                                                    )
                                                } else {
                                                    Text(
                                                        text = "🌱 Фолікулярна фаза (базис)",
                                                        fontSize = 10.sp,
                                                        color = FollicularSageAccent
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Закрити",
                                                tint = TextMuted,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Легенда графіка
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // До овуляції
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(FollicularSageAccent, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(text = "Базис", fontSize = 11.sp, color = TextSecondary)
                    }

                    // Після овуляції
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(OvulationAmberAccent, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(text = "Зсув", fontSize = 11.sp, color = TextSecondary)
                    }

                    // Викид
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .border(1.5.dp, WarningAmber, CircleShape)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(text = "Перешкода", fontSize = 11.sp, color = TextSecondary)
                    }
                }

                Text(
                    text = "← свайп для прокручування →",
                    fontSize = 10.sp,
                    color = TextMuted
                )
            }
        }
    }
}

private fun androidx.compose.ui.unit.Dp.toPx(density: androidx.compose.ui.unit.Density): Float {
    return with(density) { this@toPx.toPx() }
}
