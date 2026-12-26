package app.kiminai

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** 首页的三个常用请求：按钮上的字，和替你说的话。换成你自己常用的 */
val ASKS = listOf("今天安排" to "看看我今天有哪些提醒和定时任务，再说一件最该先做的事。", "看收件箱" to "看看收件箱里手机传来的文件，每个用一句话说是什么。", "晚上吃什么" to "给我 3 个今晚吃什么的选项，我来选。")

/** 首页和聊天是同一个页面的两头：0 是首页，1 是聊天，中间跟着手指走 */
class Fold(start: Float) {
    val p = Animatable(start); var travel = 1f
    suspend fun drag(dy: Float) = p.snapTo((p.value - dy / travel).coerceIn(-0.06f, 1.04f))
    suspend fun settle(v: Float) = p.animateTo(if (v < -900) 1f else if (v > 900) 0f else if (p.value > 0.5f) 1f else 0f, soft(), -v / travel)
    suspend fun to(x: Float) = p.animateTo(x, soft())
}

@Composable fun Chat(fold: Fold, openDrawer: () -> Unit, view: (FileInfo) -> Unit, open: (FileInfo) -> Unit, pick: (String) -> Unit, page: (String) -> Unit) {
    val scope = rememberCoroutineScope(); val density = LocalDensity.current; val list = rememberLazyListState(); val focus = LocalFocusManager.current
    var adding by remember { mutableStateOf(false) }
    fun say(text: String, files: List<Attachment> = emptyList()) { Kimi.send(text, files); adding = false; scope.launch { fold.to(1f) }; scope.launch { list.scrollToItem(0) } }
    BackHandler(fold.p.targetValue > 0.5f || adding) { if (adding) adding = false else { focus.clearFocus(); scope.launch { fold.to(0f) } } }
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        val high = maxHeight; val wide = maxWidth; val big = (high * 0.3f).coerceIn(84.dp, 232.dp); val small = 72.dp; val bar = 82.dp
        fold.travel = with(density) { (high * 0.5f).toPx() }
        val drag = Modifier.draggable(rememberDraggableState { d -> scope.launch { fold.drag(d) } }, Orientation.Vertical, onDragStarted = { focus.clearFocus() }, onDragStopped = { fold.settle(it) })
        val nested = remember { object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (fold.p.value >= 1f || source != NestedScrollSource.UserInput) return Offset.Zero; scope.launch { fold.drag(available.y) }; return Offset(0f, available.y) }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero; scope.launch { fold.drag(available.y * 0.7f) }; return available }
            override suspend fun onPreFling(available: Velocity): Velocity { if (fold.p.value >= 1f) return Velocity.Zero; scope.launch { fold.settle(available.y) }; return available }
        } }
        val homeFront by remember { derivedStateOf { fold.p.value < 0.5f } }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                BoxWithConstraints(Modifier.fillMaxSize().zIndex(if (homeFront) 1f else 0f).graphicsLayer { alpha = (1f - fold.p.value * 1.9f).coerceIn(0f, 1f); translationY = -fold.p.value.coerceAtLeast(0f) * 70.dp.toPx() }.then(drag)) {
                    Home(((maxHeight - big - 190.dp) / 46.dp).toInt().coerceIn(0, 5), big) { page("plans") }
                }
                Column(Modifier.fillMaxSize().graphicsLayer { val p = fold.p.value; alpha = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f); translationY = (1f - p) * 150.dp.toPx() }) {
                    Row(Modifier.fillMaxWidth().height(bar).then(drag).padding(start = 18.dp + small + 13.dp, end = 60.dp), verticalAlignment = Alignment.CenterVertically) { Column { Text("基米奈", fontSize = 19.sp, fontWeight = FontWeight.SemiBold); State(true) } }
                    HorizontalDivider(color = C.line)
                    Box(Modifier.weight(1f).nestedScroll(nested)) {
                        val items = Kimi.items; val pending = Kimi.pending; val working = Kimi.status == "working"; val lastMe = items.indexOfLast { it.role == "me" }
                        val newest = pending.lastOrNull()?.id ?: items.lastOrNull()?.id
                        LaunchedEffect(newest) { if (list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0) }
                        if (items.isEmpty() && pending.isEmpty()) Text(if (Kimi.loaded) "新的一段，想说什么都行" else if (Kimi.online) "正在连接…" else "", Modifier.align(Alignment.Center), C.dim, 15.sp)
                        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(16.dp, 18.dp), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Bottom)) {
                            if (working && (items.lastOrNull()?.role != "steps" || pending.isNotEmpty())) item("thinking") { Box(Modifier.animateItem()) { Thinking() } }
                            items(pending.asReversed(), { it.id }) { p -> Box(Modifier.animateItem()) { Waiting(p) } }
                            items(items.asReversed(), { it.id }) { i -> Box(Modifier.animateItem().fillMaxWidth()) { when (i.role) {
                                "me" -> Mine(i.text) { i.files.forEach { FileView(it, view, open) } }
                                "her" -> Column { Said(i.text, Reply("${Kimi.conv}:${i.id}", items.filter { it.role == "me" && it.id > i.id }.map { it.text } + pending.map { it.text }) { say(it) }); Listen(i) }
                                "steps" -> Steps(i.steps, (working || Kimi.status == "blocked") && i === items.last() && items.indexOf(i) > lastMe)
                                "note" -> Row(verticalAlignment = Alignment.CenterVertically) { HorizontalDivider(Modifier.weight(1f), color = C.line); Text(i.text, Modifier.padding(horizontal = 10.dp), C.dim, 13.sp); HorizontalDivider(Modifier.weight(1f), color = C.line) }
                                "task" -> Row(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) { Icon(Icons.clock, null, Modifier.size(17.dp), C.dim); Text("到点了：${i.text}", color = C.dim, fontSize = 14.5.sp) }
                                "files" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { i.files.forEach { FileView(it, view, open) } }
                            } } }
                            if (Kimi.older) item("older") { Box(Modifier.fillMaxWidth(), Alignment.Center) { IconText("看更早的") { Kimi.more() } } }
                        }
                        val far by remember { derivedStateOf { list.firstVisibleItemIndex > 3 } }
                        this@Column.AnimatedVisibility(far, Modifier.align(Alignment.BottomEnd).padding(14.dp), scaleIn(bouncy()) + fadeIn(), scaleOut() + fadeOut()) { Surface(shape = CircleShape, color = C.sheet, border = BorderStroke(1.dp, C.line)) { IconButton(Icons.down, "回到最新", size = 46.dp) { scope.launch { list.animateScrollToItem(0) } } } }
                    }
                }
            }
            Bars(fold, { t -> say(t) }) { scope.launch { fold.to(1f) } }
            Tray()
            AnimatedVisibility(adding, enter = scaleIn(bouncy(), 0.7f, TransformOrigin(0.1f, 1f)) + fadeIn() + androidx.compose.animation.expandVertically(soft()), exit = scaleOut(tween(120), 0.8f, TransformOrigin(0.1f, 1f)) + fadeOut(tween(120)) + androidx.compose.animation.shrinkVertically()) {
                Row(Modifier.fillMaxWidth().padding(14.dp, 8.dp, 14.dp, 0.dp), Arrangement.spacedBy(9.dp)) { listOf(Triple(Icons.camera, "拍照", "camera"), Triple(Icons.image, "相册", "album"), Triple(Icons.file, "文件", "file")).forEach { (i, n, k) ->
                    Surface(Modifier.weight(1f).height(76.dp).press { adding = false; pick(k) }, RoundedCornerShape(18.dp), C.card) { Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) { Icon(i, null, tint = C.violet); Text(n, Modifier.padding(top = 5.dp), fontSize = 14.sp) } } } }
            }
            Composer(adding, { adding = !adding }) { t, f -> say(t, f) }
        }
        // 大图：只改缩放和位置，滑动时不用重新排版
        Box(Modifier.zIndex(2f).size(big).graphicsLayer {
            val p = fold.p.value; transformOrigin = TransformOrigin(0f, 0f); val s = 1f + (small / big - 1f) * p; scaleX = s; scaleY = s
            translationX = androidx.compose.ui.util.lerp(((wide - big) / 2).toPx(), 18.dp.toPx(), p); translationY = androidx.compose.ui.util.lerp((high * 0.035f).toPx(), 4.dp.toPx(), p) - sin(p.coerceIn(0f, 1f) * PI).toFloat() * 14.dp.toPx()
            rotationZ = -sin(p.coerceIn(0f, 1f) * PI).toFloat() * 7f
        }.then(drag).press(label = if (homeFront) "去聊天" else "回首页") { focus.clearFocus(); scope.launch { fold.to(if (homeFront) 1f else 0f) } }) { Face(Kimi.mood, Modifier.fillMaxSize()) }
        IconButton(Icons.menu, "会话、记忆和文件", Modifier.zIndex(3f).align(Alignment.TopEnd).padding(top = 16.dp, end = 10.dp)) { focus.clearFocus(); openDrawer() }
        if (Kimi.update != null) Box(Modifier.zIndex(3f).align(Alignment.TopEnd).padding(top = 25.dp, end = 18.dp)) { Dot(C.violet) }
    }
}

