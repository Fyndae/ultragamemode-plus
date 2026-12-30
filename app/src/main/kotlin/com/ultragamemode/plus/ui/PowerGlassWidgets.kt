/*
 * Ultra Game Mode+ Ultimate — Direct Drive Refractive Power Widgets
 * Author: Rakibul Islam Rifat / Black Rose
 */
package com.ultragamemode.plus.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.ultragamemode.plus.R
import com.ultragamemode.plus.core.BypassVerificationState
import com.ultragamemode.plus.core.PowerTelemetry
import com.ultragamemode.plus.core.TelemetrySample
import top.yukonga.miuix.kmp.basic.Text
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max

/**
 * Direct-state Liquid Glass Toggle Row (for live hardware states not backed by a single prop key).
 */
@Composable
fun DirectToggleRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    title: String,
    summary: String? = null,
    accentOverride: Color? = null,
    enabled: Boolean = true,
    showDivider: Boolean = true
) {
    val isDark = LocalIsDark.current
    val accent = accentOverride ?: UltraPalette.iosGreen(isDark)
    if (showDivider) RowDivider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .then(if (enabled) Modifier.clickable { onCheckedChange(!checked) } else Modifier)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = UltraPalette.title(isDark),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Medium
            )
            if (!summary.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    color = UltraPalette.summary(isDark),
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp
                )
            }
        }
        LiquidGlassSwitch(
            checked = checked,
            onCheckedChange = { if (enabled) onCheckedChange(it) },
            surfaceColor = UltraPalette.cardBg(isDark),
            isDark = isDark,
            accentColor = accent,
            enabled = enabled
        )
    }
}

/**
 * Direct-state Segmented Selector Row (for live hardware modes: Refresh Rate, RAM/UFS, Touch, HUD).
 */
