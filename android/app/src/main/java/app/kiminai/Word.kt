package app.kiminai

import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipException
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory

/** 简单看 Word：从 docx 里取出文字、标题、列表和表格，变成和 MD 一样的 Block。图片、公式、图表只留一个记号，不还原版式 */
private const val LIMIT = 40_000_000  // 一个部分解开后最多这么大，防止小文件撑爆内存
class WordError(message: String) : IOException(message)

fun word(f: File): List<Block> {
    val z = try { ZipFile(f) } catch (e: ZipException) {
        val h = ByteArray(4); f.inputStream().use { it.read(h) }
        throw WordError(if (h.contentEquals(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte()))) "这个 Word 文件有密码，或者是旧的 .doc 格式，请用其他应用打开" else "这个 Word 文件坏了，打不开")
    }
    z.use { zip ->
        fun part(p: String): ByteArray? { val e = zip.getEntry(p.removePrefix("/")) ?: return null
            val b = zip.getInputStream(e).use { s -> val o = java.io.ByteArrayOutputStream(); val b = ByteArray(65536); while (true) { val n = s.read(b); if (n < 0) break; o.write(b, 0, n); if (o.size() > LIMIT) throw WordError("这个 Word 文件太大，请用其他应用打开") }; o.toByteArray() }
            return b }
        /** 关系表：编号 → (类型, 目标) */
        fun rels(p: String): Map<String, Pair<String, String>> { val out = HashMap<String, Pair<String, String>>(); val dir = p.substringBeforeLast('/', ""); val name = p.substringAfterLast('/')
            part((if (dir.isEmpty()) "" else "$dir/") + "_rels/$name.rels")?.let { b -> xml(b) { _, n, a -> if (n == "Relationship") out[a["Id"]] = a["Type"].substringAfterLast('/') to a["Target"].let { t -> if (a["TargetMode"] == "External" || t.startsWith("/") || dir.isEmpty()) t else "$dir/$t" } } }; return out }
        try {
            val main = rels("").values.firstOrNull { it.first == "officeDocument" }?.second?.removePrefix("/") ?: "word/document.xml"
            val body = part(main) ?: throw WordError("这不是 Word 文件，或者文件坏了"); val links = rels(main)
            fun side(type: String) = links.values.firstOrNull { it.first == type }?.second?.let(::part)
            val r = Reader(links, side("styles")?.let(::styles).orEmpty(), side("numbering")?.let(::Lists) ?: Lists(null)); parse(body, r)
            val notes = r.notes.toList()
            if (notes.isNotEmpty()) { val text = HashMap<String, String>()
                for (k in listOf("footnote", "endnote")) side(k + "s")?.let { b -> val n = Reader(emptyMap(), emptyMap(), Lists(null), text); parse(b, n) }
                r.out += Block("hr", ""); notes.forEachIndexed { i, k -> r.out += Block("p", "［注${i + 1}］" + (text[k] ?: "")) } }
            return r.out
        } catch (e: org.xml.sax.SAXException) { throw WordError("这个 Word 文件坏了，打不开") } catch (e: ZipException) { throw WordError("这个 Word 文件坏了，打不开") }
    }
}

private operator fun Attributes.get(n: String): String { for (i in 0 until length) if (getLocalName(i) == n || getQName(i) == n) return getValue(i); return "" }
private fun Attributes.on() = this["val"] !in setOf("0", "false", "off", "none")
private fun ns(u: String) = when { "wordprocessingml" in u -> "w"; u.endsWith("/math") -> "m"; u.endsWith("/picture") -> "pic"; u.endsWith(":vml") -> "v"; "markup-compatibility" in u -> "mc"; u.endsWith("/chart") -> "c"; u.endsWith("/diagram") -> "dgm"; else -> "" }
private fun parse(b: ByteArray, h: DefaultHandler) {
    val mark = "<!DOCTYPE".toByteArray()  // 正常的 Word 里没有它；不收，免得有人拿它撑爆内存或读别的文件
    if (b.take(4).any { it == 0.toByte() } || (0..b.size - mark.size).any { i -> b[i] == mark[0] && b[i + 1] == mark[1] && mark.indices.all { b[i + it] == mark[it] } }) throw WordError("这个 Word 文件不正常，没有打开")
    SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().parse(ByteArrayInputStream(b), h)
}
private fun xml(b: ByteArray, start: (String, String, Attributes) -> Unit) = parse(b, object : DefaultHandler() { override fun startElement(u: String, l: String, q: String, a: Attributes) = start(ns(u), l, a) })