@Composable fun State(compact: Boolean) {
    val (c, t) = when {
        !Kimi.online -> C.red to "连不上电脑"
        !Kimi.loaded -> C.dim to "正在连接…"
        Kimi.status == "off" -> C.dim to "没在运行"
        Kimi.status == "blocked" -> C.amber to "在等你确认"
        Kimi.status == "working" -> C.violet to "正在帮你做事"
        Kimi.mood == "done" -> C.green to "做完了"
        Kimi.halted && Kimi.mood == "idle" -> C.green to "停下了"
        Kimi.mood == "sleeping" -> C.green to if (compact) "睡着了，说话就醒" else "基米奈睡着了，说话就醒"
        else -> C.green to if (compact) "在休息" else "基米奈在休息，有事直接说"
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Dot(c); Text(t, color = C.dim, fontSize = if (compact) 14.sp else 15.sp) }
}
@Composable private fun Home(space: Int, big: androidx.compose.ui.unit.Dp, plans: () -> Unit) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Spacer(Modifier.height(big + 34.dp)); val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    Text(if (Kimi.user.isEmpty()) greeting(h) else "${greeting(h)}，${Kimi.user}", fontSize = 25.sp, fontWeight = FontWeight.SemiBold); Spacer(Modifier.height(6.dp)); State(false)
    val p = Kimi.plans.firstOrNull().takeIf { space >= 2 }
    if (p != null) Card(Modifier.padding(18.dp, 22.dp, 18.dp, 0.dp).press(label = "看提醒和定时", onClick = plans)) { Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { Icon(if (p.remind) Icons.bell else Icons.clock, null, Modifier.size(20.dp), C.violet); Text(p.name, Modifier.weight(1f), fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(soon(p.next * 1000, System.currentTimeMillis()), color = C.dim, fontSize = 14.5.sp) } }
}
/** 每条回复下面的播放按钮：点了才念，再点就停 */
@Composable private fun Listen(i: Item) {
    val ctx = LocalContext.current; val on = Voice.at == Voice.key(Kimi.conv, i); val word = if (!on) "念出来" else if (Voice.sounding) "停下" else "正在准备…"
    Row(Modifier.offset(x = (-9).dp).height(40.dp).press(label = word) { Voice.toggle(ctx, Kimi.conv, i) }.padding(horizontal = 9.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        if (on && !Voice.sounding) CircularProgressIndicator(Modifier.size(17.dp), C.violet, 2.dp) else Icon(if (on) Icons.halt else Icons.play, if (on) null else word, Modifier.size(20.dp), if (on) C.violet else C.dim)
        if (on) Text(word, color = C.violet, fontSize = 13.5.sp)
    }
}
/** 输入框上方的一条：断线、没在运行、等确认，或首页的常用请求 */
@Composable private fun Bars(fold: Fold, say: (String) -> Unit, chat: () -> Unit) {
    val a = Kimi.approval
    if (!Kimi.online) Strip("连不上电脑，看看手机上的 Tailscale 开了没有", "重试") { Kimi.restart() }
    else if (Kimi.status == "off") Strip("基米奈没在运行", "叫醒她") { Kimi.act { Kimi.post("/v1/wake") } }
    else if (a != null && Sheets.hidden == a.id) Strip("她在等你确认", "查看") { Sheets.hidden = null }
    Row(Modifier.fillMaxWidth().layout { m, c -> val r = m.measure(c); val k = (1f - fold.p.value).coerceIn(0f, 1f); layout(r.width, (r.height * k).roundToInt()) { if (k > 0.02f) r.placeWithLayer(0, 0) { alpha = (k * 1.6f - 0.6f).coerceIn(0f, 1f) } } }.padding(14.dp, 6.dp, 14.dp, 0.dp), Arrangement.spacedBy(9.dp)) {
        ASKS.forEach { (n, t) -> Surface(Modifier.weight(1f).height(48.dp).press(Kimi.online && Kimi.status == "idle") { say(t) }, RoundedCornerShape(14.dp), Color.Transparent, border = BorderStroke(1.dp, C.line)) { Box(contentAlignment = Alignment.Center) { Text(n, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1) } } }
    }
}
@Composable private fun Strip(t: String, b: String, f: () -> Unit) = Surface(Modifier.fillMaxWidth().padding(14.dp, 6.dp), RoundedCornerShape(14.dp), C.card) { Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(t, Modifier.weight(1f).padding(vertical = 10.dp), fontSize = 14.5.sp); Box(Modifier.heightIn(min = 48.dp).press(onClick = f).padding(horizontal = 16.dp), Alignment.Center) { Text(b, color = C.violet, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) } } }

