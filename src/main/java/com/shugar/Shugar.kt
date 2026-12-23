package com.shugar

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * The realistic Shugar. The picture never changes: the eyes and mouth are small patches cut from
 * her own drawings, placed over the face (the same idea as Candy's frame swapping).
 */
@Composable
fun ShugarLive(modifier: Modifier = Modifier, reduce: Boolean, talking: Boolean = false) {
    var eye by remember { mutableIntStateOf(0) }    // 0 open, 1 half, 2 closed
    var mouth by remember { mutableIntStateOf(0) }  // 0 as drawn, 1 ah, 2 oo, 3 smile
    LaunchedEffect(reduce) {
        eye = 0
        if (reduce) return@LaunchedEffect
        while (true) {
            delay(2200L + Random.nextInt(3000))
            eye = 1; delay(60)
            eye = 2; delay(70)
            eye = 1; delay(60)
            eye = 0
        }
    }
    LaunchedEffect(talking, reduce) {
        mouth = 0
        if (!talking || reduce) return@LaunchedEffect
        val seq = intArrayOf(1, 2, 3, 1, 0)
        var i = 0
        while (true) {
            mouth = seq[i % seq.size]
            i++
            delay(140)
        }
    }
    Ltr {
        BoxWithConstraints(modifier) {
            val w = maxWidth
            Image(painterResource(R.drawable.sh_base), null, Modifier.fillMaxWidth())
            val eyeRes = when (eye) {
                1 -> R.drawable.p_eyes_half
                2 -> R.drawable.p_eyes_closed
                else -> 0
            }
            if (eyeRes != 0) {
                Image(
                    painterResource(eyeRes), null,
                    Modifier.offset(w * 0.4537f, w * 0.1906f).size(w * 0.2807f, w * 0.2807f * (141f / 253f)),
                )
            }
            val mouthRes = when (mouth) {
                1 -> R.drawable.p_mouth_ah
                2 -> R.drawable.p_mouth_oo
                3 -> R.drawable.p_mouth_smile
                else -> 0
            }
            if (mouthRes != 0) {
                Image(
                    painterResource(mouthRes), null,
                    Modifier.offset(w * 0.5327f, w * 0.3094f).size(w * 0.1348f, w * 0.1348f * (85f / 121f)),
                )
            }
        }
    }
}

/** Round face-only picture, for headers. */
@Composable
fun FaceAvatar(size: Dp, modifier: Modifier = Modifier) {
    Ltr {
        Box(modifier.size(size).clip(CircleShape).background(Color.White.copy(alpha = 0.10f))) {
            val big = size * 3.1f
            Image(
                painterResource(R.drawable.sh_base), null,
                Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(big)
                    .offset(size * 0.5f - big * 0.57f, size * 0.5f - big * 0.30f),
            )
        }
    }
}

/** Peeking over the edge of a card (home screen). */
@Composable
fun ShugarPeek(size: Dp, reduce: Boolean, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "peek")
    val bob by t.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b",
    )
    Image(
        painterResource(R.drawable.sh_peek), null,
        modifier
            .wrapContentSize(Alignment.BottomEnd, unbounded = true)
            .size(size)
            .graphicsLayer { translationY = if (reduce) 0f else -bob * 6f * density },
    )
}

enum class Seat { LEDGE, HUG, CROSS }

/**
 * Chibi Shugar sitting on top of a card. The composable's height ends exactly where she sits,
 * so put it right above the card: her legs hang over the card (ledge) or her feet touch it.
 */
@Composable
fun ChibiSeat(seat: Seat, playing: Boolean, reduce: Boolean, width: Dp, modifier: Modifier = Modifier) {
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(playing, reduce, seat) {
        frame = 0
        while (seat == Seat.LEDGE && playing && !reduce) {
            delay(600)
            frame = 1 - frame
        }
    }
    val inf = rememberInfiniteTransition(label = "chibi")
    val sway by inf.animateFloat(
        -0.8f, 0.8f, infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s",
    )
    val breathe by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "b")
    val res: Int
    val ratio: Float
    val seatFrac: Float
    when (seat) {
        Seat.LEDGE -> {
            res = if (frame == 0) R.drawable.cb_ledge_a else R.drawable.cb_ledge_b
            ratio = 797f / 600f; seatFrac = 0.7194f
        }
        Seat.HUG -> { res = R.drawable.cb_hug; ratio = 762f / 640f; seatFrac = 0.985f }
        Seat.CROSS -> { res = R.drawable.cb_cross; ratio = 908f / 640f; seatFrac = 0.985f }
    }
    val h = width * ratio
    val rot = when {
        reduce -> 0f
        seat == Seat.LEDGE -> if (playing) sway else 0f
        else -> sway * 0.4f
    }
    val bob = if (reduce || seat == Seat.LEDGE) 0f else breathe * 2f
    Ltr {
        Box(modifier.width(width).height(h * seatFrac)) {
            Image(
                painterResource(res), null,
                Modifier
                    .wrapContentSize(Alignment.TopStart, unbounded = true)
                    .size(width, h)
                    .graphicsLayer {
                        rotationZ = rot
                        transformOrigin = TransformOrigin(0.5f, seatFrac)
                        translationY = bob * density
                    },
            )
        }
    }
}

private class Floaty(val x: Float, val k: Int, val s: Float, val ph: Float) {
    var t = 0f
}

/** Notes, stars and hearts that rise and fade. Put it over the area around Shugar. */
@Composable
fun Floaties(active: Boolean, modifier: Modifier = Modifier) {
    val bmps: List<ImageBitmap> = listOf(
        R.drawable.stk_note1, R.drawable.stk_note2, R.drawable.stk_note3, R.drawable.stk_note4,
        R.drawable.stk_star1, R.drawable.stk_star2, R.drawable.stk_heart1, R.drawable.stk_sparkle1,
    ).map { ImageBitmap.imageResource(it) }
    val list = remember { ArrayList<Floaty>() }
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(active) {
        var last = 0L
        var spawn = 0f
        while (true) {
            if (!active && list.isEmpty()) {
                delay(250)
                last = 0L
                continue
            }
            withFrameNanos { n ->
                val dt = if (last == 0L) 0f else (n - last) / 1e9f
                last = n
                if (active) {
                    spawn -= dt
                    if (spawn <= 0f) {
                        spawn = 0.4f
                        list.add(
                            Floaty(
                                0.45f + Random.nextFloat() * 0.5f,
                                Random.nextInt(bmps.size),
                                0.7f + Random.nextFloat() * 0.6f,
                                Random.nextFloat() * 6f,
                            )
                        )
                    }
                }
                val iter = list.iterator()
                while (iter.hasNext()) {
                    val f = iter.next()
                    f.t += dt
                    if (f.t > 3.2f) iter.remove()
                }
                tick = n
            }
        }
    }
    Canvas(modifier) {
        if (tick < 0L) return@Canvas
        for (f in list) {
            val a = sin(PI * (f.t / 3.2f)).toFloat().coerceIn(0f, 1f)
            val bm = bmps[f.k]
            val wpx = 30.dp.toPx() * f.s
            val hpx = wpx * bm.height / bm.width
            val x = f.x * size.width + sin(f.t * 2f + f.ph) * 12.dp.toPx() - wpx / 2f
            val y = size.height * 0.85f - f.t * 60.dp.toPx()
            drawImage(
                bm,
                dstOffset = IntOffset(x.toInt(), y.toInt()),
                dstSize = IntSize(wpx.toInt().coerceAtLeast(1), hpx.toInt().coerceAtLeast(1)),
                alpha = a,
            )
        }
    }
}
