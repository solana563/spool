package com.ubayanda.spool.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF000000)
val Card = Color(0xFF222222)
val Card2 = Color(0xFF3A3A3A)
val Lime = Color(0xFFABDC9C)
val Pink = Color(0xFFE5A0D2)
val Orange = Color(0xFFFF9F4A)
val Muted = Color(0xFF9A9A9A)
val Glass = Color(0x33FFFFFF)
val GlassEdge = Color(0x2EFFFFFF)

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 14.sp,
    color: Color = Color.White,
    bold: Boolean = false,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text, modifier, maxLines = maxLines,
        style = TextStyle(
            color = color, fontSize = size, fontFamily = FontFamily.SansSerif,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Normal,
        ),
    )
}

/** Translucent iOS-style pill or circle. */
@Composable
fun GlassBox(
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    color: Color = Glass,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    var m = modifier.clip(shape).background(color).border(1.dp, GlassEdge, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Box(m, contentAlignment = Alignment.Center, content = content)
}