@Composable private fun Mine(text: String, files: @Composable () -> Unit) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.End) {
    files(); Surface(Modifier.widthIn(max = 290.dp), RoundedCornerShape(19.dp, 19.dp, 5.dp, 19.dp), C.me) { SelectionContainer { Text(text, Modifier.padding(15.dp, 10.dp), fontSize = 16.sp, lineHeight = 24.sp) } }
}
@Composable private fun Waiting(p: Pending) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
    Mine(p.text) { p.files.forEach { a -> if (a.image) Thumb(a, 96.dp) else Text(a.name, color = C.dim, fontSize = 14.sp) } }
    val e = p.error
    if (e != null) Row(verticalAlignment = Alignment.CenterVertically) { Text(e, Modifier.weight(1f, false), C.red, 13.5.sp); IconText("重试") { Kimi.deliver(p) }; IconText("撤回") { Kimi.pending -= p; if (Kimi.draft.isEmpty()) Kimi.draft = p.text; if (Kimi.attachments.isEmpty()) Kimi.attachments.addAll(p.files) } }
    else Text(if (p.sent) "已送到" else "正在发送…", Modifier.padding(top = 4.dp), C.dim, 13.sp)
}
@Composable fun IconText(t: String, c: Color = C.violet, f: () -> Unit) = Box(Modifier.heightIn(min = 44.dp).press(onClick = f).padding(horizontal = 10.dp), Alignment.Center) { Text(t, color = c, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold) }
@Composable private fun Thinking() { val t = rememberInfiniteTransition(label = "")
    Row(Modifier.height(28.dp).semantics { contentDescription = "基米奈在想" }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { repeat(3) { i -> val y by t.animateFloat(0f, -6f, infiniteRepeatable(tween(420, i * 130), RepeatMode.Reverse), ""); Box(Modifier.graphicsLayer { translationY = y.dp.toPx() }) { Dot(C.violet) } } } }
@Composable private fun Steps(s: List<String>, now: Boolean) {
    var all by remember { mutableStateOf(false) }; val shown = if (all || s.size <= 4) s else if (now) s.takeLast(3) else emptyList()
    Surface(Modifier.fillMaxWidth().animateContentSize(soft()).press(s.size > 4, if (all) "收起" else "看全部") { all = !all }, RoundedCornerShape(16.dp), C.card) { Column(Modifier.padding(16.dp, 13.dp), Arrangement.spacedBy(6.dp)) {
        if (s.size > 4) Text(if (all) "收起" else if (now) "前面做了 ${s.size - 3} 步" else "做了 ${s.size} 步，点开看", color = C.dim, fontSize = 14.5.sp)
        shown.forEachIndexed { i, t -> val last = now && i == shown.lastIndex; Row(verticalAlignment = Alignment.CenterVertically) { if (last) { Pulse(); Spacer(Modifier.width(8.dp)) }; Text(if (!last) t else if (Kimi.status == "blocked") "等你确认：$t" else "正在$t…", color = if (last) C.text else C.dim, fontSize = 14.5.sp, lineHeight = 21.sp) } }
    } }
}
@Composable private fun Pulse() { val t = rememberInfiniteTransition(label = ""); val a by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(700), RepeatMode.Reverse), ""); Box(Modifier.graphicsLayer { alpha = a }) { Dot(C.violet) } }