// ---------- 样式和编号 ----------
private class Style(val id: String) { var name = ""; var base = ""; var outline = -1; var num = ""; var level = -1 }
private fun styles(b: ByteArray): Map<String, Style> { val out = HashMap<String, Style>(); var s = Style("")
    xml(b) { n, l, a -> if (n == "w") when (l) { "style" -> { s = Style(a["styleId"]); out[s.id] = s }; "name" -> s.name = a["val"].lowercase(); "basedOn" -> s.base = a["val"]
        "outlineLvl" -> s.outline = a["val"].toIntOrNull() ?: -1; "numId" -> s.num = a["val"]; "ilvl" -> s.level = a["val"].toIntOrNull() ?: -1 } }
    return out }
private class Level { var start = 1; var format = "decimal"; var text = ""; var legal = false }
private class Lists(b: ByteArray?) {
    private val shapes = HashMap<String, HashMap<Int, Level>>(); private val nums = HashMap<String, String>(); private val restart = HashMap<String, HashMap<Int, Int>>(); private val now = HashMap<String, IntArray>(); private val seen = HashSet<String>()
    init { if (b != null) { var shape = HashMap<Int, Level>(); var lv = Level(); var num = ""; var over = 0
        xml(b) { n, l, a -> if (n == "w") when (l) { "abstractNum" -> { shape = HashMap(); shapes[a["abstractNumId"]] = shape; num = "" }; "num" -> num = a["numId"]; "abstractNumId" -> nums[num] = a["val"]; "lvlOverride" -> over = a["ilvl"].toIntOrNull() ?: 0
            "startOverride" -> restart.getOrPut(num) { HashMap() }[over] = a["val"].toIntOrNull() ?: 1
            "lvl" -> { lv = Level(); if (num.isEmpty()) shape[a["ilvl"].toIntOrNull() ?: 0] = lv }
            "start" -> lv.start = a["val"].toIntOrNull() ?: 1; "numFmt" -> lv.format = a["val"]; "lvlText" -> lv.text = a["val"]; "isLgl" -> lv.legal = a.on() } } } }
    /** 这一段前面该写什么；空的就是没有编号 */
    fun label(num: String, level: Int): String {
        val id = nums[num] ?: return ""; val s = shapes[id] ?: return ""; val at = level.coerceIn(0, 8); val lv = s[at] ?: return ""
        val c = now.getOrPut(id) { IntArray(9) { -1 } }; if (seen.add(num)) restart[num]?.forEach { (i, v) -> if (i in 0..8) c[i] = v - 1 }
        c[at] = if (c[at] < 0) lv.start else c[at] + 1; for (i in at + 1..8) c[i] = -1
        if (lv.format == "bullet") return "•"; if (lv.format == "none" && '%' !in lv.text) return lv.text.trim()
        return Regex("%([1-9])").replace(lv.text) { m -> val i = m.groupValues[1].toInt() - 1; val o = s[i]; count(if (c[i] < 0) o?.start ?: 1 else c[i], if (lv.legal) "decimal" else o?.format ?: "decimal") }.trim()
    }
}
private fun chinese(n: Int): String { if (n !in 1..9999) return n.toString(); val d = "零一二三四五六七八九"; val u = listOf("", "十", "百", "千"); val s = n.toString(); val o = StringBuilder()
    s.forEachIndexed { i, c -> if (c != '0') o.append(d[c - '0']).append(u[s.length - 1 - i]) else if (o.isNotEmpty() && o.last() != '零') o.append('零') }; return o.toString().trimEnd('零').let { if (it.startsWith("一十")) it.drop(1) else it } }
