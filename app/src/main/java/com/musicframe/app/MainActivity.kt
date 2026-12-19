package com.musicframe.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject
import com.kyant.backdrop.Backdrop as KBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur as backdropBlur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

data class Song(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val cover: String = ""
)

object Store {
    fun load(c: Context): List<Song> {
        val s = c.getSharedPreferences("songs", 0).getString("list", "[]") ?: "[]"
        val a = JSONArray(s)
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Song(
                o.getString("uri"),
                o.getString("title"),
                o.getString("artist"),
                o.getString("album"),
                o.optString("cover", "")
            )
        }
    }

    fun save(c: Context, l: List<Song>) {
        val a = JSONArray()
        l.forEach {
            a.put(
                JSONObject()
                    .put("uri", it.uri)
                    .put("title", it.title)
                    .put("artist", it.artist)
                    .put("album", it.album)
                    .put("cover", it.cover)
            )
        }
        c.getSharedPreferences("songs", 0).edit().putString("list", a.toString()).apply()
    }
}

fun readSong(c: Context, uri: Uri): Song {
    var title: String? = null
    var artist: String? = null
    var album: String? = null
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(c, uri)
        title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
        artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
    } catch (e: Exception) {
    } finally {
        r.release()
    }
    if (title.isNullOrBlank()) {
        c.contentResolver.query(uri, null, null, null, null)?.use { q ->
            if (q.moveToFirst()) {
                val i = q.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) title = q.getString(i)?.substringBeforeLast('.')
            }
        }
    }
    return Song(uri.toString(), title ?: "ไม่มีชื่อเพลง", artist ?: "", album ?: "")
}

fun stopIfPlaying(ctx: Context, uri: String) {
    val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
    val f = MediaController.Builder(ctx, token).buildAsync()
    f.addListener({
        try {
            val c = f.get()
            if (c.currentMediaItem?.mediaId == uri) {
                c.stop()
                c.clearMediaItems()
            }
        } catch (e: Exception) {
        }
        MediaController.releaseFuture(f)
    }, ContextCompat.getMainExecutor(ctx))
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { App() }
    }
}

fun Modifier.glass(r: Dp): Modifier = this
    .clip(RoundedCornerShape(r))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.12f))))
    .border(
        1.5.dp,
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.15f))),
        RoundedCornerShape(r)
    )

val LocalSoftBg = compositionLocalOf<ImageBitmap?> { null }
val LocalScreenSize = compositionLocalOf { IntSize.Zero }

/** true = กระจกแบบเลนส์ (ใส เห็นการหักเหที่ขอบชัด) / false = กระจกฝ้าแบบเดิม */
val LocalGlassLens = compositionLocalOf { false }
val LocalGlassBackdrop = compositionLocalOf<KBackdrop?> { null }

/** ภาพพื้นหลังเบลอขนาดเล็กที่เปลี่ยนบ่อย (เช่นตอนปกเป็นวิดีโอ) — ส่งเป็นฟังก์ชันให้อ่านตอนวาดเท่านั้น จะได้ไม่ต้อง recompose */
val LocalSoftLive = compositionLocalOf<(() -> ImageBitmap?)?> { null }

/** วาดภาพพื้นหลังเบลอ (crop เต็มจอ) ให้ตรงตำแหน่งกับฉากหลังจริง โดย pos = ตำแหน่งของกระจกบนจอ */
fun DrawScope.drawFrosted(soft: ImageBitmap, screen: IntSize, pos: IntOffset) {
    if (screen.width <= 0 || screen.height <= 0) return
    val sa = soft.width.toFloat() / soft.height
    val da = screen.width.toFloat() / screen.height
    val sw: Int
    val sh: Int
    if (sa > da) {
        sh = soft.height
        sw = (soft.height * da).roundToInt().coerceAtLeast(1)
    } else {
        sw = soft.width
        sh = (soft.width / da).roundToInt().coerceAtLeast(1)
    }
    drawImage(
        soft,
        srcOffset = IntOffset((soft.width - sw) / 2, (soft.height - sh) / 2),
        srcSize = IntSize(sw, sh),
        dstOffset = IntOffset(-pos.x, -pos.y),
        dstSize = IntSize(screen.width, screen.height),
        filterQuality = FilterQuality.Medium
    )
    drawRect(Color.Black.copy(alpha = 0.12f))
}

