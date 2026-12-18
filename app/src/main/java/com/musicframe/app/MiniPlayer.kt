package com.musicframe.app

import android.content.ComponentName
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** ตัวนับเปลี่ยนค่าเมื่อแก้การตั้งค่าธีม/กรอบ เพื่อให้ mini player อัปเดตทันทีโดยไม่ต้องเปิดแอปใหม่ */
object LaceLive {
    var version by mutableIntStateOf(0)
}

/** กรอบแบบแถบยาวสำหรับ mini player (ทำจากกรอบเต็มใบ ลำดับตรงกับ LaceFrames.all) */
private class MiniFrameSpec(
    val res: Int,
    val aspect: Float,
    val whiten: Float,
    val defaultColor: Color,
    // พื้นสีด้านใน (สัดส่วนของความกว้าง/สูงแถบ)
    val pl: Float, val pr: Float, val pt: Float, val pb: Float, val pCorner: Float,
    // พื้นที่วางปก ชื่อเพลง ปุ่ม
    val cl: Float, val cr: Float, val ct: Float, val cb: Float
)

private val MiniFrames = listOf(
    MiniFrameSpec(
        res = R.drawable.frame_mini_lace,
        aspect = 1551f / 330f,
        whiten = 0.4f,
        defaultColor = Color(0xFFF2A7C0),
        pl = 0.045f, pr = 0.045f, pt = 0.19f, pb = 0.10f, pCorner = 0.12f,
        cl = 0.075f, cr = 0.075f, ct = 0.24f, cb = 0.16f
    ),
    MiniFrameSpec(
        res = R.drawable.frame_mini_silver_3,
        aspect = 1880f / 400f,
        whiten = 0.25f,
        defaultColor = Color(0xFF9FB0C2),
        pl = 0.034f, pr = 0.034f, pt = 0.185f, pb = 0.185f, pCorner = 0.01f,
        cl = 0.06f, cr = 0.06f, ct = 0.215f, cb = 0.215f
    )
)

/**
 * mini player ลอยด้านล่างหน้าแรก โผล่เมื่อมีเพลงที่เล่น/พักอยู่และปิดหน้าเล่นเพลงเต็มแล้ว
 * - ธีมปกติ = แถบ liquid glass ตัวจริง
 * - เลือกกรอบลูกไม้/กรอบเงินในตั้งค่า = ใส่กรอบเดียวกันให้แถบนี้ พร้อมไล่สีตามปก
 */
