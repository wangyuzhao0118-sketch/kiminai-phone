package app.kiminai

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.abs

@Composable fun Field(v: String, set: (String) -> Unit, hint: String, modifier: Modifier = Modifier, opt: KeyboardOptions = KeyboardOptions.Default, act: KeyboardActions = KeyboardActions.Default, lines: Int = 1, big: Boolean = false) =
    Surface(modifier.heightIn(min = 50.dp), RoundedCornerShape(16.dp), C.card, border = BorderStroke(1.dp, C.line)) { BasicTextField(v, set, Modifier.fillMaxWidth().padding(16.dp, 13.dp), textStyle = TextStyle(C.text, if (big) 21.sp else 16.sp, letterSpacing = if (big) 3.sp else 0.sp, lineHeight = 24.sp), singleLine = lines == 1, maxLines = lines, keyboardOptions = opt, keyboardActions = act, cursorBrush = SolidColor(C.violet), decorationBox = { f -> Box { if (v.isEmpty()) Text(hint, color = C.dim, fontSize = 16.sp); f() } }) }

// ---------- 配对 ----------
@Composable fun Pair(link: String) {
    var host by remember(link) { mutableStateOf(link.ifEmpty { Kimi.host }) }; var code by remember { mutableStateOf("") }; var error by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    fun go() { if (busy) return; busy = true; error = ""; Kimi.scope.launch { try { Kimi.pair(host, code) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = Kimi.why(e) } finally { busy = false } } }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Face(if (busy) "working" else "received", Modifier.size(190.dp)); Text("和基米奈配对", fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
        Text("先打开手机上的 Tailscale，再输入电脑上显示的地址和配对码。", color = C.dim, fontSize = 15.sp, lineHeight = 22.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Field(host, { host = it }, "地址，例如 100.x.x.x", Modifier.widthIn(max = 420.dp).fillMaxWidth(), KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next))
        Field(code, { code = it.uppercase().take(9) }, "配对码", Modifier.widthIn(max = 420.dp).fillMaxWidth(), KeyboardOptions(KeyboardCapitalization.Characters, false, KeyboardType.Ascii, ImeAction.Go), KeyboardActions(onGo = { go() }), big = true)
        if (error.isNotEmpty()) Text(error, color = C.red, fontSize = 15.sp)
        BigButton(if (busy) "正在配对…" else "配对", Modifier.widthIn(max = 420.dp).fillMaxWidth(), true, !busy && host.isNotBlank() && code.filterNot { it == ' ' }.length == 8, onClick = ::go)
    }
}

