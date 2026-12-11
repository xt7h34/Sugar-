package com.shugar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Cairo = FontFamily(
    Font(R.font.cairo_light, FontWeight.Normal),
    Font(R.font.cairo_bold, FontWeight.Bold),
)
val Pink = Color(0xFFFF6FB5)
val Violet = Color(0xFF7A4CFF)
val Deep = Color(0xFF150A2A)
val Mid = Color(0xFF2B1553)
val Soft = Color(0xFFCDB8EE)

/** Frosted-glass surface: translucent fill and a thin light border. */
fun Modifier.glass(shape: Shape = RoundedCornerShape(22.dp), alpha: Float = 0.10f): Modifier =
    this.clip(shape)
        .background(Color.White.copy(alpha = alpha))
        .border(1.dp, Color.White.copy(alpha = 0.16f), shape)

/** Nearly solid dark panel (nav bar, mini player, cards that sit over a picture). */
fun Modifier.panel(shape: Shape = RoundedCornerShape(22.dp), alpha: Float = 0.90f): Modifier =
    this.clip(shape)
        .background(Deep.copy(alpha = alpha))
        .border(1.dp, Color.White.copy(alpha = 0.14f), shape)

/** Fades the bottom of a picture to transparent, so a cropped edge does not show. */
fun Modifier.fadeBottom(fraction: Float = 0.25f): Modifier =
    this.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Black, (1f - fraction) to Color.Black, 1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }

@Composable
fun T(
    text: String,
    size: Int = 14,
    bold: Boolean = false,
    color: Color = Color.White,
    modifier: Modifier = Modifier,
    align: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
) {
    Text(
        text = text,
        color = color,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = Cairo,
        modifier = modifier,
        textAlign = align,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** Some drawings need left-to-right maths (offsets from the left edge) even inside an Arabic screen. */
@Composable
fun Ltr(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { content() }
}

@Composable
fun Background() {
    Box(Modifier.fillMaxSize().background(Deep)) {
        Image(
            painterResource(R.drawable.bg_room), null,
            Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Mid.copy(alpha = 0.55f), Deep.copy(alpha = 0.90f)))
            )
        )
    }
}

/** A picture from the server (cover art). Shows nothing until it is downloaded. */
@Composable
fun CoverImage(url: String?, modifier: Modifier = Modifier) {
    if (url.isNullOrBlank()) return
    var bmp by remember(url) { mutableStateOf(CoverCache.peek(url)) }
    LaunchedEffect(url) { if (bmp == null) bmp = CoverCache.load(url) }
    bmp?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) }
}

@Composable
fun Cover(song: Song, size: Dp, radius: Dp = 14.dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(Brush.linearGradient(listOf(song.c1, song.c2)))
    ) { CoverImage(song.coverUrl, Modifier.fillMaxSize()) }
}

@Composable
fun Dot(size: Dp, color: Color) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}