data class BgImages(val full: ImageBitmap, val soft: ImageBitmap)

fun softBlur(src: Bitmap): Bitmap {
    var b = src
    while (b.width > 160 && b.height > 160) {
        b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
    }
    return b
}

@Composable
fun rememberBackground(uri: String?): State<BgImages?> {
    val ctx = LocalContext.current
    return produceState<BgImages?>(null, uri) {
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            try {
                val src = ImageDecoder.createSource(ctx.contentResolver, Uri.parse(uri))
                val bmp = ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val m = maxOf(info.size.width, info.size.height)
                    if (m > 2400) dec.setTargetSampleSize((m / 2400) + 1)
                }
                BgImages(bmp.asImageBitmap(), softBlur(bmp).asImageBitmap())
            } catch (e: Exception) {
                null
            }
        }
    }
}

@Composable
fun Glass(
    modifier: Modifier = Modifier,
    radius: Dp,
    contentAlignment: Alignment = Alignment.TopStart,
    dim: Float = 0f,
    tint: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    backdrop: (@Composable () -> Unit)? = null,
    blurOverride: Dp? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val glassBackdrop = LocalGlassBackdrop.current
    val soft = LocalSoftBg.current
    val softLive = LocalSoftLive.current
    val screen = LocalScreenSize.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val clickState by rememberUpdatedState(onClick)
    val longState by rememberUpdatedState(onLongClick)
    var pos by remember { mutableStateOf(IntOffset.Zero) }
    val shape = RoundedCornerShape(radius)
    val backdropShape = shape
    val lensStyle = LocalGlassLens.current
    val lensHeight = radius * (if (lensStyle) 0.6f else 0.4f)
    val lensAmount = radius * (if (lensStyle) 1.3f else 0.8f)
    val blurDp = blurOverride?.value ?: if (lensStyle) 3f else 10f
    val hasBlur = glassBackdrop != null || ((soft != null || softLive != null) && screen.width > 0)
    val dark = dim > 0f
    val a1 = if (dark) 0.08f else if (lensStyle && glassBackdrop != null) 0.07f else if (hasBlur) 0.22f else 0.30f
    val a2 = if (dark) 0.03f else if (lensStyle && glassBackdrop != null) 0.02f else if (hasBlur) 0.08f else 0.12f
    val tapModifier = if (onLongClick != null) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { clickState?.invoke() },
                onLongPress = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    longState?.invoke()
                }
            )
        }
    } else if (onClick != null) {
        Modifier.clickable { onClick() }
    } else {
        Modifier
    }
    val glassModifier = if (glassBackdrop != null) {
        Modifier.drawBackdrop(
            backdrop = glassBackdrop,
            shape = { backdropShape },
            effects = {
                vibrancy()
                backdropBlur(blurDp.dp.toPx())
                lens(lensHeight.toPx(), lensAmount.toPx())
            },
            onDrawSurface = {
                drawRect(if (tint != Color.Unspecified) tint.copy(alpha = 0.28f) else Color.Black.copy(alpha = if (lensStyle) 0.20f else 0.06f))
            },
        )
    } else {
        Modifier
    }
    Box(
        modifier
            .onGloballyPositioned { pos = it.positionInRoot().round() }
            .then(glassModifier)
            .clip(shape)
            .then(
                if (glassBackdrop == null) {
                    Modifier.border(
                        1.dp,
                        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.40f), Color.White.copy(alpha = 0.08f))),
                        shape
                    )
                } else {
                    Modifier
                }
            )
            .then(tapModifier),
        contentAlignment = contentAlignment
    ) {
        if (glassBackdrop == null && backdrop != null && screen.width > 0) {
            Box(Modifier.matchParentSize()) {
                Box(
                    Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset { IntOffset(-pos.x, -pos.y) }
                        .requiredSize(
                            with(density) { screen.width.toDp() },
                            with(density) { screen.height.toDp() }
                        )
                        .blur(28.dp, BlurredEdgeTreatment.Unbounded)
                ) {
                    backdrop()
                }
            }
        } else if (glassBackdrop == null && softLive != null && screen.width > 0) {
            Box(
                Modifier
                    .matchParentSize()
                    .drawBehind {
                        val sb = softLive()
                        if (sb != null) drawFrosted(sb, screen, pos)
                    }
            )
        } else if (glassBackdrop == null && soft != null && screen.width > 0) {
            Box(Modifier.matchParentSize()) {
                Image(
                    bitmap = soft,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    colorFilter = ColorFilter.tint(Color.Black.copy(alpha = 0.12f), BlendMode.SrcOver),
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset { IntOffset(-pos.x, -pos.y) }
                        .requiredSize(
                            with(density) { screen.width.toDp() },
                            with(density) { screen.height.toDp() }
                        )
                )
            }
        }
        if (dim > 0f) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = dim)))
        }
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = a1), Color.White.copy(alpha = a2))))
        )
        if (tint != Color.Unspecified) {
            Box(Modifier.matchParentSize().background(tint.copy(alpha = 0.18f)))
        }
        content()
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var songs by remember { mutableStateOf(Store.load(ctx)) }
    var playingIndex by remember { mutableStateOf<Int?>(null) }
    var bgUri by remember { mutableStateOf(ctx.getSharedPreferences("settings", 0).getString("bg", null)) }
    var showSettings by remember { mutableStateOf(false) }
    var miniShown by remember { mutableStateOf(false) }
    val plusLift by animateDpAsState(if (miniShown) 84.dp else 0.dp, tween(300), label = "plusLift")
    var deleteIndex by remember { mutableStateOf<Int?>(null) }
    var showUpdate by remember { mutableStateOf(false) }
    // รอบ (build) ที่เด้งขึ้นมาเองตอนเปิดแอป: ถ้าผู้ใช้กดปิด จะจำไว้ ไม่เด้งซ้ำจนกว่าจะมีรอบที่ใหม่กว่านี้
    var autoBuild by remember { mutableStateOf(0) }
    fun closeUpdate() {
        if (autoBuild > 0) {
            ctx.getSharedPreferences("update_prefs", 0).edit().putInt("dismissed_build", autoBuild).apply()
            autoBuild = 0
        }
        showUpdate = false
    }
    // ตรวจอัปเดตเงียบๆ ตอนเปิดแอป เด้งแผงขึ้นมาเองเฉพาะตอนมีเวอร์ชันใหม่จริง
    LaunchedEffect(Unit) {
        delay(1200)
        val rel = Updater.fetchLatest() ?: return@LaunchedEffect
        val dismissed = ctx.getSharedPreferences("update_prefs", 0).getInt("dismissed_build", 0)
        if (rel.build > Updater.installedBuild(ctx) && rel.build > dismissed) {
            autoBuild = rel.build
            showUpdate = true
        }
    }
    var glassLens by remember {
        mutableStateOf(ctx.getSharedPreferences("settings", 0).getBoolean("glass_lens", false))
    }
    var lsBgMode by remember {
        mutableStateOf(ctx.getSharedPreferences("settings", 0).getString("landscape_bg", "image") ?: "image")
    }
    var screen by remember { mutableStateOf(IntSize.Zero) }
    val bg by rememberBackground(bgUri)
    val glassBackdropBase = Color.Black
    val glassBackdrop = rememberLayerBackdrop {
        drawRect(glassBackdropBase)
        drawContent()
    }
    // ชั้นที่บันทึก "พื้นหลัง + การ์ดเพลง" รวมกัน ใช้กับปุ่ม + / ปุ่มเฟือง / mini player ให้เบลอการ์ดที่เลื่อนผ่านใต้ปุ่มด้วย
    val uiBackdrop = rememberLayerBackdrop {
        drawRect(glassBackdropBase)
        drawContent()
    }
    // กดค้างปุ่ม + เพื่อแอบดูพื้นหลัง: การ์ดจางหายตอนกดค้าง ปล่อยแล้วกลับมา
    var peek by remember { mutableStateOf(false) }
    val cardsAlpha by animateFloatAsState(if (peek) 0f else 1f, tween(220), label = "peek")
    val appHaptic = LocalHapticFeedback.current
    val gridState = rememberLazyGridState()
    val sheetOpen = deleteIndex != null

    fun saveBg(v: String?) {
        ctx.getSharedPreferences("settings", 0).edit().putString("bg", v).apply()
        bgUri = v
    }

    fun deleteSong(i: Int) {
        val removed = songs.getOrNull(i) ?: return
        songs = songs.filterIndexed { idx, _ -> idx != i }
        Store.save(ctx, songs)
        try {
            ctx.contentResolver.releasePersistableUriPermission(
                Uri.parse(removed.uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: Exception) {
        }
        stopIfPlaying(ctx, removed.uri)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val added = uris.map { u ->
            try {
                ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            readSong(ctx, u)
        }.filter { n -> songs.none { it.uri == n.uri } }
        if (added.isNotEmpty()) {
            songs = songs + added
            Store.save(ctx, songs)
        }
    }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            saveBg(u.toString())
        }
    }
    BackHandler(enabled = sheetOpen) {
        showSettings = false
        deleteIndex = null
    }
    BackHandler(enabled = showSettings) { showSettings = false }
    BackHandler(enabled = showUpdate) { closeUpdate() }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (landscape && songs.isNotEmpty()) {
        CompositionLocalProvider(LocalGlassLens provides glassLens) {
            LandscapeScreen(songs, bg, lsBgMode, onAdd = { picker.launch(arrayOf("audio/*")) })
        }
        return
    }

    CompositionLocalProvider(
        LocalSoftBg provides bg?.soft,
        LocalScreenSize provides screen,
        LocalGlassLens provides glassLens,
        LocalGlassBackdrop provides glassBackdrop
    ) {
        Box(Modifier.fillMaxSize().onSizeChanged { screen = it }) {
            Box(Modifier.fillMaxSize().layerBackdrop(uiBackdrop)) {
                Box(Modifier.fillMaxSize().layerBackdrop(glassBackdrop)) {
                    HomeBackground(bg)
                }
                if (songs.isEmpty()) {
                    EmptyCard { picker.launch(arrayOf("audio/*")) }
                } else {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = cardsAlpha }) {
                        Library(songs, gridState, onMore = { deleteIndex = it }) { playingIndex = it }
                    }
                }
            }
            if (songs.isNotEmpty()) {
                CompositionLocalProvider(LocalGlassBackdrop provides uiBackdrop) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(24.dp)
                            .offset(y = -plusLift)
                            .size(64.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        tryAwaitRelease()
                                        peek = false
                                    },
                                    onLongPress = {
                                        appHaptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        peek = true
                                    },
                                    onTap = { picker.launch(arrayOf("audio/*")) }
                                )
                            }
                    ) {
                        Glass(
                            modifier = Modifier.fillMaxSize(),
                            radius = 32.dp,
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", color = Color.White, fontSize = 32.sp)
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalGlassBackdrop provides uiBackdrop) {
                Glass(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .size(44.dp),
                    radius = 22.dp,
                    contentAlignment = Alignment.Center,
                    dim = 0.2f,
                    onClick = { showSettings = true }
                ) {
                    Text("⚙", color = Color.White, fontSize = 20.sp)
                }
            }
            CompositionLocalProvider(LocalGlassBackdrop provides uiBackdrop) {
                MiniPlayerHost(
                    songs = songs,
                    visible = playingIndex == null,
                    onOpen = { playingIndex = it },
                    onShownChange = { miniShown = it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer { alpha = cardsAlpha }
                )
            }
            if (sheetOpen) {
                val copyState = rememberLazyGridState(
                    initialFirstVisibleItemIndex = gridState.firstVisibleItemIndex,
                    initialFirstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.15f))
                        .pointerInput(Unit) {
                            detectTapGestures {
                                showSettings = false
                                deleteIndex = null
                            }
                        }
                )
                CompositionLocalProvider(LocalSoftBg provides null, LocalGlassBackdrop provides null) {
                    Glass(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(16.dp)
                            .fillMaxWidth(),
                        radius = 32.dp,
                        dim = 0.30f,
                        backdrop = {
                            HomeBackground(bg)
                            if (songs.isEmpty()) {
                                EmptyCard { }
                            } else {
                                Library(songs, copyState, onMore = { }) { }
                            }
                        }
                    ) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            val di = deleteIndex
                            val target = if (di != null) songs.getOrNull(di) else null
                            if (target != null && di != null) {
                                Text(
                                    target.title,
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                                )
                                SettingRow("ลบเพลงนี้ออกจากไลบรารี", Color(0xFFFF6B6B)) {
                                    deleteSong(di)
                                    deleteIndex = null
                                }
                                Text(
                                    "ไฟล์เพลงในเครื่องจะไม่ถูกลบ",
                                    color = Color.White.copy(alpha = 0.5f),
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 24.dp)
                                )
                                SettingRow("ยกเลิก") { deleteIndex = null }
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = showSettings,
                enter = slideInHorizontally(tween(340)) { it / 4 } + fadeIn(tween(340)),
                exit = slideOutHorizontally(tween(260)) { it / 4 } + fadeOut(tween(260))
            ) {
                SettingsPage(
                    songs = songs,
                    bg = bg,
                    gridState = gridState,
                    bgUri = bgUri,
                    lsBgMode = lsBgMode,
                    glassLens = glassLens,
                    onClose = { showSettings = false },
                    onPickBg = { bgPicker.launch(arrayOf("image/*")) },
                    onResetBg = { saveBg(null) },
                    onToggleLsBg = {
                        lsBgMode = if (lsBgMode == "cover") "image" else "cover"
                        ctx.getSharedPreferences("settings", 0).edit().putString("landscape_bg", lsBgMode).apply()
                    },
                    onToggleLens = {
                        glassLens = !glassLens
                        ctx.getSharedPreferences("settings", 0).edit().putBoolean("glass_lens", glassLens).apply()
                    },
                    onCheckUpdate = { showUpdate = true }
                )
            }
            if (showUpdate) {
                val updCopyState = rememberLazyGridState(
                    initialFirstVisibleItemIndex = gridState.firstVisibleItemIndex,
                    initialFirstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.15f))
                        .pointerInput(Unit) { detectTapGestures { closeUpdate() } }
                )
                CompositionLocalProvider(LocalSoftBg provides null, LocalGlassBackdrop provides null) {
                    UpdateSheet(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(16.dp)
                            .fillMaxWidth(),
                        onClose = { closeUpdate() },
                        backdrop = {
                            HomeBackground(bg)
                            if (songs.isEmpty()) {
                                EmptyCard { }
                            } else {
                                Library(songs, updCopyState, onMore = { }) { }
                            }
                        }
                    )
                }
            }
            playingIndex?.let { i ->
                CompositionLocalProvider(LocalGlassBackdrop provides null) {
                    PlayerScreen(
                        songs,
                        i,
                        onUpdate = { idx, sg ->
                            songs = songs.toMutableList().also { it[idx] = sg }
                            Store.save(ctx, songs)
                        },
                        onClose = { playingIndex = null }
                    )
                }
            }
        }
    }
}