@Composable
fun DirectSegmentedRow(
    selectedValue: String,
    values: List<String>,
    labels: List<String>,
    title: String,
    summary: String? = null,
    accentOverride: Color? = null,
    onSelected: (String) -> Unit,
    enabled: Boolean = true,
    showDivider: Boolean = true
) {
    val isDark = LocalIsDark.current
    val accent = accentOverride ?: UltraPalette.accent(isDark)
    if (showDivider) RowDivider()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .padding(horizontal = 18.dp, vertical = 13.dp)
    ) {
        Text(
            text = title,
            color = UltraPalette.title(isDark),
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Medium
        )
        if (!summary.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = summary,
                color = UltraPalette.summary(isDark),
                fontSize = 12.5.sp,
                lineHeight = 16.sp
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(UltraPalette.chipBg(isDark))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            values.forEachIndexed { idx, v ->
                val sel = selectedValue.equals(v, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) accent else Color.Transparent)
                        .then(if (enabled) Modifier.clickable { onSelected(v) } else Modifier)
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labels[idx],
                        color = if (sel) Color.White else UltraPalette.title(isDark).copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Direct Drive Refractive Liquid Glass Power Hero Card (ported & refined from Direct Drive).
 */
@Composable
fun DirectDriveHeroCard(
    telemetry: PowerTelemetry,
    guardActive: Boolean,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDark.current
    val st = telemetry.verificationState
    val emerald = Color(0xFF34D399)
    val cyan = Color(0xFF38BDF8)
    val coral = Color(0xFFF87171)

    val meshA by animateColorAsState(
        when (st) {
            BypassVerificationState.VERIFIED_BYPASS -> Color(0xFF053832)
            BypassVerificationState.BYPASS_SETTLING -> Color(0xFF0A3A57)
            BypassVerificationState.NORMAL_CHARGING -> Color(0xFF172E6E)
            BypassVerificationState.BYPASS_UNSAFE,
            BypassVerificationState.NO_ROOT,
            BypassVerificationState.NODE_MISSING -> Color(0xFF5C1111)
            else -> Color(0xFF1F1F23)
        },
        tween(550), label = "meshA"
    )
    val meshB by animateColorAsState(
        when (st) {
            BypassVerificationState.VERIFIED_BYPASS -> Color(0xFF0D8B7C)
            BypassVerificationState.BYPASS_SETTLING -> Color(0xFF0284C7)
            BypassVerificationState.NORMAL_CHARGING -> Color(0xFF2563EB)
            BypassVerificationState.BYPASS_UNSAFE,
            BypassVerificationState.NO_ROOT,
            BypassVerificationState.NODE_MISSING -> Color(0xFFDC2626)
            else -> Color(0xFF33333A)
        },
        tween(550), label = "meshB"
    )
    val meshC by animateColorAsState(
        when (st) {
            BypassVerificationState.VERIFIED_BYPASS -> emerald
            BypassVerificationState.BYPASS_SETTLING -> cyan
            BypassVerificationState.NORMAL_CHARGING -> Color(0xFF60A5FA)
            BypassVerificationState.BYPASS_UNSAFE,
            BypassVerificationState.NO_ROOT,
            BypassVerificationState.NODE_MISSING -> Color(0xFFF97316)
            else -> Color(0xFF71717A)
        },
        tween(550), label = "meshC"
    )

    val statusColor = when (st) {
        BypassVerificationState.VERIFIED_BYPASS -> emerald
        BypassVerificationState.BYPASS_SETTLING -> cyan
        BypassVerificationState.NORMAL_CHARGING -> Color(0xFF93C5FD)
        BypassVerificationState.BYPASS_UNSAFE,
        BypassVerificationState.NO_ROOT,
        BypassVerificationState.NODE_MISSING -> coral
        else -> Color(0xFFE4E4E7)
    }

    val pulse = rememberInfiniteTransition(label = "ddDot")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.42f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
        label = "dotAlpha"
    )
    val heroBackdrop = rememberLayerBackdrop()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(26.dp))
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .layerBackdrop(heroBackdrop)
                .background(Brush.linearGradient(listOf(meshA, meshB, meshA)))
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(meshC.copy(alpha = 0.60f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.20f),
                        radius = size.maxDimension * 0.54f
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.20f),
                    radius = size.maxDimension * 0.54f
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(11.dp)
                .drawBackdrop(
                    backdrop = heroBackdrop,
                    shape = { RoundedCornerShape(20.dp) },
                    effects = {
                        vibrancy()
                        blur(11.dp.toPx())
                        val minDim = size.minDimension
                        if (minDim > 8f) {
                            val maxR = minDim * 0.35f
                            lens(
                                refractionHeight = 14.dp.toPx().coerceAtMost(maxR),
                                refractionAmount = 20.dp.toPx().coerceAtMost(maxR),
                                depthEffect = true,
                                chromaticAberration = true
                            )
                        }
                    },
                    highlight = {
                        Highlight(
                            alpha = if (isDark) 0.54f else 0.72f,
                            style = HighlightStyle.Default(
                                intensity = 0.65f,
                                angle = (42f * PI / 180f).toFloat(),
                                falloff = 1.25f
                            )
                        )
                    },
                    shadow = { Shadow(radius = 12.dp, color = Color.Black.copy(alpha = 0.28f)) },
                    innerShadow = { InnerShadow(radius = 4.dp, alpha = 0.22f) },
                    onDrawSurface = { drawRect(Color(0xFF0A0D14).copy(alpha = if (isDark) 0.45f else 0.35f)) }
                )
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.30f))
                        .border(0.7.dp, statusColor.copy(alpha = 0.50f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = dotAlpha))
                    )
                    Text(
                        text = stringResource(telemetry.statusHeadlineRes).uppercase(Locale.getDefault()),
                        color = statusColor,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                        maxLines = 1
                    )
                }

                Text(
                    text = when {
                        guardActive -> stringResource(R.string.hero_guard_on)
                        telemetry.usbOnline -> stringResource(R.string.hero_usb_online)
                        else -> stringResource(R.string.hero_unplugged)
                    },
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.hero_battery_power),
                        color = Color.White.copy(alpha = 0.62f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = String.format(Locale.US, "%.2f", telemetry.batteryWatts),
                            color = Color.White,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1
                        )
                        Text(
                            text = stringResource(R.string.unit_watts_short),
                            color = Color.White.copy(alpha = 0.76f),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = String.format(Locale.US, "%+.0f mA", telemetry.displayCurrentMa),
                        color = statusColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1
                    )
                    Text(
                        text = stringResource(R.string.hero_node_status_fmt, telemetry.activeNodeRaw, telemetry.batteryStatus),
                        color = Color.White.copy(alpha = 0.66f),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Text(
                text = stringResource(telemetry.flowDescriptionRes),
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                PowerGlassChip(stringResource(R.string.chip_batt), if (telemetry.capacity >= 0) "${telemetry.capacity}%" else "--%", Modifier.weight(1f))
                PowerGlassChip(stringResource(R.string.chip_temp), String.format(Locale.US, "%.1f°C", telemetry.tempC), Modifier.weight(1f))
                PowerGlassChip(
                    stringResource(R.string.chip_volt),
                    if (telemetry.voltageV > 0.0) String.format(Locale.US, "%.2fV", telemetry.voltageV) else "--V",
                    Modifier.weight(1f)
                )
                if (telemetry.usbInputWatts != null) {
                    PowerGlassChip(stringResource(R.string.chip_usb_in), String.format(Locale.US, "%.1fW", telemetry.usbInputWatts), Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PowerGlassChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .border(0.6.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(13.dp))
            .padding(horizontal = 4.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = label, color = Color.White.copy(alpha = 0.60f), fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        Spacer(modifier = Modifier.height(2.dp))
        Text(text = value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false)
    }
}

/**
 * Real-time scrolling Wattage / Current waveform card from Direct Drive.
 */
@Composable
fun PowerWaveformCard(
    samples: List<TelemetrySample>,
    showWatts: Boolean,
    onToggleMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDark.current
    val accent = UltraPalette.accent(isDark)
    val emerald = UltraPalette.good(isDark)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(UltraPalette.cardBg(isDark))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (showWatts) stringResource(R.string.waveform_title_watts) else stringResource(R.string.waveform_title_ma),
                    color = UltraPalette.title(isDark),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.waveform_subtitle),
                    color = UltraPalette.summary(isDark),
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(UltraPalette.chipBg(isDark))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val wLabel = stringResource(R.string.unit_watts_short)
                val maLabel = stringResource(R.string.unit_ma_short)
                listOf(true to wLabel, false to maLabel).forEach { (isW, label) ->
                    val sel = showWatts == isW
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (sel) accent else Color.Transparent)
                            .clickable { onToggleMode(isW) }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (sel) Color.White else UltraPalette.summary(isDark),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        val values = samples.map { if (showWatts) it.batteryWatts else it.absCurrentMa }
        val maxVal = max(values.maxOrNull() ?: 0f, if (showWatts) 5f else 500f) * 1.15f
        val lineColor = if (samples.lastOrNull()?.bypassOn == true) emerald else accent
        val gridColor = UltraPalette.divider(isDark)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (isDark) Color(0xFF0E0E11) else Color(0xFFF3F4F8))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (showWatts) stringResource(R.string.waveform_max_w_fmt, maxVal) else stringResource(R.string.waveform_max_ma_fmt, maxVal),
                    color = UltraPalette.summary(isDark),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(emerald)
                    )
                    Text(
                        text = stringResource(R.string.waveform_bypass_zone),
                        color = emerald.copy(alpha = 0.92f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val topPad = 4.dp.toPx()
                    val botPad = 3.dp.toPx()
                    val plotH = (h - topPad - botPad).coerceAtLeast(1f)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                    for (i in 0..3) {
                        val y = topPad + plotH * (i / 3f)
                        drawLine(gridColor, Offset(0f, y), Offset(w, y), 1f, pathEffect = if (i in 1..2) dash else null)
                    }
                    val floorThreshold = if (showWatts) 0.8f else 150f
                    val floorY = topPad + plotH - (floorThreshold / maxVal).coerceIn(0f, 1f) * plotH
                    drawRect(
                        color = emerald.copy(alpha = 0.10f),
                        topLeft = Offset(0f, floorY),
                        size = androidx.compose.ui.geometry.Size(w, h - floorY)
                    )
                    if (values.size >= 2) {
                        val stepX = w / (values.size - 1).coerceAtLeast(1)
                        val strokePath = Path()
                        val fillPath = Path()
                        values.forEachIndexed { idx, v ->
                            val x = idx * stepX
                            val y = topPad + plotH - (v / maxVal).coerceIn(0f, 1f) * plotH
                            if (idx == 0) {
                                strokePath.moveTo(x, y)
                                fillPath.moveTo(x, h)
                                fillPath.lineTo(x, y)
                            } else {
                                strokePath.lineTo(x, y)
                                fillPath.lineTo(x, y)
                            }
                        }
                        fillPath.lineTo((values.size - 1) * stepX, h)
                        fillPath.close()
                        drawPath(fillPath, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)))
                        drawPath(strokePath, lineColor, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}