private fun roman(n: Int): String { if (n !in 1..3999) return n.toString(); var x = n; val o = StringBuilder(); for ((v, s) in listOf(1000 to "m", 900 to "cm", 500 to "d", 400 to "cd", 100 to "c", 90 to "xc", 50 to "l", 40 to "xl", 10 to "x", 9 to "ix", 5 to "v", 4 to "iv", 1 to "i")) while (x >= v) { o.append(s); x -= v }; return o.toString() }
private fun count(n: Int, format: String): String = when (format) {
    "none" -> ""; "lowerLetter", "upperLetter" -> if (n < 1) n.toString() else ('a' + (n - 1) % 26).toString().repeat(((n - 1) / 26 + 1).coerceAtMost(9)).let { if (format[0] == 'u') it.uppercase() else it }
    "lowerRoman" -> roman(n); "upperRoman" -> roman(n).uppercase(); "decimalZero" -> "%02d".format(n)
    "chineseCounting", "chineseCountingThousand", "japaneseCounting", "ideographDigital", "taiwaneseCounting", "taiwaneseCountingThousand" -> chinese(n)
    "ideographTraditional" -> "甲乙丙丁戊己庚辛壬癸".getOrNull(n - 1)?.toString() ?: n.toString(); "ideographZodiac" -> "子丑寅卯辰巳午未申酉戌亥".getOrNull(n - 1)?.toString() ?: n.toString()
    "decimalEnclosedCircle", "decimalEnclosedCircleChinese" -> if (n in 1..20) ('①' + n - 1).toString() else n.toString(); else -> n.toString()
}

// ---------- 正文 ----------
private const val PLAIN = "0123456789+-=()ni"; private const val UP = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ"; private const val DOWN_FROM = "0123456789+-=()aeoxhklmnpst"; private const val DOWN = "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑₒₓₕₖₗₘₙₚₛₜ"
/** 上下标写成小字；没有对应小字的用 ^ 和 _，免得 10² 看成 102 */
fun script(s: String, up: Boolean): String { val t = s.trim().replace('−', '-').replace('–', '-'); if (t.isEmpty()) return s; val from = if (up) PLAIN else DOWN_FROM
    return if (t.all { it in from }) t.map { (if (up) UP else DOWN)[from.indexOf(it)] }.joinToString("") else (if (up) "^" else "_") + if (t.length == 1) t else "($t)" }
/** Word 里的字原样显示，不当成 Markdown */
private fun safe(s: String) = s.replace("\\", "\\\\").replace("`", "\\`").replace("*", "\\*").replace("[", "\\[").replace("~~", "\\~\\~")
private data class Font(val bold: Boolean = false, val italic: Boolean = false, val strike: Boolean = false, val link: String = "")
private class Para { val parts = ArrayList<Pair<Font, StringBuilder>>(); var style = ""; var num = ""; var level = -1; var outline = -1; var look = Font(); var script = ""; var hidden = false; var run = false; var text = false; var link = ""
    fun add(s: String, l: Font = look) { if (hidden || s.isEmpty()) return; val k = l.copy(link = link); if (parts.lastOrNull()?.first == k) parts.last().second.append(s) else parts += k to StringBuilder(s) }
    fun plain() = parts.joinToString("") { it.second }
    fun rich() = parts.joinToString("") { (l, b) -> val s = b.toString(); val mark = when { '*' in s || s.isBlank() -> ""; l.bold -> "**"; l.strike && "~" !in s -> "~~"; l.italic -> "*"; else -> "" }
        if (l.link.isNotEmpty() && s.isNotBlank() && s.none { it in "[]\n" }) "[${s.replace("\\", "")}](${l.link})"
        else s.split("\n").joinToString("\n") { x -> val t = x.trim(); if (mark.isEmpty() || t.isEmpty()) safe(x) else x.takeWhile { it.isWhitespace() } + mark + safe(t) + mark + x.takeLastWhile { it.isWhitespace() } } } }
