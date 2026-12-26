package app.kiminai

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.BitmapFactory
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI

class Palette(val bg: Color, val card: Color, val line: Color, val text: Color, val dim: Color, val me: Color, val violet: Color, val onViolet: Color, val green: Color, val amber: Color, val red: Color, val sheet: Color, val edge: Color)
private val Dark = Palette(Color(0xFF11121B), Color(0xFF1B1D2A), Color(0xFF2B2E40), Color(0xFFECEAF5), Color(0xFF9A9CB3), Color(0xFF4A3F86), Color(0xFFA99BF5), Color(0xFF17132E), Color(0xFF6FB58A), Color(0xFFD9A859), Color(0xFFF08C8C), Color(0xFF222434), Color(0xFF474A63))
private val Light = Palette(Color(0xFFF6F5FB), Color.White, Color(0xFFE2DFF0), Color(0xFF232033), Color(0xFF69667F), Color(0xFFDCD5FB), Color(0xFF6450D2), Color.White, Color(0xFF3C8F5C), Color(0xFF955800), Color(0xFFB3363C), Color.White, Color(0xFFC6C1DE))
private val LocalPalette = staticCompositionLocalOf { Dark }
val C: Palette @Composable get() = LocalPalette.current
@Composable fun Look(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme(); val p = if (dark) Dark else Light
    val s = (if (dark) darkColorScheme() else lightColorScheme()).copy(primary = p.violet, onPrimary = p.onViolet, background = p.bg, onBackground = p.text, surface = p.bg, onSurface = p.text, onSurfaceVariant = p.dim,
        surfaceContainerHigh = p.sheet, surfaceContainerLow = p.sheet, surfaceContainer = p.sheet, surfaceContainerHighest = p.card, outline = p.edge, outlineVariant = p.line, error = p.red, secondaryContainer = p.me, onSecondaryContainer = p.text)
    MaterialTheme(colorScheme = s) { CompositionLocalProvider(LocalPalette provides p, LocalContentColor provides p.text) { Surface(Modifier.fillMaxSize(), color = p.bg, contentColor = p.text, content = content) } }
}
fun <T> soft() = spring<T>(dampingRatio = 0.72f, stiffness = 380f)
fun <T> bouncy() = spring<T>(dampingRatio = 0.5f, stiffness = 420f)

// ---------- 图标 ----------
private fun icon(d: String, w: Float = 2f) = ImageVector.Builder("", 24.dp, 24.dp, 24f, 24f).addPath(PathParser().parsePathString(d).toNodes(), stroke = SolidColor(Color.Black), strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round).build()
object Icons {
    val up = icon("M12 19V5M6 11l6-6 6 6", 2.4f); val plus = icon("M12 5v14M5 12h14", 2.2f); val menu = icon("M4 7h16M4 12h16M4 17h10"); val back = icon("M15 5l-7 7 7 7"); val close = icon("M6 6l12 12M18 6L6 18")
    val search = icon("M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14M20 20l-4-4"); val more = icon("M5 12h.01M12 12h.01M19 12h.01", 3f); val down = icon("M12 5v14M6 13l6 6 6-6")
    val play = icon("M4 10v4h4l5 4V6l-5 4zM16.5 9a4 4 0 0 1 0 6M19 6.5a8 8 0 0 1 0 11"); val halt = icon("M7 7h10v10H7z")
    val tick = icon("M5 12.5l4.5 4.5L19 7.5", 3f); val open = icon("M14 4h6v6M20 4l-9 9M18 14v4a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h4")
    val clock = icon("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 7v5l3 2"); val bell = icon("M6 16v-5a6 6 0 0 1 12 0v5l2 2H4zM10 21h4")
    val memory = icon("M6 4h9a3 3 0 0 1 3 3v13l-6-4-6 4z"); val folder = icon("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"); val file = icon("M7 3h7l5 5v11a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM14 3v5h5")
    val image = icon("M5 4h14a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM4 16l5-5 5 5M13 14l2-2 5 5M15 8h.01"); val camera = icon("M4 8h3l2-3h6l2 3h3a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1zM12 10a3 3 0 1 0 0 6a3 3 0 1 0 0-6")
    val pin = icon("M9 4h6l-1 6 3 3H7l3-3zM12 13v7"); val share = icon("M12 15V4M8 8l4-4 4 4M5 13v6h14v-6"); val save = icon("M12 4v11M8 11l4 4 4-4M5 19h14"); val undo = icon("M9 6L4 11l5 5M4 11h10a6 6 0 0 1 0 12", 2f); val unlink = icon("M9 15l6-6M8 11l-2 2a3.5 3.5 0 0 0 5 5l2-2M16 13l2-2a3.5 3.5 0 0 0-5-5l-2 2")
}