// ---------- 会话列表 ----------
@Composable fun Talks(open: Boolean, close: () -> Unit, went: (Boolean) -> Unit, page: (String) -> Unit) {
    var q by remember { mutableStateOf("") }; var list by remember { mutableStateOf<List<Talk>?>(null) }; var error by remember { mutableStateOf("") }; var rename by remember { mutableStateOf<Talk?>(null) }; var moving by remember { mutableStateOf<String?>(null) }; var round by remember { mutableIntStateOf(0) }; var unpair by remember { mutableStateOf(false) }
    LaunchedEffect(open, q, round, Kimi.conv) { if (!open) return@LaunchedEffect; if (q.isNotEmpty()) delay(250)
        try { list = Kimi.get("/v1/conversations?q=${Kimi.q(q)}").optJSONArray("items").objects().map { Talk(it.text("id"), it.text("title"), it.text("last"), it.optDouble("at")) }; error = "" } catch (e: CancellationException) { throw e } catch (e: Exception) { error = Kimi.why(e) } }
    fun go(id: String?) { if (moving != null) return; moving = id ?: "new"; Kimi.act({ moving = null }) { Kimi.post("/v1/open", JSONObject().put("conv", id ?: JSONObject.NULL)); close(); went(id == null) } }
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 14.dp)) {
        Surface(Modifier.padding(top = 14.dp).fillMaxWidth().height(54.dp).press { go(null) }, RoundedCornerShape(17.dp), C.violet) { Row(Modifier.padding(horizontal = 18.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Icons.plus, null, tint = C.onViolet); Text(if (moving == "new") "正在打开…" else "新会话", color = C.onViolet, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) } }
        Field(q, { q = it }, "搜索说过的话", Modifier.padding(vertical = 10.dp).fillMaxWidth())
        val l = list; val now = System.currentTimeMillis()
        if (error.isNotEmpty()) Text(error, Modifier.padding(6.dp), C.red, 14.5.sp) else if (l != null && l.isEmpty()) Text(if (q.isEmpty()) "还没有会话" else "没找到“$q”", Modifier.padding(6.dp), C.dim, 15.sp)
        LazyColumn(Modifier.weight(1f)) { l.orEmpty().groupBy { day((it.at * 1000).toLong(), now) }.forEach { (d, ts) ->
            item(d) { Text(d, Modifier.animateItem().padding(6.dp, 14.dp, 0.dp, 6.dp), C.dim, 13.5.sp, fontWeight = FontWeight.SemiBold) }
            items(ts, { it.id }) { t -> Surface(Modifier.animateItem().padding(bottom = 4.dp).fillMaxWidth().press { if (t.id == Kimi.conv) { close(); went(false) } else go(t.id) }, RoundedCornerShape(14.dp), if (t.id == Kimi.conv) C.me else Color.Transparent) { Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) { Text(t.title, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); if (moving == t.id) Text("正在切换…", color = C.violet, fontSize = 13.sp) else if (t.last != t.title) Text(t.last, color = C.dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                IconButton(Icons.more, "改名", tint = C.dim, size = 46.dp) { rename = t } } } }
        } }
        HorizontalDivider(color = C.line)
        listOf(Triple(Icons.clock, "提醒和定时", "plans"), Triple(Icons.memory, "记忆", "memory"), Triple(Icons.folder, "她做好的文件", "files")).forEach { (i, n, k) -> Row(Modifier.fillMaxWidth().height(50.dp).press { page(k) }.padding(horizontal = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(i, null, tint = C.violet); Text(n, fontSize = 16.sp) } }
        var asking by remember { mutableStateOf(false) }; val u = Kimi.update
        Row(Modifier.fillMaxWidth().height(50.dp).press { if (u != null) { close(); Kimi.offer = true } else if (!asking) { asking = true; Kimi.act({ asking = false }) { Kimi.checkUpdate(); if (Kimi.offer) close() } } }.padding(horizontal = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Icons.save, null, tint = if (u != null) C.violet else C.dim)
            Text(if (u != null) "更新到 ${u.name}" else if (asking) "正在检查…" else "检查更新", Modifier.weight(1f), if (u != null) C.text else C.dim, 16.sp); if (u != null) Dot(C.violet) else Text(BuildConfig.VERSION_NAME, color = C.dim, fontSize = 14.sp) }
        Row(Modifier.fillMaxWidth().height(50.dp).press { unpair = true }.padding(horizontal = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Icons.unlink, null, tint = C.dim); Text("断开这台手机", color = C.dim, fontSize = 16.sp) }
        Text("图片 jiangnanquan · 角色 ZipZipPipe · 不可商用", Modifier.padding(8.dp, 6.dp), C.dim, 12.sp)
    }
    rename?.let { t -> var n by remember(t.id) { mutableStateOf(TextFieldValue(t.title, TextRange(0, t.title.length))) }; val fr = remember { FocusRequester() }; LaunchedEffect(t.id) { delay(120); fr.requestFocus() }
        AlertDialog({ rename = null }, { IconText("保存") { Kimi.act { Kimi.post("/v1/rename", JSONObject().put("conv", t.id).put("title", n.text)); round++ }; rename = null } }, dismissButton = { IconText("取消", C.dim) { rename = null } }, title = { Text("给会话改名", fontSize = 19.sp) }, text = { OutlinedTextField(n, { if (it.text.length <= 40) n = it }, Modifier.focusRequester(fr), singleLine = true) }) }
    if (unpair) AlertDialog({ unpair = false }, { IconText("断开", C.red) { unpair = false; close(); Kimi.forget() } }, dismissButton = { IconText("取消", C.dim) { unpair = false } }, title = { Text("断开这台手机？", fontSize = 19.sp) }, text = { Text("再用时要重新配对。聊天和记忆都在电脑上，不会少。") })
}

