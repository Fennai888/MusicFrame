package com.musicframe.app

import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.roundToInt

/** เก็บค่าธีมลูกไม้ไว้ในเครื่อง (แยกไฟล์ ไม่ยุ่งกับระบบตั้งค่าเดิม) */
object LacePrefs {
    private const val FILE = "lace_theme"

    fun enabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("enabled", false)

    fun setEnabled(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("enabled", v).apply()
    }

    /** กรอบที่เลือก: ดูรายการใน LaceFrames.all */
    fun frame(ctx: Context): Int =
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt("frame", 0)
            .coerceIn(0, LaceFrames.all.size - 1)

    fun setFrame(ctx: Context, v: Int) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putInt("frame", v).apply()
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
 * รายละเอียดของกรอบแต่ละแบบ
 * ct/cb/cl/cr = พื้นที่วางเนื้อหา (สัดส่วนของการ์ด วัดจากขอบรูปกรอบ)
 * panel = พื้นการ์ดแยกใต้กรอบ (เฉพาะกรอบลูกไม้ที่ตรงกลางโปร่ง) ถ้า null แปลว่ากรอบมีพื้นกระจกในตัวอยู่แล้ว
 */
class LaceFrameSpec(
    val name: String,
    val res: Int,
    val aspect: Float,
    val cl: Float,
    val ct: Float,
    val cr: Float,
    val cb: Float,
    val panel: FloatArray?, // start, top, end, bottom
    val whiten: Float
)

object LaceFrames {
    val all: List<LaceFrameSpec> = listOf(
        LaceFrameSpec(
            name = "ลูกไม้ + โบว์",
            res = R.drawable.lace_frame,
            aspect = 2f,
            cl = 0.155f, ct = 0.235f, cr = 0.13f, cb = 0.17f,
            panel = floatArrayOf(0.09f, 0.17f, 0.09f, 0.15f),
            whiten = 0.4f
        ),
        LaceFrameSpec(
            name = "กรอบเงิน (สี่เหลี่ยม)",
            res = R.drawable.frame_silver_1,
            aspect = 1.9227f,
            cl = 0.131f, ct = 0.241f, cr = 0.126f, cb = 0.227f,
            panel = null,
            whiten = 0.2f
        ),
        LaceFrameSpec(
            name = "กรอบเงิน (โค้งหยัก)",
            res = R.drawable.frame_silver_2,
            aspect = 1.7521f,
            cl = 0.186f, ct = 0.277f, cr = 0.185f, cb = 0.242f,
            panel = null,
            whiten = 0.2f
        ),
        LaceFrameSpec(
            name = "กรอบเงิน (ลายหรู)",
            res = R.drawable.frame_silver_3,
            aspect = 1.9199f,
            cl = 0.125f, ct = 0.24f, cr = 0.125f, cb = 0.24f,
            panel = null,
            whiten = 0.25f
        )
    )
}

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
    palette: List<Color>?,
    frameIndex: Int,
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
    // สี 8 จุด (4 คอลัมน์ x 2 แถว) จากปก เปลี่ยนค่อยๆ ไล่ทีละสี แล้วอ่านตอนวาดเท่านั้น
    val colorStates = (0 until GC * GR).map { i ->
        animateColorAsState(
            targetValue = palette?.getOrNull(i) ?: LacePink,
            animationSpec = tween(900),
            label = "lacePal$i"
        )
    }
    val gradCache = remember { LaceGradCache() }
    val spec = LaceFrames.all[frameIndex.coerceIn(0, LaceFrames.all.size - 1)]
    val toggleL by rememberUpdatedState(onToggle)
    val coverLongL by rememberUpdatedState(onCoverLongPress)
    val titleLongL by rememberUpdatedState(onTitleLongPress)
    val previewL by rememberUpdatedState(onSeekPreview)
    val commitL by rememberUpdatedState(onSeekCommit)
    val cancelL by rememberUpdatedState(onSeekCancel)
    val textStyle = TextStyle(shadow = Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, 2f), 6f))

    BoxWithConstraints(modifier.fillMaxWidth().aspectRatio(spec.aspect)) {
        val w = maxWidth
        val h = maxHeight
        val cw = w * (1f - spec.cl - spec.cr)   // ความกว้างพื้นที่เนื้อหา
        val ch = h * (1f - spec.ct - spec.cb)   // ความสูงพื้นที่เนื้อหา
        val k = cw.value / 246f                 // ตัวคูณขนาดตัวอักษร (246dp = ขนาดที่ออกแบบไว้ตอนแรก)

        // 1) พื้นการ์ด (ไล่สีตามปก) อยู่ใต้ลูกไม้
        val pn = spec.panel
        if (pn != null) {
            Box(
                Modifier
                    .matchParentSize()
                    .padding(start = w * pn[0], top = h * pn[1], end = w * pn[2], bottom = h * pn[3])
                    .clip(RoundedCornerShape(h * 0.13f))
                    .drawBehind {
                        gradCache.ensure(IntArray(colorStates.size) { colorStates[it].value.toArgb() }, spec.whiten)
                        gradCache.panel?.let {
                            drawImage(
                                it,
                                dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                alpha = 0.90f,
                                filterQuality = FilterQuality.Low
                            )
                        }
                        // ลดความสว่างลงนิดหน่อย ให้ตัวหนังสือสีขาวอ่านง่ายแม้ปกเป็นสีขาว
                        drawRect(Color.Black.copy(alpha = 0.16f))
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
        }

        // 2) กรอบลูกไม้ + โบว์ (ย้อมสี)
        Image(
            painter = painterResource(spec.res),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    gradCache.ensure(IntArray(colorStates.size) { colorStates[it].value.toArgb() }, spec.whiten)
                    gradCache.lace?.let {
                        // คูณสีไล่เฉดทับลวดลายลูกไม้ (เฉพาะส่วนที่มีลูกไม้ ส่วนโปร่งใสยังโปร่งใส)
                        drawImage(
                            it,
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                            filterQuality = FilterQuality.Low,
                            blendMode = BlendMode.Modulate
                        )
                    }
                }
        )

        // 3) เนื้อหา: ปก + ชื่อเพลง / แถบความคืบหน้า / ปุ่มควบคุม
        val coverSize = ch * 0.50f
        Column(
            Modifier
                .matchParentSize()
                .padding(start = w * spec.cl, end = w * spec.cr, top = h * spec.ct, bottom = h * spec.cb),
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
                Spacer(Modifier.width(cw * 0.04f))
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
                Modifier.fillMaxWidth().height(ch * 0.15f),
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
                Modifier.fillMaxWidth().height(ch * 0.32f),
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


// ---------- สีไล่เฉดจากปก ----------

private const val GC = 4   // จำนวนคอลัมน์ของจุดสี
private const val GR = 2   // จำนวนแถวของจุดสี (การ์ดสัดส่วน 2:1 เซลล์จึงเป็นสี่เหลี่ยมจัตุรัส)
private const val GW = 64  // ความละเอียดภาพไล่เฉด (เล็กมาก แล้วขยายแบบนุ่ม)
private const val GH = 32

private class LaceGradCache {
    private var key: IntArray? = null
    private var keyWhiten = -1f
    var panel: ImageBitmap? = null
    var lace: ImageBitmap? = null

    fun ensure(cols: IntArray, whiten: Float) {
        val k = key
        if (k != null && keyWhiten == whiten && k.contentEquals(cols)) return
        key = cols.copyOf()
        keyWhiten = whiten
        panel = buildLaceGradient(cols, 0f)
        lace = buildLaceGradient(cols, whiten)
    }
}

/** แบ่งปกเป็นตาราง GC x GR ช่อง แล้วหาสีเด่นของแต่ละช่อง (ช่องที่สีสดจะมีน้ำหนักมากกว่า) */
fun extractLacePalette(img: ImageBitmap): List<Color>? {
    return try {
        val src = img.asAndroidBitmap()
        val cw = 16
        val mid = Bitmap.createScaledBitmap(src, GC * cw * 4, GR * cw * 4, true)
        val small = Bitmap.createScaledBitmap(mid, GC * cw, GR * cw, true)
        val out = ArrayList<Color>(GC * GR)
        val hsv = FloatArray(3)
        for (gy in 0 until GR) {
            for (gx in 0 until GC) {
                var r = 0f
                var g = 0f
                var b = 0f
                var ws = 0f
                for (y in 0 until cw) {
                    for (x in 0 until cw) {
                        val p = small.getPixel(gx * cw + x, gy * cw + y)
                        val pr = android.graphics.Color.red(p) / 255f
                        val pg = android.graphics.Color.green(p) / 255f
                        val pb = android.graphics.Color.blue(p) / 255f
                        val mx = maxOf(pr, pg, pb)
                        val mn = minOf(pr, pg, pb)
                        val sat = if (mx <= 0f) 0f else (mx - mn) / mx
                        val w = 0.1f + sat * (0.3f + mx)
                        r += pr * w
                        g += pg * w
                        b += pb * w
                        ws += w
                    }
                }
                if (ws <= 0f) return null
                android.graphics.Color.RGBToHSV(
                    (r / ws * 255f).roundToInt().coerceIn(0, 255),
                    (g / ws * 255f).roundToInt().coerceIn(0, 255),
                    (b / ws * 255f).roundToInt().coerceIn(0, 255),
                    hsv
                )
                hsv[1] = (hsv[1] * 1.2f).coerceAtMost(1f)
                hsv[2] = hsv[2].coerceIn(0.35f, 0.97f)
                out.add(Color(android.graphics.Color.HSVToColor(hsv)))
            }
        }
        out
    } catch (e: Exception) {
        null
    }
}

private fun laceSmooth(t: Float): Float = t * t * (3f - 2f * t)

private fun laceBilinear(a: FloatArray, i00: Int, i01: Int, i10: Int, i11: Int, fx: Float, fy: Float): Float {
    val top = a[i00] + (a[i01] - a[i00]) * fx
    val bot = a[i10] + (a[i11] - a[i10]) * fx
    return top + (bot - top) * fy
}

/** สร้างภาพไล่เฉดนุ่มๆ จากสี GC x GR จุด (ขยายให้เต็มการ์ด) whiten = ผสมขาวเพิ่ม */
private fun buildLaceGradient(cols: IntArray, whiten: Float): ImageBitmap {
    val n = GC * GR
    val cr = FloatArray(n) { ((cols[it] shr 16) and 0xFF) / 255f }
    val cg = FloatArray(n) { ((cols[it] shr 8) and 0xFF) / 255f }
    val cb = FloatArray(n) { (cols[it] and 0xFF) / 255f }
    val px = IntArray(GW * GH)
    for (y in 0 until GH) {
        val v = ((y + 0.5f) / GH * (GR - 1)).coerceIn(0f, (GR - 1).toFloat())
        val r0 = minOf(v.toInt(), GR - 2)
        val fy = laceSmooth(v - r0)
        for (x in 0 until GW) {
            val u = ((x + 0.5f) / GW * (GC - 1)).coerceIn(0f, (GC - 1).toFloat())
            val c0 = minOf(u.toInt(), GC - 2)
            val fx = laceSmooth(u - c0)
            val i00 = r0 * GC + c0
            val i01 = i00 + 1
            val i10 = i00 + GC
            val i11 = i10 + 1
            var r = laceBilinear(cr, i00, i01, i10, i11, fx, fy)
            var g = laceBilinear(cg, i00, i01, i10, i11, fx, fy)
            var b = laceBilinear(cb, i00, i01, i10, i11, fx, fy)
            r += (1f - r) * whiten
            g += (1f - g) * whiten
            b += (1f - b) * whiten
            val ri = (r * 255f).roundToInt().coerceIn(0, 255)
            val gi = (g * 255f).roundToInt().coerceIn(0, 255)
            val bi = (b * 255f).roundToInt().coerceIn(0, 255)
            px[y * GW + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }
    return Bitmap.createBitmap(px, GW, GH, Bitmap.Config.ARGB_8888).asImageBitmap()
}
