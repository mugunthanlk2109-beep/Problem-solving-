package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.math.CriticalPoint
import com.example.math.CriticalPointType
import com.example.ui.AxiomViewModel
import com.example.ui.GraphCurve
import com.example.ui.GraphUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

private val GRAPH_PRESETS = listOf(
    "exp(-0.2*x)*sin(3*x)",
    "x^3 - 3*x",
    "1/(x^2 - 4)",
    "exp(-x^2/2)",
    "ln(abs(x) + 0.5)"
)

@Composable
fun GraphScreen(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier
) {
    val graphState by viewModel.graphState.collectAsStateWithLifecycle()
    val criticalPoints = remember(
        graphState.curves,
        graphState.activeCurveId,
        graphState.xMin,
        graphState.xMax,
        graphState.showCriticalPoints
    ) {
        graphState.criticalPoints
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 820.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Mode Switch
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.graph_title),
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "Pan, zoom, trace f'(x), and integrate [a, b]",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = !graphState.isTraceMode,
                            onClick = { viewModel.setTraceMode(false) },
                            label = { Text("Pan") },
                            leadingIcon = {
                                Icon(Icons.Default.PanTool, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                        FilterChip(
                            selected = graphState.isTraceMode,
                            onClick = { viewModel.setTraceMode(true) },
                            label = { Text("Trace") },
                            leadingIcon = {
                                Icon(Icons.Default.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }

            // Interactive Graph Canvas Card
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(330.dp)
                            .clip(MaterialTheme.shapes.large)
                    ) {
                        InteractiveFunctionCanvas(
                            state = graphState,
                            onPanZoom = viewModel::panAndZoomViewport,
                            onInspectX = viewModel::updateInspectX
                        )

                        // Floating Viewport Zoom Controls
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GraphIconButton(
                                onClick = { viewModel.zoomBy(1.35) },
                                icon = { Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp)) }
                            )
                            GraphIconButton(
                                onClick = { viewModel.zoomBy(0.74) },
                                icon = { Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp)) }
                            )
                            GraphIconButton(
                                onClick = viewModel::resetViewport,
                                icon = { Icon(Icons.Default.CenterFocusStrong, contentDescription = "Reset viewport", modifier = Modifier.size(18.dp)) }
                            )
                        }

                        // Floating Inspect HUD
                        val inspectX = graphState.inspectX
                        val active = graphState.activeCurve
                        if (inspectX != null && active?.compiled != null) {
                            val yVal = active.compiled.evaluate(inspectX)
                            val dyVal = active.compiled.derivative(inspectX)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                border = BorderStroke(1.dp, active.color.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = "x = ${formatNum(inspectX)}   y = ${formatNum(yVal)}   f'(x) = ${formatNum(dyVal)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Calculus Overlays Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = graphState.showDerivative,
                        onClick = viewModel::toggleDerivativeOverlay,
                        label = { Text(stringResource(R.string.graph_derivative_toggle)) },
                        modifier = Modifier.testTag("toggle_derivative_chip")
                    )
                    FilterChip(
                        selected = graphState.showIntegral,
                        onClick = viewModel::toggleIntegralOverlay,
                        label = { Text(stringResource(R.string.graph_integral_toggle)) },
                        modifier = Modifier.testTag("toggle_integral_chip")
                    )
                    FilterChip(
                        selected = graphState.showCriticalPoints,
                        onClick = viewModel::toggleCriticalPoints,
                        label = { Text(stringResource(R.string.graph_critical_toggle)) }
                    )
                }
            }

            // Definite Integral Controls when active
            if (graphState.showIntegral && graphState.activeCurve?.compiled != null) {
                item {
                    val rangeMin = graphState.xMin.toFloat()
                    val rangeMax = graphState.xMax.toFloat()
                    val clampedA = graphState.integralA.toFloat().coerceIn(rangeMin, rangeMax)
                    val clampedB = graphState.integralB.toFloat().coerceIn(clampedA, rangeMax)
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "∫[${formatNum(graphState.integralA)}, ${formatNum(graphState.integralB)}] ${graphState.activeCurve?.label ?: "f(x)"} dx",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFontFamily)
                                )
                                Text(
                                    text = graphState.integralValue?.let { "≈ ${formatNum(it)}" } ?: "Undefined",
                                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            RangeSlider(
                                value = clampedA..clampedB,
                                onValueChange = { range ->
                                    viewModel.updateIntegralBounds(
                                        range.start.toDouble(),
                                        range.endInclusive.toDouble()
                                    )
                                },
                                valueRange = rangeMin..rangeMax
                            )
                        }
                    }
                }
            }

            // Critical Points Summary
            if (graphState.showCriticalPoints && criticalPoints.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        criticalPoints.take(6).forEach { cp ->
                            val tag = when (cp.type) {
                                CriticalPointType.ROOT -> "Root"
                                CriticalPointType.LOCAL_MAX -> "Max"
                                CriticalPointType.LOCAL_MIN -> "Min"
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = "$tag (${formatNum(cp.x)}, ${formatNum(cp.y)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Add Function Input
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = graphState.newExpressionInput,
                                onValueChange = viewModel::updateNewGraphExpression,
                                label = { Text(stringResource(R.string.graph_add_function)) },
                                placeholder = { Text(stringResource(R.string.graph_expression_hint)) },
                                singleLine = true,
                                isError = graphState.inputError != null,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("graph_expression_input")
                            )
                            Button(
                                onClick = { viewModel.addGraphExpression() },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("graph_add_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Add function")
                            }
                        }
                        if (graphState.inputError != null) {
                            Text(
                                text = graphState.inputError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GRAPH_PRESETS.forEach { preset ->
                                AssistChip(
                                    onClick = { viewModel.addGraphExpression(preset) },
                                    label = {
                                        Text(
                                            text = preset,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Active Curve Cards
            items(graphState.curves, key = { it.id }) { curve ->
                val isSelected = curve.id == graphState.activeCurve?.id
                Card(
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) curve.color else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.selectActiveCurve(curve.id) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(curve.color)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${curve.label} = ${curve.expression}",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isSelected) {
                                Text(
                                    text = "Active for f'(x), integral & critical points",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.toggleCurveVisibility(curve.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = if (curve.isVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Toggle curve visibility"
                            )
                        }
                        IconButton(
                            onClick = { viewModel.removeCurve(curve.id) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Remove function")
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun GraphIconButton(
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        shadowElevation = 2.dp,
        modifier = Modifier.size(40.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon()
        }
    }
}

@Composable
private fun InteractiveFunctionCanvas(
    state: GraphUiState,
    onPanZoom: (Double, Double, Double) -> Unit,
    onInspectX: (Double?) -> Unit
) {
    val textMeasurer = rememberTextMeasurer()
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val axisColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor = MaterialTheme.colorScheme.surface
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val labelStyle = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = 10.sp,
        color = labelColor
    )

    val criticalPoints = remember(state.curves, state.activeCurveId, state.xMin, state.xMax, state.showCriticalPoints) {
        state.criticalPoints
    }

    val gestureModifier = if (state.isTraceMode) {
        Modifier
            .pointerInput(state.xMin, state.xMax) {
                detectTapGestures { offset ->
                    val x = state.xMin + (offset.x / size.width.coerceAtLeast(1)) * (state.xMax - state.xMin)
                    onInspectX(x)
                }
            }
            .pointerInput(state.xMin, state.xMax) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val x = state.xMin + (change.position.x / size.width.coerceAtLeast(1)) * (state.xMax - state.xMin)
                    onInspectX(x)
                }
            }
    } else {
        Modifier.pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                val dxFrac = pan.x / size.width.coerceAtLeast(1).toDouble()
                val dyFrac = pan.y / size.height.coerceAtLeast(1).toDouble()
                onPanZoom(dxFrac, dyFrac, zoom.toDouble())
            }
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .then(gestureModifier)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        fun worldToScreenX(x: Double): Float =
            ((x - state.xMin) / (state.xMax - state.xMin) * w).toFloat()

        fun worldToScreenY(y: Double): Float =
            ((state.yMax - y) / (state.yMax - state.yMin) * h).toFloat()

        // 1. Grid & Tick Labels
        drawGridAndAxes(
            state = state,
            gridColor = gridColor,
            axisColor = axisColor,
            labelStyle = labelStyle,
            textMeasurer = textMeasurer,
            worldToScreenX = ::worldToScreenX,
            worldToScreenY = ::worldToScreenY
        )

        // 2. Definite Integral Shading
        val activeCurve = state.activeCurve
        if (state.showIntegral && activeCurve?.compiled != null) {
            val low = minOf(state.integralA, state.integralB).coerceIn(state.xMin, state.xMax)
            val high = maxOf(state.integralA, state.integralB).coerceIn(state.xMin, state.xMax)
            if (high > low) {
                val shadePath = Path()
                val baseY = worldToScreenY(0.0).coerceIn(0f, h)
                val samples = 120
                var started = false
                for (i in 0..samples) {
                    val x = low + (high - low) * i / samples
                    val y = activeCurve.compiled.evaluate(x)
                    if (y.isFinite()) {
                        val sx = worldToScreenX(x)
                        val sy = worldToScreenY(y).coerceIn(-h, 2f * h)
                        if (!started) {
                            shadePath.moveTo(sx, baseY)
                            shadePath.lineTo(sx, sy)
                            started = true
                        } else {
                            shadePath.lineTo(sx, sy)
                        }
                    }
                }
                if (started) {
                    shadePath.lineTo(worldToScreenX(high), baseY)
                    shadePath.close()
                    drawPath(
                        path = shadePath,
                        color = activeCurve.color.copy(alpha = 0.22f)
                    )
                }
            }
        }

        // 3. Plot all visible curves
        state.curves.filter { it.isVisible && it.compiled != null }.forEach { curve ->
            plotFunctionPath(
                xMin = state.xMin,
                xMax = state.xMax,
                yMin = state.yMin,
                yMax = state.yMax,
                color = curve.color,
                strokeWidthPx = if (curve.id == activeCurve?.id) 3.2.dp.toPx() else 2.2.dp.toPx(),
                dashed = false,
                evaluator = { x -> curve.compiled!!.evaluate(x) },
                worldToScreenX = ::worldToScreenX,
                worldToScreenY = ::worldToScreenY
            )
        }

        // 4. Plot active f'(x) derivative dashed
        if (state.showDerivative && activeCurve?.compiled != null) {
            plotFunctionPath(
                xMin = state.xMin,
                xMax = state.xMax,
                yMin = state.yMin,
                yMax = state.yMax,
                color = tertiaryColor,
                strokeWidthPx = 2.2.dp.toPx(),
                dashed = true,
                evaluator = { x -> activeCurve.compiled.derivative(x) },
                worldToScreenX = ::worldToScreenX,
                worldToScreenY = ::worldToScreenY
            )
        }

        // 5. Critical Points (Roots & Local Extrema)
        if (state.showCriticalPoints) {
            criticalPoints.forEach { cp ->
                val sx = worldToScreenX(cp.x)
                val sy = worldToScreenY(cp.y)
                if (sx in 0f..w && sy in 0f..h) {
                    val dotColor = when (cp.type) {
                        CriticalPointType.ROOT -> secondaryColor
                        CriticalPointType.LOCAL_MAX, CriticalPointType.LOCAL_MIN -> tertiaryColor
                    }
                    drawCircle(color = bgColor, radius = 6.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(color = dotColor, radius = 4.2.dp.toPx(), center = Offset(sx, sy))
                }
            }
        }

        // 6. Trace Crosshair
        val inspectX = state.inspectX
        if (inspectX != null && activeCurve?.compiled != null) {
            val sx = worldToScreenX(inspectX)
            drawLine(
                color = axisColor.copy(alpha = 0.5f),
                start = Offset(sx, 0f),
                end = Offset(sx, h),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
            )
            val y = activeCurve.compiled.evaluate(inspectX)
            if (y.isFinite()) {
                val sy = worldToScreenY(y)
                if (sy in 0f..h) {
                    drawCircle(color = bgColor, radius = 7.dp.toPx(), center = Offset(sx, sy))
                    drawCircle(color = activeCurve.color, radius = 5.dp.toPx(), center = Offset(sx, sy))
                }
            }
        }
    }
}

private fun DrawScope.drawGridAndAxes(
    state: GraphUiState,
    gridColor: Color,
    axisColor: Color,
    labelStyle: TextStyle,
    textMeasurer: TextMeasurer,
    worldToScreenX: (Double) -> Float,
    worldToScreenY: (Double) -> Float
) {
    val stepX = niceGridStep(state.xMax - state.xMin)
    val stepY = niceGridStep(state.yMax - state.yMin)

    val startX = ceil(state.xMin / stepX) * stepX
    var gx = startX
    while (gx <= state.xMax) {
        val sx = worldToScreenX(gx)
        drawLine(
            color = gridColor,
            start = Offset(sx, 0f),
            end = Offset(sx, size.height),
            strokeWidth = 1.dp.toPx()
        )
        if (abs(gx) > stepX * 0.25) {
            val axisY = worldToScreenY(0.0).coerceIn(14f, size.height - 22f)
            val measured = textMeasurer.measure(formatGridTick(gx), labelStyle)
            if (sx + measured.size.width < size.width) {
                drawText(measured, topLeft = Offset(sx + 3f, axisY + 3f))
            }
        }
        gx += stepX
    }

    val startY = ceil(state.yMin / stepY) * stepY
    var gy = startY
    while (gy <= state.yMax) {
        val sy = worldToScreenY(gy)
        drawLine(
            color = gridColor,
            start = Offset(0f, sy),
            end = Offset(size.width, sy),
            strokeWidth = 1.dp.toPx()
        )
        if (abs(gy) > stepY * 0.25) {
            val axisX = worldToScreenX(0.0).coerceIn(6f, size.width - 42f)
            val measured = textMeasurer.measure(formatGridTick(gy), labelStyle)
            if (sy - measured.size.height > 0f) {
                drawText(measured, topLeft = Offset(axisX + 4f, sy - measured.size.height - 2f))
            }
        }
        gy += stepY
    }

    // Main X & Y Axes
    if (state.yMin <= 0.0 && state.yMax >= 0.0) {
        val y0 = worldToScreenY(0.0)
        drawLine(
            color = axisColor,
            start = Offset(0f, y0),
            end = Offset(size.width, y0),
            strokeWidth = 1.6.dp.toPx()
        )
    }
    if (state.xMin <= 0.0 && state.xMax >= 0.0) {
        val x0 = worldToScreenX(0.0)
        drawLine(
            color = axisColor,
            start = Offset(x0, 0f),
            end = Offset(x0, size.height),
            strokeWidth = 1.6.dp.toPx()
        )
    }
}

private fun DrawScope.plotFunctionPath(
    xMin: Double,
    xMax: Double,
    yMin: Double,
    yMax: Double,
    color: Color,
    strokeWidthPx: Float,
    dashed: Boolean,
    evaluator: (Double) -> Double,
    worldToScreenX: (Double) -> Float,
    worldToScreenY: (Double) -> Float
) {
    val samples = (size.width / 2f).toInt().coerceIn(220, 480)
    val ySpan = yMax - yMin
    val path = Path()
    var hasPrev = false
    var prevY = 0.0

    for (i in 0..samples) {
        val x = xMin + (xMax - xMin) * i / samples
        val y = evaluator(x)
        if (!y.isFinite() || abs(y) > maxOf(abs(yMin), abs(yMax)) + ySpan * 6.0) {
            hasPrev = false
            continue
        }
        // Break path across vertical asymptotes or sharp jump discontinuities
        if (hasPrev && abs(y - prevY) > ySpan * 2.5) {
            hasPrev = false
        }
        val sx = worldToScreenX(x)
        val sy = worldToScreenY(y)
        if (!hasPrev) {
            path.moveTo(sx, sy)
            hasPrev = true
        } else {
            path.lineTo(sx, sy)
        }
        prevY = y
    }

    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null
        )
    )
}

private fun niceGridStep(span: Double): Double {
    val rawStep = span / 6.0
    val mag = 10.0.pow(floor(log10(rawStep.coerceAtLeast(1e-6))))
    val norm = rawStep / mag
    val nice = when {
        norm < 1.5 -> 1.0
        norm < 3.5 -> 2.0
        norm < 7.5 -> 5.0
        else -> 10.0
    }
    return nice * mag
}

private fun formatGridTick(value: Double): String {
    if (abs(value) < 1e-9) return "0"
    val rounded = kotlin.math.round(value * 100.0) / 100.0
    return if (abs(rounded - rounded.toLong()) < 1e-6) {
        rounded.toLong().toString()
    } else {
        String.format("%.1f", rounded)
    }
}

private fun formatNum(value: Double): String {
    if (!value.isFinite()) return "undef"
    return String.format("%.3f", value).trimEnd('0').trimEnd('.')
}