// ---------- 记忆 ----------
@Composable fun Head(t: String, back: () -> Unit, more: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Icons.back, "返回", onClick = back); Text(t, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis); more() }
private val HINT = mapOf("偏好" to "你喜欢怎样", "决定" to "你定下的事", "项目" to "正在做的事", "未完成" to "还没做完的")
@Composable fun MemoryPage(back: () -> Unit) {
    var m by remember { mutableStateOf<Memories?>(null) }; var tab by remember { mutableIntStateOf(0) }; var edit by remember { mutableStateOf<Memo?>(null) }; var busy by remember { mutableStateOf(false) }; var sure by remember { mutableStateOf(false) }; var error by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { try { m = memoriesOf(Kimi.get("/v1/memory")) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = Kimi.why(e) } }
    fun change(done: () -> Unit = {}, vararg kv: kotlin.Pair<String, Any>) { if (busy) return; busy = true
        Kimi.act({ busy = false }) { try { m = memoriesOf(Kimi.post("/v1/memory", JSONObject(kv.toMap()))); done() } catch (e: ApiError) { if (e.code == 409) { m = memoriesOf(Kimi.get("/v1/memory")); edit = null }; throw e } } }
    val undo = { change({ Kimi.notice = Notice("已撤销") }, "op" to "undo") }
    Box(Modifier.fillMaxSize().background(C.bg)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Head("记忆", back) { IconButton(Icons.plus, "记一条", tint = C.violet) { edit = Memo("", "偏好", "", "", false) } }
            Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(46.dp).clip(RoundedCornerShape(15.dp)).background(C.card).padding(4.dp)) { listOf("记着的", "整理记录").forEachIndexed { i, t -> val a by animateFloatAsState(if (tab == i) 1f else 0f, soft(), label = ""); Box(Modifier.weight(1f).fillMaxHeight().press { tab = i }.clip(RoundedCornerShape(12.dp)).background(C.me.copy(alpha = a.coerceIn(0f, 1f))), Alignment.Center) { Text(t, fontSize = 15.sp, fontWeight = if (tab == i) FontWeight.SemiBold else FontWeight.Normal) } } }
            val v = m
            if (v == null) Box(Modifier.fillMaxSize(), Alignment.Center) { Text(error.ifEmpty { "正在打开…" }, color = C.dim) }
            else if (tab == 0) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (v.items.isEmpty()) item { Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) { Face("sleeping", Modifier.size(150.dp)); Text("还没有长期记忆", Modifier.padding(top = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text("空闲 2 小时后她会自己整理，你也可以先记一条。", Modifier.padding(top = 4.dp), C.dim, 14.5.sp) } }
                v.cats.forEach { c -> val l = v.items.filter { it.cat == c }.sortedByDescending { it.pinned }; if (l.isNotEmpty()) item(c) { Card(Modifier.animateItem().fillMaxWidth().animateContentSize(soft())) {
                    Row(Modifier.padding(bottom = 4.dp)) { Text(c, fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text(HINT[c] ?: "", Modifier.padding(start = 10.dp, top = 2.dp).weight(1f), C.dim, 13.5.sp); Text("${l.size}", color = C.dim, fontSize = 15.sp) }
                    l.forEach { e -> HorizontalDivider(color = C.line); Row(Modifier.fillMaxWidth().press(label = "修改") { edit = e }.padding(vertical = 11.dp), Arrangement.spacedBy(10.dp)) { Column(Modifier.weight(1f)) { Text(e.text, fontSize = 15.5.sp, lineHeight = 23.sp); if (e.date.isNotEmpty()) Text(e.date, Modifier.padding(top = 2.dp), C.dim, 13.sp) }; if (e.pinned) Icon(Icons.pin, "已固定", Modifier.size(19.dp).padding(top = 3.dp), C.amber) } }
                } } }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (v.undo) item { BigButton(if (busy) "正在撤销…" else "撤销最近一次改动", Modifier.fillMaxWidth(), enabled = !busy) { sure = true } }
                if (v.today.isNotEmpty()) item { Card(Modifier.fillMaxWidth()) { Text("今天的流水", fontSize = 16.sp, fontWeight = FontWeight.SemiBold); Text("她随手记的，之后会整理进长期记忆", color = C.dim, fontSize = 13.5.sp); v.today.forEach { Text(it.removePrefix("- "), Modifier.padding(top = 8.dp), fontSize = 14.5.sp, lineHeight = 21.sp) } } }
                items(v.diary) { d -> Card(Modifier.fillMaxWidth()) { Text(d.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold); d.items.forEach { Text(it, Modifier.padding(top = 7.dp), if (it.startsWith("未采纳")) C.dim else C.text, 14.5.sp, lineHeight = 21.sp) } } }
                if (v.diary.isEmpty()) item { Text("还没整理过", Modifier.padding(6.dp), C.dim, 15.sp) }
            }
        }
        edit?.let { e -> key(e.id) { Sheet({ edit = null }) { var t by remember { mutableStateOf(e.text) }; var c by remember { mutableStateOf(e.cat) }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 2.dp, 20.dp, 20.dp), Arrangement.spacedBy(14.dp)) {
                Text(if (e.id.isEmpty()) "记一条" else "修改记忆", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { m?.cats.orEmpty().forEach { k -> Surface(Modifier.weight(1f).height(44.dp).press { c = k }, RoundedCornerShape(13.dp), if (k == c) C.me else Color.Transparent, border = BorderStroke(1.dp, if (k == c) C.violet else C.line)) { Box(contentAlignment = Alignment.Center) { Text(k, fontSize = 15.sp, maxLines = 1) } } } }
                Field(t, { t = it.take(120) }, "一句话，不写密码和账号", Modifier.fillMaxWidth(), lines = 5)
                if (e.id.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton("删除", Modifier.weight(1f), color = C.red, enabled = !busy) { change({ edit = null; Kimi.notice = Notice("已删除", "撤销", undo) }, "op" to "delete", "id" to e.id) }
                    BigButton(if (e.pinned) "取消固定" else "固定", Modifier.weight(1f), enabled = !busy) { change({ edit = null }, "op" to if (e.pinned) "unpin" else "pin", "id" to e.id) } }
                BigButton(if (busy) "正在保存…" else "保存", Modifier.fillMaxWidth(), true, !busy && t.trim().length >= 2 && (t.trim() != e.text || c != e.cat)) { change({ edit = null }, "op" to if (e.id.isEmpty()) "add" else "edit", "id" to e.id, "text" to t, "cat" to c) }
                Text("固定的记忆，她整理时不会改也不会删。", color = C.dim, fontSize = 13.5.sp)
            } } } }
        if (sure) AlertDialog({ sure = false }, { IconText("撤销") { sure = false; undo() } }, dismissButton = { IconText("取消", C.dim) { sure = false } }, title = { Text("撤销最近一次改动？", fontSize = 19.sp) }, text = { Text(m?.diary?.firstOrNull()?.let { d -> d.title + "\n" + d.items.take(4).joinToString("\n") } ?: "") })
    }
}