private class Cell { val blocks = ArrayList<Block>(); var span = 1; var joined = false }
private class Table { val rows = ArrayList<List<Cell>>(); var row = ArrayList<Cell>() }
private val SKIP = setOf("mc:Fallback", "w:moveFrom", "w:del", "w:pPrChange", "w:rPrChange", "w:tblPrChange", "w:trPrChange", "w:tcPrChange", "w:sectPr", "w:instrText", "w:delText")

private class Reader(val rels: Map<String, Pair<String, String>>, val styles: Map<String, Style>, val lists: Lists, val into: HashMap<String, String>? = null) : DefaultHandler() {
    val out = ArrayList<Block>(); val notes = LinkedHashSet<String>()
    private val paras = ArrayDeque<Para>(); private val tables = ArrayDeque<Table>(); private var skip = 0; private var alt = ""; private var note = ""
    private val sink get() = tables.lastOrNull()?.row?.lastOrNull()?.blocks ?: out
    override fun startElement(uri: String, l: String, q: String, a: Attributes) {
        if (skip > 0) { skip++; return }; val k = ns(uri) + ":" + l; val p = paras.lastOrNull()
        if (k in SKIP) { skip = 1; return }
        when (k) {
            "w:p" -> paras.addLast(Para()); "w:tbl" -> tables.addLast(Table()); "w:tr" -> tables.lastOrNull()?.row = ArrayList(); "w:tc" -> tables.lastOrNull()?.row?.add(Cell())
            "w:gridSpan" -> tables.lastOrNull()?.row?.lastOrNull()?.span = (a["val"].toIntOrNull() ?: 1).coerceIn(1, 63); "w:vMerge" -> tables.lastOrNull()?.row?.lastOrNull()?.joined = a["val"] != "restart"
            "w:footnote", "w:endnote" -> { if (a["type"] in setOf("separator", "continuationSeparator", "continuationNotice")) skip = 1 else { note = l + a["id"]; out.clear() } }
        }
        if (l == "docPr") alt = a["descr"].lines().first().trim().take(40)
        if (p == null) return
        when (k) {
            "w:pStyle" -> p.style = a["val"]; "w:numId" -> p.num = a["val"]; "w:ilvl" -> p.level = a["val"].toIntOrNull() ?: -1; "w:outlineLvl" -> p.outline = a["val"].toIntOrNull() ?: -1
            "w:r" -> { p.run = true; p.look = Font(); p.script = ""; p.hidden = false }
            "w:b" -> p.look = p.look.copy(bold = a.on()); "w:i" -> p.look = p.look.copy(italic = a.on()); "w:strike", "w:dstrike" -> if (a.on()) p.look = p.look.copy(strike = true)
            "w:vertAlign" -> p.script = a["val"]; "w:vanish" -> p.hidden = a.on(); "w:t" -> p.text = true
            "w:hyperlink" -> rels[a["id"]]?.second?.takeIf { Regex("https?://[^\\s()]+").matches(it) }?.let { p.link = it }
            "w:tab" -> if (p.run) p.add("\t"); "w:br" -> if (p.run && a["type"].let { it.isEmpty() || it == "textWrapping" }) p.add("\n"); "w:cr" -> p.add("\n"); "w:noBreakHyphen" -> p.add("-")
            "w:sym" -> p.add(when (a["char"].uppercase().takeLast(2)) { "FE", "52", "FD" -> "☑"; "A8", "6F", "A3" -> "☐"; "FC" -> "✓"; "FB" -> "✗"; "E0" -> "→"; else -> "▪" })
            "w:footnoteReference", "w:endnoteReference" -> { val n = l.removeSuffix("Reference") + a["id"]; notes += n; p.add("［注${notes.indexOf(n) + 1}］", Font()) }
            "m:oMath" -> { p.add("［公式］", Font()); skip = 1 }; "c:chart" -> p.add("［图表］", Font()); "dgm:relIds" -> p.add("［图示］", Font())
            "pic:pic" -> { p.add(if (alt.isEmpty()) "［图片］" else "［图片：$alt］", Font()); alt = ""; skip = 1 }; "v:imagedata" -> p.add("［图片］", Font())
        }
    }
    override fun characters(c: CharArray, at: Int, n: Int) { val p = paras.lastOrNull() ?: return; if (skip > 0 || !p.text) return; val s = String(c, at, n); p.add(if (p.script == "superscript") script(s, true) else if (p.script == "subscript") script(s, false) else s) }
    override fun endElement(uri: String, l: String, q: String) {
        if (skip > 0) { skip--; return }
        when (ns(uri) + ":" + l) {
            "w:t" -> paras.lastOrNull()?.text = false; "w:r" -> paras.lastOrNull()?.run = false; "w:hyperlink" -> paras.lastOrNull()?.link = ""
            "w:p" -> paras.removeLastOrNull()?.let(::finish)
            "w:tr" -> tables.lastOrNull()?.let { t -> if (t.row.isNotEmpty()) t.rows += t.row; t.row = ArrayList() }
            "w:tbl" -> tables.removeLastOrNull()?.let(::finish)
            "w:footnote", "w:endnote" -> { into?.put(note, flat(out)); out.clear() }
        }
    }
    private fun <T> up(id: String, get: (Style) -> T?): T? { var s = styles[id]; var n = 0; while (s != null && n++ < 20) { get(s)?.let { return it }; s = styles[s.base] }; return null }
    private fun finish(p: Para) {
        val name = styles[p.style]?.name ?: ""; val outline = if (p.outline >= 0) p.outline else up(p.style) { s -> s.outline.takeIf { it >= 0 } ?: Regex("(?:heading|标题) ?([1-9])").matchEntire(s.name)?.let { it.groupValues[1].toInt() - 1 } } ?: 9
        val head = if (name == "title" || name == "标题") 1 else if (name == "subtitle" || name == "副标题") 3 else if (outline < 9) (outline + 1).coerceAtMost(6) else 0
        val num = p.num.ifEmpty { up(p.style) { s -> s.num.ifEmpty { null } } ?: "" }; val level = if (p.level >= 0) p.level else up(p.style) { s -> s.level.takeIf { it >= 0 } } ?: 0
        val label = if (num.isEmpty() || num == "0") "" else lists.label(num, level)
        val plain = p.plain(); if (plain.isBlank()) return
        sink += when {
            head > 0 -> Block("h", (if (label.isEmpty() || label == "•") "" else if (label.last() in "、，）") label else "$label ") + tidy(safe(plain)), head)
            label.isNotEmpty() -> Block(if (label in KINDS) "$label." else label, tidy(p.rich()), level.coerceIn(0, 4))
            name.startsWith("toc ") -> Block("p", tidy(safe(plain.replace(Regex("\\t *[0-9ivx]+ *$"), ""))))
            "quote" in name -> Block("quote", tidy(p.rich())); else -> Block("p", tidy(p.rich()))
        }
    }
    private fun tidy(s: String) = s.trim('\n', '\t', ' ').replace('\t', '\u2003')
    private fun flat(b: List<Block>) = b.joinToString("\n") { x -> when (x.kind) { "table" -> x.rows.joinToString("\n") { it.joinToString("｜") }; "p", "h", "quote" -> x.text; else -> x.kind + " " + x.text } }
    private fun finish(t: Table) {
        val one = t.rows.singleOrNull()?.singleOrNull(); if (one != null) { sink += one.blocks; return }  // 只有一格的表格多半是用来画框的
        val rows = t.rows.map { r -> r.flatMap { c -> listOf(if (c.joined) "" else flat(c.blocks)) + List(c.span - 1) { "" } } }.filter { r -> r.any { it.isNotBlank() } }; if (rows.isEmpty()) return
        rows.chunked(60).forEach { sink += Block("table", "", rows = it) }  // 太长的分成几张，滑动时不卡
    }
    companion object { val KINDS = setOf("p", "h", "hr", "raw", "code", "quote", "table") }
}