@Composable fun FileView(f: FileInfo, view: (FileInfo) -> Unit, open: (FileInfo) -> Unit) {
    if (f.image && f.size != null) {
        val (b, ok) = picture(f.path + f.version, 900) { Kimi.fetch(f) }
        if (ok) { val ratio = b?.let { it.width.toFloat() / it.height } ?: 1f
            Surface(Modifier.widthIn(max = 240.dp).heightIn(max = 300.dp).aspectRatio(ratio.coerceIn(0.5f, 2.2f)).press(b != null, "放大看 ${f.name}") { view(f) }, RoundedCornerShape(18.dp), C.card) { if (b != null) Image(b, f.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Box(contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp) } }
            return }
    }
    val p = Kimi.downloads[f.path]
    Surface(Modifier.widthIn(max = 330.dp).fillMaxWidth().press(f.size != null, "打开 ${f.name}") { open(f) }, RoundedCornerShape(16.dp), C.card) { Row(Modifier.padding(14.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(C.me), Alignment.Center) { if (p != null) CircularProgressIndicator({ p }, Modifier.size(26.dp), strokeWidth = 3.dp) else Icon(if (f.image) Icons.image else Icons.file, null, tint = C.violet) }
        Column(Modifier.weight(1f)) { Text(f.name, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis); Text(sizeText(f.size), color = C.dim, fontSize = 13.sp) }
    } }
}
@Composable private fun Thumb(a: Attachment, s: androidx.compose.ui.unit.Dp) { val f = a.file; val (b, _) = picture(a.id + (f != null || a.progress > 0), 300) { f }
    Surface(Modifier.size(s), RoundedCornerShape(14.dp), C.card) { if (b != null) Image(b, a.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Box(contentAlignment = Alignment.Center) { Icon(Icons.image, null, tint = C.dim) } } }
@Composable private fun Tray() = AnimatedVisibility(Kimi.attachments.isNotEmpty()) { Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(14.dp, 8.dp, 14.dp, 0.dp), Arrangement.spacedBy(10.dp)) {
    Kimi.attachments.forEach { a -> key(a.id) { Box(Modifier.size(86.dp)) {
        if (a.image) Thumb(a, 86.dp) else Surface(Modifier.fillMaxSize(), RoundedCornerShape(14.dp), C.card) { Column(Modifier.padding(9.dp), Arrangement.SpaceBetween) { Icon(Icons.file, null, Modifier.size(22.dp), C.violet); Text(a.name, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) } }
        if (a.path == null) Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(Color(if (a.error == null) 0x99000000 else 0xF03A2230)).press(a.error != null) { Kimi.retry(a) }, Alignment.Center) { val e = a.error; val pr by animateFloatAsState(a.progress, label = ""); if (e == null) CircularProgressIndicator({ pr }, Modifier.size(34.dp), Color.White, 3.dp, Color(0x55FFFFFF)) else Text(if (a.file == null) e else "$e，点一下重试", Modifier.padding(6.dp), Color.White, 11.sp, lineHeight = 13.sp, maxLines = 5) }
        Box(Modifier.align(Alignment.TopEnd).size(34.dp).press(label = "去掉 ${a.name}") { Kimi.drop(a) }, Alignment.Center) { Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xDD17132E)), Alignment.Center) { Icon(Icons.close, "去掉", Modifier.size(13.dp), Color.White) } }
    } } }
} }
@Composable private fun Composer(adding: Boolean, add: () -> Unit, say: (String, List<Attachment>) -> Unit) {
    val files = Kimi.attachments; val ready = files.all { it.path != null }; val has = Kimi.draft.isNotBlank() || files.isNotEmpty(); val stop = Kimi.status == "working" && !has; val hap = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().padding(8.dp, 10.dp, 14.dp, 12.dp), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
        val r by animateFloatAsState(if (adding) 45f else 0f, bouncy(), label = ""); IconButton(Icons.plus, if (adding) "收起" else "加图片或文件", Modifier.graphicsLayer { rotationZ = r }, C.dim, 50.dp, add)
        Surface(Modifier.weight(1f).heightIn(min = 50.dp), RoundedCornerShape(25.dp), C.card) {
            BasicTextField(Kimi.draft, { if (it.length <= 8000) Kimi.draft = it }, Modifier.padding(19.dp, 13.dp).heightIn(max = 132.dp), textStyle = TextStyle(C.text, 16.sp, lineHeight = 24.sp), cursorBrush = SolidColor(C.violet), decorationBox = { f -> Box { if (Kimi.draft.isEmpty()) Text(if (Kimi.status == "working") "可以继续补充" else if (files.isNotEmpty()) "想让她怎么处理？" else "跟基米奈说点什么", color = C.dim, fontSize = 16.sp, maxLines = 1); f() } })
        }
        Spacer(Modifier.width(2.dp)); val on = stop || (has && ready && Kimi.online && Kimi.approval == null)
        Surface(Modifier.size(50.dp).graphicsLayer { alpha = if (on) 1f else 0.45f }.press(on, if (stop) "停下" else "发送") { hap.performHapticFeedback(HapticFeedbackType.LongPress); if (stop) Kimi.act { Kimi.post("/v1/stop"); Kimi.halted = true } else { val t = Kimi.draft; val f = files.toList(); Kimi.draft = ""; files.clear(); say(t, f) } }, CircleShape, if (stop) C.card else C.violet, border = if (stop) BorderStroke(1.dp, C.line) else null) {
            Box(contentAlignment = Alignment.Center) { if (stop) Box(Modifier.size(15.dp).clip(RoundedCornerShape(3.dp)).background(C.text).semantics { contentDescription = "停下" }) else Icon(Icons.up, "发送", tint = C.onViolet) } }
    }
}