@Composable
fun MiniPlayerHost(
    songs: List<Song>,
    visible: Boolean,
    onOpen: (Int) -> Unit,
    onShownChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var mediaId by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        var listener: Player.Listener? = null
        future.addListener({
            try {
                val c = future.get()
                controller = c
                mediaId = c.currentMediaItem?.mediaId
                playing = c.playWhenReady
                val l = object : Player.Listener {
                    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                        mediaId = item?.mediaId
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        playing = playWhenReady
                    }
                }
                c.addListener(l)
                listener = l
            } catch (e: Exception) {
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            listener?.let { controller?.removeListener(it) }
            controller = null
            MediaController.releaseFuture(future)
        }
    }

    val idx = songs.indexOfFirst { it.uri == mediaId }
    val song = songs.getOrNull(idx)
    val show = visible && song != null
    // เก็บเพลงล่าสุดไว้ให้แอนิเมชันตอนซ่อนยังมีข้อมูลวาด
    val last = remember { arrayOfNulls<Song>(1) }
    if (song != null) last[0] = song
    val shown = song ?: last[0]

    LaunchedEffect(show) { onShownChange(show) }

    val cover by produceState<ImageBitmap?>(null, shown?.uri) {
        value = shown?.let { s ->
            withContext(Dispatchers.IO) { Covers.load(ctx, s, 160)?.asImageBitmap() }
        }
    }
    val palette by produceState<List<Color>?>(null, cover) {
        value = cover?.let { c -> withContext(Dispatchers.Default) { extractLacePalette(c) } }
    }

    AnimatedVisibility(
        visible = show,
        modifier = modifier,
        enter = slideInVertically(tween(340)) { it } + fadeIn(tween(260)),
        exit = slideOutVertically(tween(260)) { it } + fadeOut(tween(200))
    ) {
        if (shown != null) {
            MiniBar(
                song = shown,
                cover = cover,
                palette = palette,
                playing = playing,
                onOpen = { if (idx >= 0) onOpen(idx) },
                onPrev = {
                    controller?.let { c ->
                        val cur = c.currentMediaItemIndex
                        if (c.currentPosition > 3000L || cur == 0) c.seekTo(0L) else c.seekTo(cur - 1, 0L)
                        if (c.playbackState == Player.STATE_IDLE) {
                            c.prepare()
                            c.play()
                        }
                    }
                },
                onToggle = {
                    controller?.let { c -> if (c.playWhenReady) c.pause() else c.play() }
                },
                onNext = {
                    controller?.let { c ->
                        val cur = c.currentMediaItemIndex
                        if (cur < c.mediaItemCount - 1) c.seekTo(cur + 1, 0L)
                        if (c.playbackState == Player.STATE_IDLE) {
                            c.prepare()
                            c.play()
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun MiniBar(
    song: Song,
    cover: ImageBitmap?,
    palette: List<Color>?,
    playing: Boolean,
    onOpen: () -> Unit,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit
) {
    val ctx = LocalContext.current
    val ver = LaceLive.version
    val laceOn = remember(ver) { LacePrefs.enabled(ctx) }
    val frameIdx = remember(ver) { LacePrefs.frame(ctx) }
    val follow = remember(ver) { LacePrefs.follow(ctx) }
    val spec = if (laceOn) MiniFrames.getOrNull(frameIdx) ?: MiniFrames[0] else null

    val fallback = spec?.defaultColor ?: Color(0xFF9FB0C2)
    val states = (0 until 8).map { i ->
        animateColorAsState(
            targetValue = if (follow) palette?.getOrNull(i) ?: fallback else fallback,
            animationSpec = tween(900),
            label = "miniPal$i"
        )
    }
    val cache = remember { LaceGradCache() }
    val openL by rememberUpdatedState(onOpen)

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 12.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        val barW = minOf(maxWidth - 24.dp, 420.dp)
        val barH = if (spec != null) barW / spec.aspect else 64.dp
        val tapModifier = Modifier.pointerInput(Unit) { detectTapGestures(onTap = { openL() }) }

        if (spec == null) {
            // ธีมปกติ: แถบ liquid glass ตัวจริง
            Glass(
                modifier = Modifier.width(barW).height(barH).then(tapModifier),
                radius = barH / 2,
                dim = 0.22f
            ) {
                MiniRow(
                    song = song,
                    cover = cover,
                    playing = playing,
                    innerH = barH - 16.dp,
                    modifier = Modifier.matchParentSize().padding(horizontal = 12.dp, vertical = 8.dp),
                    onPrev = onPrev,
                    onToggle = onToggle,
                    onNext = onNext
                )
            }
        } else {
            Box(Modifier.width(barW).height(barH).then(tapModifier)) {
                // พื้นสีไล่เฉดจากปก (อยู่ใต้กรอบ)
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(
                            start = barW * spec.pl,
                            end = barW * spec.pr,
                            top = barH * spec.pt,
                            bottom = barH * spec.pb
                        )
                        .clip(RoundedCornerShape(barH * spec.pCorner))
                        .drawBehind {
                            cache.ensure(IntArray(8) { states[it].value.toArgb() }, spec.whiten)
                            cache.panel?.let {
                                drawImage(
                                    it,
                                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                    alpha = 0.92f,
                                    filterQuality = FilterQuality.Low
                                )
                            }
                            drawRect(Color.Black.copy(alpha = 0.18f))
                        }
                )
                // กรอบ (ย้อมสีไล่เฉดเดียวกับพื้น)
                Image(
                    painter = painterResource(spec.res),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            cache.ensure(IntArray(8) { states[it].value.toArgb() }, spec.whiten)
                            cache.lace?.let {
                                drawImage(
                                    it,
                                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                    filterQuality = FilterQuality.Low,
                                    blendMode = BlendMode.Modulate
                                )
                            }
                        }
                )
                MiniRow(
                    song = song,
                    cover = cover,
                    playing = playing,
                    innerH = barH * (1f - spec.ct - spec.cb),
                    modifier = Modifier
                        .matchParentSize()
                        .padding(
                            start = barW * spec.cl,
                            end = barW * spec.cr,
                            top = barH * spec.ct,
                            bottom = barH * spec.cb
                        ),
                    onPrev = onPrev,
                    onToggle = onToggle,
                    onNext = onNext
                )
            }
        }
    }
}

@Composable
private fun MiniRow(
    song: Song,
    cover: ImageBitmap?,
    playing: Boolean,
    innerH: Dp,
    modifier: Modifier,
    onPrev: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(innerH)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF5BA3D0), Color(0xFFF2B38F))))
                .border(1.5.dp, Color.White.copy(alpha = 0.55f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text("♪", color = Color.White.copy(alpha = 0.8f), fontSize = 18.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (song.artist.isNotBlank()) {
                Text(
                    song.artist,
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        MiniButton(kind = 0, diameter = innerH * 0.82f, filled = false, onClick = onPrev)
        Spacer(Modifier.width(5.dp))
        MiniButton(kind = if (playing) 1 else 2, diameter = innerH, filled = true, onClick = onToggle)
        Spacer(Modifier.width(5.dp))
        MiniButton(kind = 3, diameter = innerH * 0.82f, filled = false, onClick = onNext)
    }
}

/** kind: 0 = ก่อนหน้า, 1 = หยุดชั่วคราว, 2 = เล่น, 3 = ถัดไป */
@Composable
private fun MiniButton(kind: Int, diameter: Dp, filled: Boolean, onClick: () -> Unit) {
    val cb by rememberUpdatedState(onClick)
    Box(
        Modifier
            .size(diameter)
            .clip(CircleShape)
            .background(if (filled) Color.White.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.32f))
            .pointerInput(Unit) { detectTapGestures(onTap = { cb() }) },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(diameter * 0.5f)) {
            val col = if (filled) Color(0xFF1B1B1F) else Color.White
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            when (kind) {
                0 -> {
                    val tw = w * 0.36f
                    miniTri(col, cx - tw, cx, cy, h * 0.30f)
                    miniTri(col, cx, cx + tw, cy, h * 0.30f)
                }
                3 -> {
                    val tw = w * 0.36f
                    miniTri(col, cx, cx - tw, cy, h * 0.30f)
                    miniTri(col, cx + tw, cx, cy, h * 0.30f)
                }
                1 -> {
                    val bw = w * 0.24f
                    val bh = h * 0.80f
                    drawRoundRect(
                        col,
                        topLeft = Offset(cx - w * 0.30f, cy - bh / 2f),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(bw / 2f, bw / 2f)
                    )
                    drawRoundRect(
                        col,
                        topLeft = Offset(cx + w * 0.06f, cy - bh / 2f),
                        size = Size(bw, bh),
                        cornerRadius = CornerRadius(bw / 2f, bw / 2f)
                    )
                }
                else -> miniTri(col, cx + w * 0.32f, cx - w * 0.26f, cy, h * 0.36f)
            }
        }
    }
}

private fun DrawScope.miniTri(color: Color, tipX: Float, baseX: Float, cy: Float, hh: Float) {
    val p = Path().apply {
        moveTo(tipX, cy)
        lineTo(baseX, cy - hh)
        lineTo(baseX, cy + hh)
        close()
    }
    drawPath(p, color)
    drawPath(p, color, style = Stroke(width = hh * 0.3f, join = StrokeJoin.Round))
}
