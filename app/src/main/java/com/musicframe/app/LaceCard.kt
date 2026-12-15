package com.musicframe.app

import android.content.Context
import android.view.TextureView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer

/** เก็บค่าธีมลูกไม้ไว้ในเครื่อง (แยกไฟล์ ไม่ยุ่งกับระบบตั้งค่าเดิม) */
object LacePrefs {
    private const val FILE = "lace_theme"

    fun enabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun setEnabled(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("enabled", v).apply()
    }

    /** true = สีกรอบ/การ์ดเปลี่ยนตามปก, false = ชมพูคงที่ */
    fun follow(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("follow", true)

    fun setFollow(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("follow", v).apply()
    }
}

private val LacePink = Color(0xFFF2A7C0)

/**
 * การ์ดเครื่องเล่นเพลงสไตล์ลูกไม้ + โบว์ (สัดส่วน 2:1 วางกลางจอแนวตั้ง)
 * กรอบ res/drawable-nodpi/lace_frame.png เป็นรูปขาว/เทาพื้นโปร่งใส แล้วย้อมสีด้วย BlendMode.Modulate
 */
@Composable
fun LaceCard(
    title: String,
    artist: String,
    cover: ImageBitmap?,
    videoPlayer: ExoPlayer?,
    videoAspect: Float,
    onVideoView: (TextureView) -> Unit,
    tintTarget: Color?,
    posMs: Long,
    progress: () -> Float,
    isPlaying: Boolean,
    flashAlpha: () -> Float,
    flashIcon: String,
    tiltX: () -> Float,
    tiltY: () -> Float,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeekPreview: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onSeekCancel: () -> Unit,
    onCoverLongPress: () -> Unit,
    onTitleLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val base by animateColorAsState(
        targetValue = tintTarget ?: LacePink,
        animationSpec = tween(900),
        label = "laceBase"
    )
    val laceColor = lerp(base, Color.White, 0.55f)
    val toggleL by rememberUpdatedState(onToggle)
    val coverLongL by rememberUpdatedState(onCoverLongPress)
    val titleLongL by rememberUpdatedState(onTitleLongPress)
    val previewL by rememberUpdatedState(onSeekPreview)
    val commitL by rememberUpdatedState(onSeekCommit)
    val cancelL by rememberUpdatedState(onSeekCancel)
    val textStyle = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, 2f), 6f))

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(2f)) {
        val w = maxWidth
        val h = maxHeight
        val k = w.value / 344f

        // 1) พื้นการ์ด (ไล่สีตามปก) อยู่ใต้ลูกไม้
        Box(
            Modifier
                .matchParentSize()
                .padding(start = w * 0.09f, end = w * 0.09f, top = h * 0.17f, bottom = h * 0.15f)
                .clip(RoundedCornerShape(h * 0.13f))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            lerp(base, Color.White, 0.30f).copy(alpha = 0.78f),
                            base.copy(alpha = 0.72f)
                        )
                    )
                )
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                            center = Offset(
                                size.width * (0.5f + tiltX() * 0.8f),
                                size.height * (0.4f + tiltY() * 0.5f)
                            ),
                            radius = size.width * 0.7f
                        )
                    )
                }
        )

        // 2) กรอบลูกไม้ + โบว์ (ย้อมสี)
        Image(
            painter = painterResource(R.drawable.lace_frame),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(laceColor, BlendMode.Modulate),
            modifier = Modifier.matchParentSize()
        )

        // 3) เนื้อหา: ปก + ชื่อเพลง / แถบความคืบหน้า / ปุ่มควบคุม
        val coverSize = h * 0.30f
        Column(
            Modifier
                .matchParentSize()
                .padding(start = w * 0.155f, end = w * 0.13f, top = h * 0.235f, bottom = h * 0.17f),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val coverShape = RoundedCornerShape(coverSize * 0.22f)
                Box(
                    Modifier
                        .size(coverSize)
                        .clip(coverShape)
                        .background(Brush.linearGradient(listOf(Color(0xFF5BA3D0), Color(0xFFF2B38F))))
                        .border(2.dp, Color.White.copy(alpha = 0.55f), coverShape)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { toggleL() },
                                onLongPress = { coverLongL() }
                            )
                        },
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
                        Text("♪", color = Color.White.copy(alpha = 0.7f), fontSize = (26f * k).sp)
                    }
                    if (videoPlayer != null) {
                        VideoFill(videoPlayer, videoAspect, Modifier.fillMaxSize(), onView = onVideoView)
                    }
                    Text(
                        flashIcon,
                        color = Color.White,
                        fontSize = (22f * k).sp,
                        modifier = Modifier.graphicsLayer { alpha = flashAlpha() }
                    )
                }
                Spacer(Modifier.width(w * 0.03f))
                Column(
                    Modifier
                        .weight(1f)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { toggleL() },
                                onLongPress = { titleLongL() }
                            )
                        }
                ) {
                    Text(
                        title,
                        color = Color.White,
                        fontWeight = FontWeight.Medium,
                        fontSize = (15f * k).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = textStyle
                    )
                    Text(
                        artist,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = (13f * k).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = textStyle
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().height(h * 0.09f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { off -> commitL((off.x / size.width).coerceIn(0f, 1f)) }
                            )
                        }
                        .pointerInput(Unit) {
                            var last = 0f
                            detectDragGestures(
                                onDragStart = { off ->
                                    last = (off.x / size.width).coerceIn(0f, 1f)
                                    previewL(last)
                                },
                                onDragEnd = { commitL(last) },
                                onDragCancel = { cancelL() }
                            ) { change, _ ->
                                change.consume()
                                last = (change.position.x / size.width).coerceIn(0f, 1f)
                                previewL(last)
                            }
                        }
                ) {
                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(6.dp * k)
                            .align(Alignment.Center)
                    ) {
                        val r = size.height / 2f
                        drawRoundRect(
                            Color.White.copy(alpha = 0.38f),
                            size = size,
                            cornerRadius = CornerRadius(r, r)
                        )
                        val p = progress().coerceIn(0f, 1f)
                        val fw = (size.width * p).coerceAtLeast(size.height)
                        drawRoundRect(
                            Color.White.copy(alpha = 0.95f),
                            size = Size(fw, size.height),
                            cornerRadius = CornerRadius(r, r)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp * k))
                Text(
                    fmtTime(posMs),
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = (11f * k).sp,
                    fontFamily = FontFamily.Monospace,
                    style = textStyle
                )
            }

            Row(
                Modifier.fillMaxWidth().height(h * 0.19f),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LaceButton(kind = 0, onClick = onPrev)
                LaceButton(kind = if (isPlaying) 1 else 2, onClick = onToggle)
                LaceButton(kind = 3, onClick = onNext)
            }
        }
    }
}