// ---------- 从底部弹出的面板 ----------
object Sheets { var hidden by mutableStateOf<String?>(null) }
/** 跟着手指走，往下一甩就收起；往上拉有弹性 */
@Composable fun Sheet(close: () -> Unit, top: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope(); val y = remember { Animatable(1f) }; var h by remember { mutableIntStateOf(1) }  // 0 完全打开，1 完全收起
    LaunchedEffect(Unit) { y.animateTo(0f, spring078()) }
    fun leave() { scope.launch { y.animateTo(1f, tween(190)); close() } }
    BackHandler { leave() }
    val drag = Modifier.draggable(rememberDraggableState { d -> scope.launch { y.snapTo((y.value + d / h * if (y.value < 0) 0.25f else 1f).coerceIn(-0.12f, 1f)) } }, Orientation.Vertical, onDragStopped = { v -> if (v > 1100 || y.value > 0.35f) leave() else scope.launch { y.animateTo(0f, bouncy(), v / h) } })
    Box(Modifier.fillMaxSize().zIndex(5f)) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = (1f - y.value).coerceIn(0f, 1f) }.background(Color(0x9907070C)).pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(); if (e.changes.all { !it.pressed && it.previousPressed && !it.isConsumed }) leave(); e.changes.forEach { it.consume() } } } })
        Column(Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().statusBarsPadding().padding(top = if (top == null) 24.dp else 90.dp).onSizeChanged { h = it.height.coerceAtLeast(1) }.offset { IntOffset(0, (y.value * h).roundToInt()) }.then(drag), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.TopCenter) {
                Surface(Modifier.fillMaxWidth().layout { m, c -> val r = m.measure(c); layout(r.width, r.height) { r.place(0, 0) } }, RoundedCornerShape(28.dp, 28.dp, 0.dp, 0.dp), C.sheet, border = BorderStroke(1.dp, C.line)) { Column(Modifier.navigationBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (top == null) Box(Modifier.padding(vertical = 11.dp).size(38.dp, 4.dp).clip(CircleShape).background(C.edge)) else Spacer(Modifier.height(76.dp)); Box(Modifier.fillMaxWidth()) { content() } } }
                if (top != null) Box(Modifier.size(148.dp).offset(y = (-74).dp).graphicsLayer { rotationZ = y.value * 14f }) { top() }
            }
        }
    }
}
private fun spring078() = androidx.compose.animation.core.spring<Float>(0.74f, 340f)

