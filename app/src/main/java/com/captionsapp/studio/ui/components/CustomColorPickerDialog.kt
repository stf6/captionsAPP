package com.captionsapp.studio.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary

private fun argbToHex6(argb: Int): String {
    return "#%06X".format(argb and 0x00FFFFFF)
}

private fun parseHexColorOrNull(raw: String): Int? {
    val clean = raw.trim().removePrefix("#")
    if (clean.length != 6) return null
    return try {
        (0xFF000000L or clean.toLong(16)).toInt()
    } catch (_: Throwable) {
        null
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomColorPickerDialog(
    title: String = "Custom Color Picker",
    initialColorArgb: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val initialHsv = remember(initialColorArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialColorArgb, it) }
    }
    var hue by remember { mutableFloatStateOf(initialHsv[0].coerceIn(0f, 360f)) }
    var sat by remember { mutableFloatStateOf(initialHsv[1].coerceIn(0f, 1f)) }
    var value by remember { mutableFloatStateOf(initialHsv[2].coerceIn(0f, 1f)) }

    val currentArgb = AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, value))
    val currentColor = Color(currentArgb)
    var hexText by remember { mutableStateOf(argbToHex6(initialColorArgb)) }

    fun syncHexFromHsv() {
        val c = AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, value))
        hexText = argbToHex6(c)
    }

    fun applyArgb(argb: Int) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(argb, hsv)
        hue = hsv[0].coerceIn(0f, 360f)
        sat = hsv[1].coerceIn(0f, 1f)
        value = hsv[2].coerceIn(0f, 1f)
        hexText = argbToHex6(argb)
    }

    val quickSwatches = remember {
        listOf(
            0xFFF47AD4.toInt(),
            0xFFFF4FD8.toInt(),
            0xFFFF5C77.toInt(),
            0xFFFF8C42.toInt(),
            0xFFFFD166.toInt(),
            0xFF5CE8B5.toInt(),
            0xFF47E8FF.toInt(),
            0xFF5AA9FF.toInt(),
            0xFFA77BFF.toInt(),
            0xFFFFFFFF.toInt()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelDark,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(currentColor)
                        .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                )
                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Interactive 2D Saturation (X) x Brightness (Y) Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, BorderDark, RoundedCornerShape(10.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { pos ->
                                sat = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                value = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                syncHexFromHsv()
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                val pos = change.position
                                sat = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                value = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                syncHexFromHsv()
                                change.consume()
                            }
                        }
                ) {
                    val pureHueColor = Color(AndroidColor.HSVToColor(255, floatArrayOf(hue, 1f, 1f)))
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Horizontal White -> Pure Hue gradient
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.White, pureHueColor)
                            )
                        )
                        // Vertical Transparent -> Black gradient
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black)
                            )
                        )
                        // Cursor reticle
                        val cx = sat * size.width
                        val cy = (1f - value) * size.height
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.65f),
                            radius = 10.dp.toPx(),
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.5.dp.toPx())
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 8.dp.toPx(),
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                // 2. Full-Spectrum Hue Slider Bar (0°..360°)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { pos ->
                                hue = ((pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) * 360f
                                syncHexFromHsv()
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                hue = ((change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)) * 360f
                                syncHexFromHsv()
                                change.consume()
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color(0xFFFF0000),
                                    Color(0xFFFFFF00),
                                    Color(0xFF00FF00),
                                    Color(0xFF00FFFF),
                                    Color(0xFF0000FF),
                                    Color(0xFFFF00FF),
                                    Color(0xFFFF0000)
                                )
                            ),
                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                        )
                        val thumbX = ((hue / 360f).coerceIn(0f, 1f)) * size.width
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.55f),
                            radius = 11.dp.toPx(),
                            center = Offset(thumbX.coerceIn(10.dp.toPx(), size.width - 10.dp.toPx()), size.height / 2f)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 9.dp.toPx(),
                            center = Offset(thumbX.coerceIn(10.dp.toPx(), size.width - 10.dp.toPx()), size.height / 2f)
                        )
                    }
                }

                // 3. Live Hex Code Input + Live Button Preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = hexText,
                        onValueChange = { input ->
                            val filtered = input.uppercase().take(7)
                            hexText = filtered
                            parseHexColorOrNull(filtered)?.let { parsed ->
                                val hsv = FloatArray(3)
                                AndroidColor.colorToHSV(parsed, hsv)
                                hue = hsv[0]
                                sat = hsv[1]
                                value = hsv[2]
                            }
                        },
                        label = { Text("HEX", fontSize = 10.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = currentColor,
                            unfocusedBorderColor = BorderDark,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = BgDark,
                            unfocusedContainerColor = BgDark,
                            focusedLabelColor = currentColor,
                            unfocusedLabelColor = TextMuted
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(currentColor)
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val lum = (0.299f * AndroidColor.red(currentArgb) +
                            0.587f * AndroidColor.green(currentArgb) +
                            0.114f * AndroidColor.blue(currentArgb)) / 255f
                        Text(
                            text = "Preview",
                            color = if (lum > 0.58f) Color(0xFF130B12) else Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // 4. Quick Favorite Swatches
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickSwatches.forEach { sw ->
                        val active = (sw and 0x00FFFFFF) == (currentArgb and 0x00FFFFFF)
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(sw))
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape
                                )
                                .clickable { applyArgb(sw) }
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextMuted)
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(currentArgb) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = currentColor,
                    contentColor = Color(0xFF130B12)
                ),
                shape = RoundedCornerShape(9.dp)
            ) {
                val lum = (0.299f * AndroidColor.red(currentArgb) +
                    0.587f * AndroidColor.green(currentArgb) +
                    0.114f * AndroidColor.blue(currentArgb)) / 255f
                Text(
                    text = "Apply",
                    color = if (lum > 0.55f) Color(0xFF130B12) else Color.White,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
