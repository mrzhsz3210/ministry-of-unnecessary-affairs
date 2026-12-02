package com.nolan.ministry.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.nolan.ministry.domain.Delta
import java.util.Locale

internal val Pine = Color(0xFF193B32)
internal val PineDeep = Color(0xFF122D27)
internal val Parchment = Color(0xFFF3EBDA)
internal val Sheet = Color(0xFFFFF9ED)
internal val Ink = Color(0xFF292D25)
internal val Quiet = Color(0xFF5F6052)
internal val Brass = Color(0xFFE3C58A)
internal val Rule = Color(0xFFCCBEA1)
internal val Wax = Color(0xFF883D34)
internal val Serif = FontFamily.Serif
internal val Mono = FontFamily.Monospace
internal val Slip = RoundedCornerShape(3.dp)

internal fun serial(id: Long) = id.toString().padStart(5, '0')
internal fun dayNumber(day: Int) = String.format(Locale.ROOT, "%03d", day)
private fun Int.signed() = if (this > 0) "+$this" else toString()
internal fun Delta.caption(): String = listOf("财政" to funds, "满意" to satisfaction, "信誉" to reputation, "效率" to efficiency)
    .filter { it.second != 0 }.joinToString("　") { (key, value) -> key + value.signed() }
    .ifEmpty { "指标持平" }

@Composable
internal fun Head(text: String, modifier: Modifier = Modifier, size: Int = 24, color: Color = Ink) {
    Text(text, modifier, color = color, fontFamily = Serif, fontWeight = FontWeight.Bold,
        fontSize = size.sp, lineHeight = (size * 1.38f).sp)
}

@Composable
internal fun Copy(text: String, modifier: Modifier = Modifier, color: Color = Ink, size: Int = 15) {
    Text(text, modifier, color = color, fontSize = size.sp, lineHeight = (size * 1.53f).sp)
}

@Composable
internal fun Caption(text: String, modifier: Modifier = Modifier, color: Color = Quiet) {
    Text(text, modifier, color = color, fontSize = 12.sp, lineHeight = 18.sp)
}

@Composable
internal fun RuleLine(color: Color = Rule) = Spacer(Modifier.fillMaxWidth().height(1.dp).background(color))

@Composable
internal fun LabelRule(title: String, suffix: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Head(title, size = 19)
        Box(Modifier.weight(1f)) { RuleLine() }
        if (suffix.isNotEmpty()) Caption(suffix)
    }
}

@Composable
internal fun Paper(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(Sheet, Slip).border(1.dp, Rule, Slip)
        .padding(horizontal = 16.dp, vertical = 15.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
}

@Composable
internal fun Stamp(text: String, color: Color = Wax) {
    Text(text, Modifier.border(1.dp, color, RoundedCornerShape(2.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = color, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, fontFamily = Serif)
}

@Composable
internal fun Solid(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp), shape = Slip,
        colors = ButtonDefaults.buttonColors(containerColor = Pine, contentColor = Sheet)) {
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun Ghost(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), shape = Slip,
        border = BorderStroke(1.dp, Rule), colors = ButtonDefaults.outlinedButtonColors(contentColor = Pine)) {
        Text(text, fontSize = 15.sp)
    }
}

@Composable
internal fun TabStrip(options: List<String>, current: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().border(1.dp, Rule, Slip).clip(Slip).background(Sheet)) {
        options.forEachIndexed { idx, label ->
            val selected = idx == current
            Box(Modifier.weight(1f).background(if (selected) Pine else Color.Transparent)
                .clickable(role = Role.Tab) { onPick(idx) }.semantics { this.selected = selected }
                .heightIn(min = 46.dp).padding(horizontal = 2.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center) {
                Text(label, color = if (selected) Sheet else Quiet, textAlign = TextAlign.Center, fontSize = 14.sp)
            }
        }
    }
}

@Composable
internal fun DocketIcon(kind: Int, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(24.dp)) {
        val scale = size.minDimension / 24
        fun line(x: Int, y: Int, u: Int, v: Int) =
            drawLine(tint, Offset(x * scale, y * scale), Offset(u * scale, v * scale), 1.55f * scale)
        fun box(l: Int, t: Int, r: Int, b: Int) { line(l,t,r,t); line(r,t,r,b); line(r,b,l,b); line(l,b,l,t) }
        when (kind) {
            0 -> { line(3,13,21,13); box(4,13,20,16); line(6,16,6,21); line(18,16,18,21)
                line(9,11,9,8); line(6,8,12,8); line(6,8,8,4); line(8,4,11,4); line(11,4,13,8) }
            1 -> { box(4,6,20,18); line(4,6,12,13); line(12,13,20,6); line(4,18,9,13); line(20,18,15,13) }
            else -> { box(4,5,20,20); line(4,12,20,12); line(10,8,14,8); line(10,15,14,15); line(3,3,21,3) }
        }
    }
}