@Composable fun Confirm(a: Approval) {
    val hap = LocalHapticFeedback.current; var sending by remember(a.id) { mutableStateOf(false) }; var ready by remember(a.id) { mutableStateOf(false) }; val born = remember(a.id) { SystemClock.uptimeMillis() }
    LaunchedEffect(a.id) { kotlinx.coroutines.delay(700); ready = true }  // 刚弹出时不接受点击，免得误按
    fun decide(yes: Boolean) { if (sending || SystemClock.uptimeMillis() - born < 700) return; hap.performHapticFeedback(HapticFeedbackType.LongPress); sending = true; Kimi.act({ sending = false }) { Kimi.post("/v1/decide", org.json.JSONObject().put("id", a.id).put("allow", yes)); if (!yes) Kimi.halted = true } }
    Sheet({ Sheets.hidden = a.id }, { Face("received", Modifier.fillMaxSize()) }) { Column(Modifier.padding(20.dp, 0.dp, 20.dp, 22.dp)) {
        Text(a.title, Modifier.fillMaxWidth(), fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (a.note.isNotEmpty()) Text(a.note, Modifier.fillMaxWidth().padding(top = 3.dp), C.amber, 14.5.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (a.fields.isNotEmpty() || a.body.isNotEmpty()) Surface(Modifier.padding(top = 14.dp).weight(1f, false).fillMaxWidth(), RoundedCornerShape(16.dp), C.bg) { SelectionContainer { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 13.dp), Arrangement.spacedBy(8.dp)) {
            a.fields.forEach { (k, v) -> if (v.length > 60 || '\n' in v || k.length > 6) Column { Text(k, color = C.dim, fontSize = 14.sp); Text(v, fontSize = 15.sp, lineHeight = 23.sp) } else Row { Text(k, Modifier.width(58.dp), C.dim, 15.sp); Text(v, fontSize = 15.sp, lineHeight = 23.sp) } }
            if (a.body.isNotEmpty()) Text(a.body, fontSize = 15.sp, lineHeight = 23.sp)
        } } }
        Row(Modifier.padding(top = 17.dp), Arrangement.spacedBy(12.dp)) { BigButton("拒绝", Modifier.weight(1f), enabled = !sending) { decide(false) }; BigButton(if (sending) "正在告诉她…" else "允许这一次", Modifier.weight(1f), true, ready && !sending) { decide(true) } }
    } }
}