// ---------- 文件 ----------
@Composable fun FilesPage(back: () -> Unit, view: (FileInfo) -> Unit, open: (FileInfo) -> Unit, share: (FileInfo) -> Unit) {
    var l by remember { mutableStateOf<List<FileInfo>?>(null) }; var error by remember { mutableStateOf("") }; var menu by remember { mutableStateOf<FileInfo?>(null) }
    LaunchedEffect(Unit) { try { l = Kimi.get("/v1/files").optJSONArray("items").objects().map(::fileOf) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = Kimi.why(e) } }
    Box(Modifier.fillMaxSize().background(C.bg)) { Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Head("她做好的文件", back); val v = l; val now = System.currentTimeMillis()
        if (v == null || v.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (v != null) "还没有文件" else error.ifEmpty { "正在打开…" }, color = C.dim) }
        else LazyColumn(contentPadding = PaddingValues(16.dp, 6.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) { v.groupBy { day((it.at * 1000).toLong(), now) }.forEach { (d, fs) -> item(d) { Text(d, Modifier.padding(4.dp, 8.dp, 0.dp, 0.dp), C.dim, 13.5.sp, fontWeight = FontWeight.SemiBold) }
            items(fs, { it.path }) { f -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { FileView(f.copy(image = false), {}, { if (f.image) view(f) else open(f) }) }; IconButton(Icons.more, "更多", tint = C.dim) { menu = f } } } } }
    }
        menu?.let { f -> Sheet({ menu = null }) { Column(Modifier.padding(20.dp, 2.dp, 20.dp, 20.dp)) { Text(f.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text(f.path, color = C.dim, fontSize = 13.5.sp)
            listOf(Triple(Icons.file, "打开") { if (f.image) view(f) else open(f) }, Triple(Icons.save, "存到手机") { Kimi.act { Kimi.saveToPhone(f) }; Unit }, Triple(Icons.share, "分享") { share(f) }).forEach { (i, t, a) -> Row(Modifier.fillMaxWidth().height(54.dp).press { menu = null; a() }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(i, null, tint = C.violet); Text(t, fontSize = 16.sp) } } } } }
    }
}