@Composable
fun SettingRow(text: String, color: Color = Color.White, onClick: () -> Unit) {
    Text(
        text,
        color = color,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 24.dp, vertical = 16.dp)
    )
}

@Composable
fun HomeBackground(images: BgImages?) {
    if (images != null) {
        Image(
            bitmap = images.full,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize()
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.12f)))
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black))
    }
}

@Composable
fun Backdrop() {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0F3B63), Color(0xFF2A7FB8), Color(0xFFE8A27C))))
    )
    Box(Modifier.fillMaxSize().blur(80.dp)) {
        Box(
            Modifier
                .offset(x = (-60).dp, y = 120.dp)
                .size(260.dp)
                .background(Color.White.copy(alpha = 0.45f), CircleShape)
        )
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 50.dp, y = (-140).dp)
                .size(300.dp)
                .background(Color(0xFFFFC9A3).copy(alpha = 0.6f), CircleShape)
        )
    }
}

@Composable
fun EmptyCard(onClick: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Glass(Modifier.fillMaxWidth(), radius = 40.dp, onClick = onClick) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("♪", color = Color.White, fontSize = 48.sp)
                Spacer(Modifier.height(12.dp))
                Text("เพิ่มเพลงแรก", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "เลือกไฟล์ .mp3 จากเครื่อง",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun Library(
    songs: List<Song>,
    state: LazyGridState,
    onMore: (Int) -> Unit,
    onPlay: (Int) -> Unit
) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            "เพลงของฉัน",
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = state,
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 120.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            itemsIndexed(songs, key = { _, s -> s.uri }) { i, s ->
                MiniCard(s, onLongClick = { onMore(i) }) { onPlay(i) }
            }
        }
    }
}