// ---------- 小零件 ----------
/** 按下去会轻轻缩一下 */
@Composable fun Modifier.press(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }; val down by src.collectIsPressedAsState(); val s by animateFloatAsState(if (down) 0.95f else 1f, bouncy(), label = "")
    return graphicsLayer { scaleX = s; scaleY = s }.clickable(src, null, enabled, label, Role.Button, onClick)
}
@Composable fun IconButton(i: ImageVector, label: String, modifier: Modifier = Modifier, tint: Color = C.text, size: Dp = 48.dp, onClick: () -> Unit) =
    Box(modifier.size(size).press(onClick = onClick), Alignment.Center) { Icon(i, label, Modifier.size(24.dp), tint) }
@Composable fun BigButton(text: String, modifier: Modifier = Modifier, main: Boolean = false, enabled: Boolean = true, color: Color = if (main) C.onViolet else C.text, onClick: () -> Unit) =
    Surface(modifier.height(54.dp).graphicsLayer { alpha = if (enabled) 1f else 0.5f }.press(enabled, onClick = onClick), RoundedCornerShape(17.dp), if (main) C.violet else Color.Transparent, border = if (main) null else BorderStroke(1.dp, C.edge)) {
        Box(contentAlignment = Alignment.Center) { Text(text, color = color, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) } }
@Composable fun Dot(c: Color) = Box(Modifier.size(8.dp).clip(CircleShape).background(c))
@Composable fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) = Surface(modifier, RoundedCornerShape(18.dp), C.card) { Column(Modifier.padding(horizontal = 17.dp, vertical = 14.dp)) { content() } }

private val FACES = mapOf("received" to R.drawable.face_received, "working" to R.drawable.face_working, "busy" to R.drawable.face_busy, "done" to R.drawable.face_done, "idle" to R.drawable.face_idle, "sleeping" to R.drawable.face_sleeping)
/** 换表情时弹一下 */
@Composable fun Face(mood: String, modifier: Modifier) {
    val pop = remember { Animatable(1f) }
    LaunchedEffect(mood) { pop.snapTo(0.9f); pop.animateTo(1f, spring(0.38f, Spring.StiffnessMediumLow)) }
    Box(modifier.graphicsLayer { scaleX = pop.value; scaleY = 2f - pop.value.coerceIn(0.9f, 1.1f) - (1f - pop.value) * 0.4f }) { FACES.forEach { (k, id) ->
        val a by animateFloatAsState(if (k == mood) 1f else 0f, label = "")
        if (a > 0.01f) Image(painterResource(id), null, Modifier.fillMaxSize().graphicsLayer { alpha = a })
    } }
}

// ---------- 图片 ----------
private val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) { override fun sizeOf(k: String, v: ImageBitmap) = v.width * v.height * 4 }
fun decode(f: File, max: Int): ImageBitmap? = try {
    if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, i, _ -> val k = maxOf(i.size.width, i.size.height).toFloat() / max; if (k > 1) d.setTargetSize((i.size.width / k).toInt().coerceAtLeast(1), (i.size.height / k).toInt().coerceAtLeast(1)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }.asImageBitmap()
    else { val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o); var n = 1; while (maxOf(o.outWidth, o.outHeight) / n > max) n *= 2; (BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = n }) as Bitmap?)?.asImageBitmap() }
} catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
/** 返回图片；失败为 false */
@Composable fun picture(key: Any, max: Int, file: suspend () -> File?): Pair<ImageBitmap?, Boolean> = produceState<Pair<ImageBitmap?, Boolean>>(cache.get("$key@$max") to true, key, max) {
    if (value.first == null) value = try { val f = file(); val b = f?.let { withContext(Dispatchers.IO) { decode(it, max) } }; b?.let { cache.put("$key@$max", it) }; b to (b != null) } catch (e: CancellationException) { throw e } catch (_: Exception) { null to false }
}.value
