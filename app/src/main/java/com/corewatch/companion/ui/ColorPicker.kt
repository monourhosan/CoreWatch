package com.corewatch.companion.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

private val swatches = listOf(
    0xFFFFFFFF, 0xFFB8C4CF, 0xFF7D8A96, 0xFF000000,
    0xFFFF5A6E, 0xFFFF9F43, 0xFFFFD43B, 0xFF3DDC97,
    0xFF00C2A8, 0xFF4FA8FF, 0xFF3B5BFF, 0xFF9D8CFF, 0xFFFF6BD6,
)

private fun channel(c: Long, shift: Int) = ((c shr shift) and 0xFFL).toInt()
private fun argb(a: Int, r: Int, g: Int, b: Int): Long =
    (a.toLong() shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()

/** Colour as 0xAARRGGBB in a Long (the format watch faces are saved in). */
@Composable
fun ColorPicker(color: Long, onChange: (Long) -> Unit) {
    val a = channel(color, 24)
    val r = channel(color, 16)
    val g = channel(color, 8)
    val b = channel(color, 0)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            swatches.forEach { sw ->
                val selected = (sw and 0xFFFFFFL) == (color and 0xFFFFFFL)
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(sw.toInt()))
                        .border(if (selected) 3.dp else 1.dp, if (selected) Accent else Color(0x55FFFFFF), CircleShape)
                        .clickable { onChange(argb(a, channel(sw, 16), channel(sw, 8), channel(sw, 0))) },
                )
            }
        }
        ChannelSlider("R", r, Color(0xFFFF5A6E)) { onChange(argb(a, it, g, b)) }
        ChannelSlider("G", g, Color(0xFF3DDC97)) { onChange(argb(a, r, it, b)) }
        ChannelSlider("B", b, Color(0xFF4FA8FF)) { onChange(argb(a, r, g, it)) }
        ChannelSlider("Opacity", a, Color.White) { onChange(argb(it, r, g, b)) }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(color.toInt()))
                    .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(8.dp)),
            )
            var hex by remember(color) { mutableStateOf("%08X".format(color and 0xFFFFFFFFL)) }
            OutlinedTextField(
                value = hex,
                onValueChange = { input ->
                    hex = input.uppercase().removePrefix("#").take(8)
                    val v = hex.toLongOrNull(16)
                    if (v != null && hex.length == 6) onChange(0xFF000000L or v)
                    if (v != null && hex.length == 8) onChange(v)
                },
                label = { Text("Hex (AARRGGBB)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.width(180.dp),
            )
        }
    }
}

@Composable
private fun ChannelSlider(label: String, value: Int, tint: Color, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.bodySmall)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(thumbColor = tint, activeTrackColor = tint),
            modifier = Modifier.weight(1f),
        )
        Text(value.toString(), Modifier.width(36.dp), style = MaterialTheme.typography.bodySmall)
    }
}
