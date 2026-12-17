package com.scannervan.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scannervan.app.domain.SignalKind
import com.scannervan.app.radar.RadarLayout

data class ChartPoint(val x: Double, val y: Double)

/** Line chart of signal strength in dBm. Draws only the points it is given. */
@Composable
fun RssiChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    baseline: Double? = null,
    xMin: Double? = null,
    xMax: Double? = null,
    description: String = "Signal strength chart",
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val baseColor = MaterialTheme.colorScheme.tertiary
    val yMin = -100.0
    val yMax = -30.0
    Canvas(
        modifier
            .fillMaxWidth()
            .height(170.dp)
            .semantics { contentDescription = description },
    ) {
        val leftPad = 34.dp.toPx()
        val topPad = 8.dp.toPx()
        val bottomPad = 8.dp.toPx()
        val w = size.width - leftPad
        val h = size.height - topPad - bottomPad
        val paint = android.graphics.Paint().apply {
            color = textColor.toArgb()
            textSize = 10.sp.toPx()
            isAntiAlias = true
        }

        fun yOf(v: Double): Float =
            topPad + ((yMax - v.coerceIn(yMin, yMax)) / (yMax - yMin) * h).toFloat()

        for (v in listOf(-90, -70, -50)) {
            val y = yOf(v.toDouble())
            drawLine(gridColor, Offset(leftPad, y), Offset(size.width, y), 1.dp.toPx())
            drawContext.canvas.nativeCanvas.drawText("$v", 0f, y + 4.dp.toPx(), paint)
        }

        if (baseline != null) {
            val y = yOf(baseline)
            drawLine(
                baseColor, Offset(leftPad, y), Offset(size.width, y), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
            )
        }

        if (points.isEmpty()) {
            paint.textAlign = android.graphics.Paint.Align.CENTER
            drawContext.canvas.nativeCanvas.drawText(
                "Waiting for readings", leftPad + w / 2f, topPad + h / 2f, paint,
            )
            return@Canvas
        }

        val minX = xMin ?: points.first().x
        val maxX = xMax ?: points.last().x
        val span = (maxX - minX).coerceAtLeast(1e-6)
        fun xOf(v: Double): Float = leftPad + (((v - minX) / span).coerceIn(0.0, 1.0) * w).toFloat()

        if (points.size >= 2) {
            val path = Path()
            points.forEachIndexed { i, p ->
                val x = xOf(p.x)
                val y = yOf(p.y)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path, lineColor,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        val last = points.last()
        drawCircle(lineColor, 4.dp.toPx(), Offset(xOf(last.x), yOf(last.y)))
    }
}

/** Four-bar signal indicator driven by the real RSSI. */
@Composable
fun SignalBars(rssi: Int, modifier: Modifier = Modifier) {
    val level = when {
        rssi >= -60 -> 4
        rssi >= -70 -> 3
        rssi >= -80 -> 2
        rssi >= -90 -> 1
        else -> 0
    }
    val active = signalColor(rssi)
    val inactive = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier
            .size(width = 24.dp, height = 18.dp)
            .semantics { contentDescription = "Signal $level of 4 bars" },
    ) {
        val barW = size.width / 7f
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRoundRect(
                color = if (i < level) active else inactive,
                topLeft = Offset(i * barW * 1.75f, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
        }
    }
}

data class RadarItem(
    val key: String,
    val meters: Double,
    val kind: SignalKind,
    val lowConfidence: Boolean,
)

private fun radarRadius(w: Float, h: Float, margin: Float): Float = minOf(w, h) / 2f - margin

/**
 * Radar of observed signals. Rings are estimated distance bands. Angles come from a stable hash of
 * each signal and do not mean direction. Tapping a marker reports its key.
 */
@Composable
fun RadarView(
    items: List<RadarItem>,
    selectedKey: String?,
    onTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ringColor = MaterialTheme.colorScheme.outlineVariant
    val fillColor = MaterialTheme.colorScheme.surfaceVariant
    val bleColor = MaterialTheme.colorScheme.primary
    val wifiColor = MaterialTheme.colorScheme.tertiary
    val centerColor = MaterialTheme.colorScheme.onSurface
    val innerColor = MaterialTheme.colorScheme.background
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val byKey = items.associateBy { it.key }
    val summary = "Radar with ${items.size} observed signals. Distance rings are estimates."

    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { contentDescription = summary }
            .pointerInput(items) {
                detectTapGestures { offset ->
                    val radius = radarRadius(size.width.toFloat(), size.height.toFloat(), 18.dp.toPx())
                    val markers = RadarLayout.place(items.map { it.key to it.meters }, radius)
                    val hit = RadarLayout.hitTest(
                        markers,
                        offset.x - size.width / 2f,
                        offset.y - size.height / 2f,
                        28.dp.toPx(),
                    )
                    if (hit != null) onTap(hit)
                }
            },
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = radarRadius(size.width, size.height, 18.dp.toPx())
        drawCircle(fillColor, radius, center)

        val labelPaint = android.graphics.Paint().apply {
            color = labelColor.toArgb()
            textSize = 10.sp.toPx()
            isAntiAlias = true
        }
        drawLine(ringColor, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), 1.dp.toPx())
        drawLine(ringColor, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), 1.dp.toPx())
        for (m in RadarLayout.ringMeters) {
            val r = (radius * RadarLayout.radiusFraction(m)).toFloat()
            drawCircle(ringColor, r, center, style = Stroke(1.dp.toPx()))
            drawContext.canvas.nativeCanvas.drawText("≈${m.toInt()} m", center.x + 4.dp.toPx(), center.y - r - 3.dp.toPx(), labelPaint)
        }
        drawCircle(ringColor, radius, center, style = Stroke(1.5.dp.toPx()))
        drawContext.canvas.nativeCanvas.drawText("40 m+", center.x + 4.dp.toPx(), center.y - radius - 3.dp.toPx() + 12.dp.toPx(), labelPaint)

        val markers = RadarLayout.place(items.map { it.key to it.meters }, radius)
        for (m in markers) {
            val item = byKey[m.key] ?: continue
            val pos = Offset(center.x + m.x, center.y + m.y)
            val color = if (item.kind == SignalKind.BLE) bleColor else wifiColor
            val size6 = 6.dp.toPx()
            if (item.kind == SignalKind.BLE) {
                if (item.lowConfidence) {
                    drawCircle(color, size6, pos, style = Stroke(2.dp.toPx()))
                } else {
                    drawCircle(color, size6, pos)
                }
            } else {
                val topLeft = Offset(pos.x - size6, pos.y - size6)
                val box = Size(size6 * 2, size6 * 2)
                if (item.lowConfidence) {
                    drawRoundRect(color, topLeft, box, CornerRadius(2.dp.toPx()), style = Stroke(2.dp.toPx()))
                } else {
                    drawRoundRect(color, topLeft, box, CornerRadius(2.dp.toPx()))
                }
            }
            if (m.key == selectedKey) {
                drawCircle(centerColor, 12.dp.toPx(), pos, style = Stroke(2.dp.toPx()))
            }
        }

        drawCircle(centerColor, 8.dp.toPx(), center)
        drawCircle(innerColor, 3.5.dp.toPx(), center)
    }
}
