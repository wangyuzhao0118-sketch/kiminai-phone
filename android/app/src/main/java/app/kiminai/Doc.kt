package app.kiminai

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI

// ---------- 排版：聊天和文件共用 ----------
private val INLINE = Regex("""\\[\\`*_{}\[\]()#+\-.!|>~]|`([^`]+)`|\*\*(.+?)\*\*|~~(.+?)~~|!\[([^\]]*)]\([^)]*\)|\[([^\]]+)]\(([^)\s]+)[^)]*\)|<?(https?://[^\s，。；、）)>"'|]+)>?|(?<![\w*])\*([^*\s](?:[^*\n]*[^*\s])?)\*(?![\w*])""")
@Composable fun rich(s: String): AnnotatedString { val c = C; return remember(s, c) { buildAnnotatedString {
    fun link(t: String, u: String) = withLink(LinkAnnotation.Url(u, TextLinkStyles(SpanStyle(color = c.violet, textDecoration = TextDecoration.Underline)))) { append(t) }
    fun put(s: String) { var i = 0
        INLINE.findAll(s).forEach { m -> append(s.substring(i, m.range.first)); i = m.range.last + 1; val g = m.groupValues
            when {
                m.value[0] == '\\' -> append(m.value.drop(1))
                g[1].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = c.card)) { append(g[1]) }
                g[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { put(g[2]) }
                g[3].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { put(g[3]) }
                m.value.startsWith("![") -> append("［图片${if (g[4].isEmpty()) "" else "：" + g[4]}］")
                g[5].isNotEmpty() -> if (!g[6].startsWith("http")) put(g[5]) else { val h = try { URI(g[6]).host } catch (_: Exception) { null } ?: g[6]; link(if (h in g[5]) g[5] else "${g[5]}（$h）", g[6]) }  // 写出真正的网站
                g[7].isNotEmpty() -> link(g[7], g[7])
                else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { put(g[8]) }
            } }
        append(s.substring(i)) }
    put(s)
} } }
@Composable fun Said(text: String, r: Reply? = null) = SelectionContainer { Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { remember(text) { blocks(text, r != null) }.forEach { if (r != null && it.kind in CARDS) Box(Modifier.padding(vertical = 4.dp)) { CardView(it, r) } else Piece(it, false) } } }
/** big：看文件时标题分大小；聊天里都一样大 */
@Composable private fun Piece(b: Block, big: Boolean) = when (b.kind) {
    "p" -> Text(rich(b.text), fontSize = 16.sp, lineHeight = 25.sp)
    "h" -> { val s = if (!big) 17 else when (b.level) { 1 -> 24; 2 -> 20; 3 -> 18; else -> 16 }; Text(rich(b.text), Modifier.padding(top = if (!big) 4.dp else if (b.level < 3) 14.dp else 8.dp), fontSize = s.sp, lineHeight = (s * 1.42f).sp, fontWeight = FontWeight.SemiBold) }
    "code" -> Surface(Modifier.fillMaxWidth(), RoundedCornerShape(12.dp), C.card) { Text(b.text, Modifier.horizontalScroll(rememberScrollState()).padding(12.dp), fontFamily = FontFamily.Monospace, fontSize = 13.5.sp, lineHeight = 20.sp) }
    "quote" -> Row(Modifier.height(IntrinsicSize.Min)) { Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(C.line)); Text(rich(b.text), Modifier.padding(start = 12.dp), C.dim, 15.5.sp, lineHeight = 24.sp) }
    "hr" -> HorizontalDivider(Modifier.padding(vertical = 6.dp), color = C.line)
    "table" -> Grid(b.rows)
    else -> Row(Modifier.padding(start = (b.level * 18).dp)) { Text(b.kind, Modifier.widthIn(min = if (b.kind.length == 1) 18.dp else 26.dp).padding(end = 4.dp), C.dim, 16.sp, lineHeight = 25.sp); Text(rich(b.text), fontSize = 16.sp, lineHeight = 25.sp) }
}
/** 表格：放得下就铺满，放不下就左右滑 */
@Composable private fun Grid(rows: List<List<String>>) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val n = rows.maxOf { it.size }; val want = remember(rows) { (0 until n).map { i -> (rows.maxOf { wide(it.getOrElse(i) { "" }) } * 14.8 + 24).coerceIn(52.0, 210.0) } }; val k = (maxWidth.value / want.sum()).coerceAtLeast(1.0)
    Column(Modifier.horizontalScroll(rememberScrollState()).clip(RoundedCornerShape(12.dp)).border(1.dp, C.line, RoundedCornerShape(12.dp))) { rows.forEachIndexed { r, row ->
        if (r > 0) Box(Modifier.width((want.sum() * k).dp).height(1.dp).background(C.line))
        Row(if (r == 0 && rows.size > 1) Modifier.background(C.card) else Modifier) { want.forEachIndexed { i, w -> Text(rich(row.getOrElse(i) { "" }), Modifier.width((w * k).dp).padding(10.dp, 8.dp), fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = if (r == 0 && rows.size > 1) FontWeight.SemiBold else null) } }
    } }
}

// ---------- 看文件 ----------
/** kind 见 reads()；id 用来记住看到哪 */
class Doc(val name: String, val kind: String, val file: FileInfo?, val id: String, val load: suspend () -> File)
@Composable fun DocPage(d: Doc, share: (FileInfo) -> Unit, other: (FileInfo) -> Unit, close: () -> Unit) {
    var l by remember { mutableStateOf<List<Block>?>(null) }; var book by remember { mutableStateOf<Book?>(null) }; var error by remember { mutableStateOf("") }; BackHandler(onBack = close)
    LaunchedEffect(d) { try { val f = d.load()
        if (d.kind == "pdf") book = Book.open(f) else l = withContext(Dispatchers.IO) { if (d.kind == "docx") word(f) else { val t = decodeText(f.readBytes()); if (d.kind == "txt") t.removePrefix("\uFEFF").lines().chunked(40).map { Block("raw", it.joinToString("\n")) } else blocks(t) } }
    } catch (e: CancellationException) { throw e } catch (e: WordError) { error = e.message!! } catch (e: Exception) { error = if (d.file == null && e !is ApiError) "打不开这个文件" else Kimi.why(e) } }
    DisposableEffect(d) { onDispose { book?.close() } }
    Column(Modifier.fillMaxSize().background(C.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Head(d.name, close) { d.file?.let { f -> IconButton(Icons.open, "用其他应用打开", tint = C.dim) { other(f) }; IconButton(Icons.save, "存到手机", tint = C.dim) { Kimi.act { Kimi.saveToPhone(f) } }; IconButton(Icons.share, "分享", tint = C.dim) { share(f) } } }
        val v = l; val b = book; val got = d.file?.let { Kimi.downloads[it.path] }
        if (b != null) PdfView(b, d.id)
        else if (v.isNullOrEmpty()) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) { Text(if (v != null) (if (d.kind == "docx") "里面没有文字" else "这个文件是空的") else error.ifEmpty { if (got != null) "正在下载 ${(got * 100).toInt()}%" else "正在打开…" }, color = C.dim, textAlign = TextAlign.Center) }
        else SelectionContainer { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp, 4.dp, 18.dp, 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (d.kind == "docx") item(contentType = "note") { DisableSelection { Text("只显示文字和表格，图片、公式和版式看原文件", color = C.dim, fontSize = 13.5.sp) } }
            items(v, contentType = { it.kind }) { if (it.kind == "raw") Text(it.text, fontSize = 15.5.sp, lineHeight = 24.sp) else Piece(it, true) } } }
    }
}