@Composable
fun MiniCard(s: Song, onLongClick: () -> Unit, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val thumb by produceState<ImageBitmap?>(null, s.uri, s.cover) {
        value = withContext(Dispatchers.IO) { Covers.load(ctx, s, 600)?.asImageBitmap() }
    }
    val t = thumb
    Glass(Modifier.fillMaxWidth(), radius = 24.dp, onClick = onClick, onLongClick = onLongClick) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.85f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF5BA3D0), Color(0xFFF2B38F)))),
                contentAlignment = Alignment.Center
            ) {
                if (t != null) {
                    Image(
                        bitmap = t,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("♪", color = Color.White, fontSize = 40.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.25f))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    s.title,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (s.artist.isBlank()) "ไม่ทราบศิลปิน" else s.artist,
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}


/** หน้าตั้งค่าเต็มจอ: แผ่น liquid glass ตัวจริง (ตัวเดียวกับปุ่มเฟือง/ปุ่ม +) วางทับรายการเพลงที่เบลอ */
@Composable
fun SettingsPage(
    songs: List<Song>,
    bg: BgImages?,
    gridState: LazyGridState,
    bgUri: String?,
    lsBgMode: String,
    glassLens: Boolean,
    onClose: () -> Unit,
    onPickBg: () -> Unit,
    onResetBg: () -> Unit,
    onToggleLsBg: () -> Unit,
    onToggleLens: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    val prefCtx = LocalContext.current
    var laceOn by remember { mutableStateOf(LacePrefs.enabled(prefCtx)) }
    var laceFrame by remember { mutableStateOf(LacePrefs.frame(prefCtx)) }
    var laceFollow by remember { mutableStateOf(LacePrefs.follow(prefCtx)) }
    var frameListOpen by remember { mutableStateOf(false) }
    // สำเนารายการเพลงที่เลื่อนอยู่ตำแหน่งเดียวกับหน้าหลัก ไว้เป็นฉากหลังของกระจก
    val copyState = rememberLazyGridState(
        initialFirstVisibleItemIndex = gridState.firstVisibleItemIndex,
        initialFirstVisibleItemScrollOffset = gridState.firstVisibleItemScrollOffset
    )
    val pageBackdrop = rememberLayerBackdrop {
        drawRect(Color.Black)
        drawContent()
    }
    Box(Modifier.fillMaxSize()) {
        // เบลอฉากหลังทั้งจอ (ส่วนที่กระจกไม่ได้คลุมตรงขอบก็เบลอด้วย) กระจกยังอ่านภาพต้นฉบับที่ไม่เบลอจากชั้นที่บันทึกไว้
        Box(Modifier.fillMaxSize().blur(26.dp).layerBackdrop(pageBackdrop)) {
            CompositionLocalProvider(LocalSoftBg provides null, LocalGlassBackdrop provides null) {
                HomeBackground(bg)
                if (songs.isEmpty()) {
                    EmptyCard { }
                } else {
                    Library(songs, copyState, onMore = { }) { }
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.30f)))
        CompositionLocalProvider(LocalGlassBackdrop provides pageBackdrop, LocalSoftBg provides null) {
            Glass(
                modifier = Modifier.fillMaxSize(),
                radius = 40.dp,
                dim = 0.28f,
                blurOverride = 26.dp
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable { onClose() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text("←", color = Color.White, fontSize = 20.sp)
                        }
                        Spacer(Modifier.width(14.dp))
                        Text("ตั้งค่า", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    }

                    SettingsGroup("พื้นหลัง") {
                        SettingsItem(
                            "เลือกรูปพื้นหลัง",
                            value = if (bgUri != null) "ตั้งไว้แล้ว" else "ค่าเริ่มต้น",
                            divider = true
                        ) { onPickBg() }
                        if (bgUri != null) {
                            SettingsItem("ใช้พื้นหลังเดิม", divider = true) { onResetBg() }
                        }
                        SettingsItem(
                            "พื้นหลังแนวนอน",
                            value = if (lsBgMode == "cover") "ไล่สีจากปกเพลง" else "รูปที่ตั้งไว้",
                            divider = false
                        ) { onToggleLsBg() }
                    }

                    SettingsGroup("หน้าเล่นเพลง") {
                        SettingsItem(
                            "รูปแบบ",
                            value = (if (!laceOn) "ปกติ" else LaceFrames.all[laceFrame].name) +
                                (if (frameListOpen) "  ▴" else "  ▾"),
                            divider = frameListOpen || laceOn
                        ) { frameListOpen = !frameListOpen }
                        if (frameListOpen) {
                            SettingsOption(
                                title = "ปกติ",
                                thumb = null,
                                selected = !laceOn,
                                divider = true
                            ) {
                                laceOn = false
                                LacePrefs.setEnabled(prefCtx, false)
                                LaceLive.version++
                                frameListOpen = false
                            }
                            LaceFrames.all.forEachIndexed { i, f ->
                                SettingsOption(
                                    title = f.name,
                                    thumb = f.res,
                                    selected = laceOn && laceFrame == i,
                                    divider = i < LaceFrames.all.size - 1 || laceOn
                                ) {
                                    laceOn = true
                                    laceFrame = i
                                    LacePrefs.setFrame(prefCtx, i)
                                    LacePrefs.setEnabled(prefCtx, true)
                                    LaceLive.version++
                                    frameListOpen = false
                                }
                            }
                        }
                        if (laceOn) {
                            SettingsItem(
                                "สีกรอบ",
                                value = if (laceFollow) "ตามสีปก" else "สีตั้งต้น",
                                divider = false
                            ) {
                                laceFollow = !laceFollow
                                LacePrefs.setFollow(prefCtx, laceFollow)
                                LaceLive.version++
                            }
                        }
                    }

                    SettingsGroup("ลักษณะ") {
                        SettingsItem(
                            "แบบกระจก",
                            value = if (glassLens) "เลนส์ (ใส)" else "ฝ้า (เดิม)",
                            divider = false
                        ) { onToggleLens() }
                    }

                    SettingsGroup("เกี่ยวกับแอป") {
                        SettingsItem("ตรวจสอบอัปเดต", divider = false) { onCheckUpdate() }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title,
        color = Color.White.copy(alpha = 0.6f),
        fontSize = 13.sp,
        modifier = Modifier.padding(start = 12.dp, top = 22.dp, bottom = 8.dp)
    )
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
    ) {
        content()
    }
}

@Composable
private fun SettingsItem(
    title: String,
    value: String? = null,
    color: Color = Color.White,
    divider: Boolean = true,
    onClick: () -> Unit
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                color = color,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (value != null) {
                Spacer(Modifier.width(12.dp))
                Text(value, color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
            }
        }
        if (divider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp)
                    .height(0.5.dp)
                    .background(Color.White.copy(alpha = 0.15f))
            )
        }
    }
}


/** ตัวเลือกในรายการเลือกรูปแบบ: รูปย่อกรอบ + ชื่อ + เครื่องหมายถูกที่ตัวที่เลือกอยู่ */
@Composable
private fun SettingsOption(
    title: String,
    thumb: Int?,
    selected: Boolean,
    divider: Boolean,
    onClick: () -> Unit
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
                .clickable { onClick() }
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.width(64.dp).height(34.dp), contentAlignment = Alignment.Center) {
                if (thumb != null) {
                    Image(
                        painter = painterResource(thumb),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("ปกติ", color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp)
                }
            }
            Spacer(Modifier.width(14.dp))
            Text(
                title,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Text("✓", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (divider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp)
                    .height(0.5.dp)
                    .background(Color.White.copy(alpha = 0.15f))
            )
        }
    }
}