/** kind: 0 = ก่อนหน้า, 1 = หยุดชั่วคราว, 2 = เล่น, 3 = ถัดไป */
@Composable
private fun LaceButton(kind: Int, onClick: () -> Unit) {
    val cb by rememberUpdatedState(onClick)
    Canvas(
        Modifier
            .width(56.dp)
            .fillMaxHeight()
            .pointerInput(Unit) { detectTapGestures(onTap = { cb() }) }
    ) {
        val s = size.height
        val cx = size.width / 2f
        val cy = size.height / 2f
        val col = Color.White.copy(alpha = 0.95f)
        when (kind) {
            0 -> {
                val tw = s * 0.34f
                val hh = s * 0.30f
                laceTri(col, cx - tw, cx, cy, hh)
                laceTri(col, cx, cx + tw, cy, hh)
            }
            3 -> {
                val tw = s * 0.34f
                val hh = s * 0.30f
                laceTri(col, cx, cx - tw, cy, hh)
                laceTri(col, cx + tw, cx, cy, hh)
            }
            1 -> {
                val bw = s * 0.22f
                val bh = s * 0.80f
                drawRoundRect(
                    col,
                    topLeft = Offset(cx - s * 0.30f, cy - bh / 2f),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(bw / 2f, bw / 2f)
                )
                drawRoundRect(
                    col,
                    topLeft = Offset(cx + s * 0.08f, cy - bh / 2f),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(bw / 2f, bw / 2f)
                )
            }
            else -> {
                laceTri(col, cx + s * 0.30f, cx - s * 0.26f, cy, s * 0.34f)
            }
        }
    }
}

/** สามเหลี่ยมมุมมน: tipX = ปลายแหลม, baseX = ด้านฐาน */
private fun DrawScope.laceTri(color: Color, tipX: Float, baseX: Float, cy: Float, hh: Float) {
    val p = Path().apply {
        moveTo(tipX, cy)
        lineTo(baseX, cy - hh)
        lineTo(baseX, cy + hh)
        close()
    }
    drawPath(p, color)
    drawPath(p, color, style = Stroke(width = hh * 0.35f, join = StrokeJoin.Round))
}