/** 看大图：两指缩放，双击放大，往上或往下拖就关掉 */
@Composable fun Viewer(f: FileInfo, share: (FileInfo) -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope(); val z = remember { Animatable(1f) }; var pan by remember { mutableStateOf(Offset.Zero) }; val y = remember { Animatable(0f) }; val (b, ok) = picture(f.path + f.version, 2600) { Kimi.fetch(f) }; val show = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { show.animateTo(1f, soft()) }; BackHandler(onBack = close)
    Box(Modifier.fillMaxSize().zIndex(8f).background(Color.Black.copy(alpha = (1f - abs(y.value) / 900f).coerceIn(0.25f, 1f)))
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scope.launch { pan = Offset.Zero; z.animateTo(if (z.value > 1.2f) 1f else 2.5f, soft()) } }) }
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(false); do { val e = awaitPointerEvent(); val zoom = e.calculateZoom(); val p = e.calculatePan(); val two = e.changes.count { it.pressed } > 1
            if (two || z.value > 1.02f) { val s = (z.value * zoom).coerceIn(1f, 6f); scope.launch { z.snapTo(s) }; val mx = size.width * (s - 1) / 2; val my = size.height * (s - 1) / 2; pan = Offset((pan.x + p.x).coerceIn(-mx, mx), (pan.y + p.y).coerceIn(-my, my)); e.changes.forEach { if (it.positionChanged()) it.consume() } } else if (p.y != 0f) { val t = y.value + p.y; scope.launch { y.snapTo(t) } } } while (e.changes.any { it.pressed })
            if (z.value <= 1.02f && abs(y.value) > 260f) close() else scope.launch { y.animateTo(0f, bouncy()) } } }, Alignment.Center) {
        if (b != null) Image(b, f.name, Modifier.fillMaxSize().graphicsLayer { scaleX = z.value * show.value; scaleY = z.value * show.value; translationX = pan.x; translationY = pan.y + y.value }, contentScale = ContentScale.Fit) else Text(if (ok) "正在打开…" else "打不开这张图", color = Color.White)
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(6.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(Icons.close, "关闭", tint = Color.White, onClick = close); Text(f.name, Modifier.weight(1f), Color.White, 15.sp, maxLines = 1, overflow = TextOverflow.MiddleEllipsis); IconButton(Icons.save, "存到手机", tint = Color.White) { Kimi.act { Kimi.saveToPhone(f) } }; IconButton(Icons.share, "分享", tint = Color.White) { share(f) } }
    }
}
@Composable fun UpdateSheet(u: Update, install: (java.io.File) -> Unit) { var busy by remember { mutableStateOf(false) }; val got = Kimi.downloads["app"]
    Sheet({ Kimi.offer = false }) { Column(Modifier.padding(20.dp, 4.dp, 20.dp, 22.dp)) {
        Text("新版 ${u.name}", fontSize = 21.sp, fontWeight = FontWeight.SemiBold); Text("现在是 ${BuildConfig.VERSION_NAME}，安装包 ${sizeText(u.size)}", Modifier.padding(top = 3.dp), C.dim, 14.5.sp)
        if (u.notes.isNotEmpty()) Column(Modifier.padding(top = 14.dp).weight(1f, false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { u.notes.forEach { Said(it) } }
        Text("第一次更新时，系统会问是否允许基米奈安装应用。", Modifier.padding(top = 14.dp), C.dim, 13.5.sp)
        BigButton(if (got != null) "正在下载 ${(got * 100).toInt()}%" else if (busy) "正在准备…" else "下载并安装", Modifier.padding(top = 14.dp).fillMaxWidth(), true, !busy) { busy = true; Kimi.act({ busy = false }) { install(Kimi.installer()) } }
    } }
}
@Composable fun Toast(modifier: Modifier) { val n = Kimi.notice; var last by remember { mutableStateOf(n) }; if (n != null) last = n
    LaunchedEffect(n) { if (n != null) { delay(if (n.action == null) 3200 else 6000); if (Kimi.notice === n) Kimi.notice = null } }
    androidx.compose.animation.AnimatedVisibility(n != null, modifier.zIndex(9f), androidx.compose.animation.slideInVertically(bouncy()) { it } + androidx.compose.animation.fadeIn(), androidx.compose.animation.fadeOut()) {
        Surface(Modifier.padding(16.dp).widthIn(max = 480.dp), RoundedCornerShape(16.dp), C.text, C.bg, shadowElevation = 6.dp) { Row(Modifier.padding(start = 17.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) { Text(last?.text ?: "", Modifier.weight(1f, false).padding(vertical = 13.dp).padding(end = 11.dp), fontSize = 15.sp); last?.action?.let { a -> Box(Modifier.heightIn(min = 46.dp).press { last?.run?.invoke(); Kimi.notice = null }.padding(horizontal = 11.dp), Alignment.Center) { Text(a, fontSize = 15.sp, fontWeight = FontWeight.Bold) } } } } }
}
