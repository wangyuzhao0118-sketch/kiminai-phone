package app.kiminai

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/** 安卓自带的 PDF 显示。它一次只能开一页，所以都排队 */
class Book private constructor(private val fd: ParcelFileDescriptor, private val r: PdfRenderer, val sizes: List<Size>) {
    private val lock = Mutex(); private var closed = false
    /** 把第 i 页画到 b 的 clip 里，m 把页面上的点换成像素 */
    suspend fun draw(i: Int, b: Bitmap, clip: Rect, m: Matrix) = withContext(Dispatchers.IO) { lock.withLock { if (!closed) r.openPage(i).use { it.render(b, clip, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } } }
    fun close() { Kimi.scope.launch(Dispatchers.IO) { lock.withLock { if (!closed) { closed = true; r.close(); fd.close() } } } }
    companion object { suspend fun open(f: File): Book = withContext(Dispatchers.IO) {
        val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
        val r = try { PdfRenderer(fd) } catch (e: Exception) { try { fd.close() } catch (_: Exception) { }; throw ApiError(if (e is SecurityException) "这个 PDF 有密码，请用其他应用打开" else "这个 PDF 坏了，打不开", 0) }
        try { if (r.pageCount == 0) throw ApiError("这个 PDF 是空的", 0); Book(fd, r, (0 until r.pageCount).map { i -> r.openPage(i).use { Size(it.width.coerceAtLeast(1).toFloat(), it.height.coerceAtLeast(1).toFloat()) } }) }
        catch (e: Exception) { r.close(); fd.close(); throw e as? ApiError ?: ApiError("这个 PDF 坏了，打不开", 0) }
    } }
}

/** 一长条页面：每页都和屏幕一样宽，z 是放大倍数，x、y 是左上角在放大后的位置 */
class Strip(private val sizes: List<Size>) {
    var w by mutableFloatStateOf(0f); var h by mutableFloatStateOf(0f); var z by mutableFloatStateOf(1f); var x by mutableFloatStateOf(0f); var y by mutableFloatStateOf(0f)
    private var tops = FloatArray(sizes.size + 1)
    fun top(i: Int) = tops[i]; fun tall(i: Int) = w * sizes[i].height / sizes[i].width
    fun fit(nw: Float, nh: Float, gap: Float, at: Float) { w = nw; h = nh; val t = FloatArray(sizes.size + 1); for (i in sizes.indices) t[i + 1] = t[i] + tall(i) + gap; tops = t; go(at) }
    /** 屏幕上某个高度是第几页 */
    fun page(sy: Float): Int { val v = (y + sy) / z; var lo = 0; var hi = sizes.size - 1; while (lo < hi) { val m = (lo + hi + 1) / 2; if (tops[m] <= v) lo = m else hi = m - 1 }; return lo }
    val at: Float get() { if (w == 0f) return 0f; val i = page(0f); return i + ((y / z - tops[i]) / tall(i)).coerceIn(0f, 0.999f) }
    fun go(at: Float) { val i = at.toInt().coerceIn(0, sizes.size - 1); y = (tops[i] + (at - i).coerceIn(0f, 1f) * tall(i)) * z; clamp() }
    private fun clamp() { x = x.coerceIn(0f, w * (z - 1)); val all = tops.last() * z; y = if (all <= h) (all - h) / 2 else y.coerceIn(0f, all - h) }
    fun by(d: Offset) { x -= d.x; y -= d.y; clamp() }
    fun zoom(c: Offset, to: Float) { val n = to.coerceIn(1f, 8f); val k = n / z; x = (x + c.x) * k - c.x; y = (y + c.y) * k - c.y; z = n; clamp() }
}
private class Sharp(val image: ImageBitmap, val z: Float, val x: Float, val y: Float)

@Composable fun PdfView(b: Book, id: String) {
    val s = remember(b) { Strip(b.sizes) }; val pages = remember(b) { mutableStateMapOf<Int, ImageBitmap>() }; var sharp by remember(b) { mutableStateOf<Sharp?>(null) }; val scope = rememberCoroutineScope(); val density = LocalDensity.current
    var run by remember { mutableStateOf<Job?>(null) }; var ask by remember { mutableStateOf(false) }; val n = b.sizes.size; val gap = with(density) { 8.dp.toPx() }; val slop = with(density) { 8.dp.toPx() }; val near = with(density) { 60.dp.toPx() }
    val now by remember(b) { derivedStateOf { if (s.y >= (s.top(n) * s.z - s.h - 2) && s.y > 0) n else s.page(s.h / 2) + 1 } }
    // 看得见的先画，再画前后各一页；太远的扔掉
    LaunchedEffect(b) { snapshotFlow { if (s.w == 0f) null else Triple(s.page(0f), s.page(s.h).coerceAtMost(s.page(0f) + 12), s.w) }.collectLatest { v -> if (v == null) return@collectLatest; val (from, to, w) = v
        pages.keys.filter { it < from - 2 || it > to + 2 }.forEach { pages -= it }
        for (i in (from..to) + listOf(to + 1, from - 1)) { if (i !in 0 until n) continue; val p = b.sizes[i]; var k = w.coerceAtMost(1600f) / p.width; val area = p.width * p.height * k * k; if (area > 8e6f) k *= kotlin.math.sqrt(8e6f / area)
            val pw = (p.width * k).roundToInt().coerceAtLeast(1); val ph = (p.height * k).roundToInt().coerceAtLeast(1); if (pages[i]?.width == pw) continue
            val bit = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888); bit.eraseColor(android.graphics.Color.WHITE); try { b.draw(i, bit, Rect(0, 0, pw, ph), Matrix().apply { setScale(pw / p.width, ph / p.height) }) } catch (_: IllegalStateException) { continue } catch (_: java.io.IOException) { continue }; pages[i] = bit.asImageBitmap() }
    } }
    // 放大后停下来，把看得见的这一块重新画清楚
    LaunchedEffect(b) { snapshotFlow { listOf(s.z, s.x, s.y, s.w, s.h) }.collectLatest { (z, x, y, w, h) -> if (z < 1.02f || w == 0f) { sharp = null; return@collectLatest }; delay(140)
        val bit = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888); val c = android.graphics.Canvas(bit); val white = android.graphics.Paint().apply { color = android.graphics.Color.WHITE }
        for (i in s.page(0f)..s.page(h)) { val t = s.top(i) * z - y; val r = Rect(maxOf(0f, -x).roundToInt(), t.roundToInt().coerceIn(0, bit.height), minOf(w, w * z - x).roundToInt().coerceAtMost(bit.width), (t + s.tall(i) * z).roundToInt().coerceIn(0, bit.height)); if (r.isEmpty) continue
            c.drawRect(r, white); val k = w * z / b.sizes[i].width; try { b.draw(i, bit, r, Matrix().apply { setScale(k, k); postTranslate(-x, t) }) } catch (_: IllegalStateException) { return@collectLatest } catch (_: java.io.IOException) { return@collectLatest } }
        sharp = Sharp(bit.asImageBitmap(), z, x, y)
    } }
    LaunchedEffect(b) { snapshotFlow { s.at }.collectLatest { delay(600); if (s.w > 0f) Kimi.place(id, it) } }
    DisposableEffect(b) { onDispose { if (s.w > 0f) Kimi.place(id, s.at) } }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().clipToBounds().onSizeChanged { val at = if (s.w == 0f) Kimi.place(id) else s.at; if (it.width > 0 && it.height > 0) s.fit(it.width.toFloat(), it.height.toFloat(), gap, at) }.semantics { contentDescription = "第 $now 页，共 $n 页" }
            .pointerInput(b) { var tapAt = 0L; var tapOn = Offset.Zero
                awaitEachGesture { val d = awaitFirstDown(false); val rolling = run?.isActive == true; run?.cancel(); val speed = VelocityTracker(); speed.addPosition(d.uptimeMillis, d.position); var go = false; var two = false; var line = false; var sum = Offset.Zero; var up = d.uptimeMillis
                    do { val e = awaitPointerEvent(); val k = e.calculateZoom(); val p = e.calculatePan(); val c = e.calculateCentroid(true); val on = e.changes.filter { it.pressed }; if (on.size > 1) two = true; sum += p; up = e.changes[0].uptimeMillis
                        if (!go && (sum.getDistance() > slop || abs(k - 1) > 0.01f)) { go = true; line = !two && abs(sum.y) > 2.2f * abs(sum.x) }  // 放大后竖着滑，不让它左右晃
                        if (go) { s.by(if (line && !two) Offset(0f, p.y) else p); if (two && c != Offset.Unspecified) s.zoom(c, s.z * k); e.changes.forEach { it.consume() } }
                        if (on.size == 1) speed.addPosition(on[0].uptimeMillis, on[0].position)
                    } while (e.changes.any { it.pressed })
                    if (go && !two) { val v = speed.calculateVelocity().let { if (line) Velocity(0f, it.y) else it }; run = scope.launch { var last = Offset.Zero; AnimationState(Offset.VectorConverter, Offset.Zero, Offset(v.x, v.y)).animateDecay(splineBasedDecay<Offset>(density)) { s.by(value - last); last = value } } }
                    else if (!go && !rolling) { if (up - tapAt < 320 && (d.position - tapOn).getDistance() < near) { tapAt = 0; val to = if (s.z > 1.2f) 1f else 2.2f; run = scope.launch { animate(s.z, to, animationSpec = soft()) { v, _ -> s.zoom(d.position, v) } } } else { tapAt = up; tapOn = d.position } }
                } }) {
            if (s.w > 0f) { for (i in s.page(0f)..s.page(s.h)) { val o = Offset(-s.x, s.top(i) * s.z - s.y); val z = Size(s.w * s.z, s.tall(i) * s.z); drawRect(Color.White, o, z); pages[i]?.let { drawImage(it, dstOffset = IntOffset(o.x.roundToInt(), o.y.roundToInt()), dstSize = IntSize(z.width.roundToInt(), z.height.roundToInt())) } }
                sharp?.let { p -> val k = s.z / p.z; if (s.z > 1.02f) drawImage(p.image, dstOffset = IntOffset((p.x * k - s.x).roundToInt(), (p.y * k - s.y).roundToInt()), dstSize = IntSize((p.image.width * k).roundToInt(), (p.image.height * k).roundToInt())) } }
        }
        if (n > 1) Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).press(label = "跳到某一页") { ask = true }, RoundedCornerShape(16.dp), Color(0xCC23222E)) { androidx.compose.material3.Text("$now / $n", Modifier.padding(16.dp, 8.dp), Color.White, fontSize = 14.5.sp) }
    }
    if (ask) { var t by remember { mutableStateOf("") }; val to = t.toIntOrNull()?.takeIf { it in 1..n }; fun jump() { to?.let { run?.cancel(); s.go((it - 1).toFloat()); ask = false } }
        AlertDialog({ ask = false }, { IconText("跳转", if (to == null) C.dim else C.violet) { jump() } }, dismissButton = { IconText("取消", C.dim) { ask = false } }, title = { androidx.compose.material3.Text("跳到第几页", fontSize = 19.sp) },
            text = { OutlinedTextField(t, { v -> t = v.filter { it in '0'..'9' }.take(5) }, placeholder = { androidx.compose.material3.Text("1 到 $n") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { jump() })) }) }
}
