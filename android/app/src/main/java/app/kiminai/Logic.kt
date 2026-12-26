package app.kiminai

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** 不依赖安卓界面的规则，都有单元测试 */
data class FileInfo(val name: String, val path: String, val size: Long?, val type: String, val image: Boolean, val version: Long, val at: Double)
data class Item(val id: Int, val role: String, val text: String, val steps: List<String>, val files: List<FileInfo>, val at: Double)
data class Approval(val id: String, val title: String, val note: String, val fields: List<Pair<String, String>>, val body: String)
data class Talk(val id: String, val title: String, val last: String, val at: Double)
data class Memo(val id: String, val cat: String, val text: String, val date: String, val pinned: Boolean)
data class Diary(val title: String, val items: List<String>)
data class Memories(val cats: List<String>, val items: List<Memo>, val diary: List<Diary>, val today: List<String>, val undo: Boolean)
data class Last(val at: Long, val text: String, val ok: Boolean)
data class Plan(val id: String, val remind: Boolean, val name: String, val text: String, val rule: String, val once: Boolean, val next: Long, val paused: Boolean, val gone: String, val last: Last?)
data class Auto(val name: String, val rule: String, val state: String, val ok: Boolean)
data class Plans(val items: List<Plan>, val done: List<Plan>, val quota: List<Pair<String, Int>>, val auto: List<Auto>)

data class Update(val code: Int, val name: String, val size: Long, val sha: String, val notes: List<String>)
/** 电脑上有比手机上新的才算 */
fun updateOf(j: JSONObject?, now: Int): Update? = j?.let { Update(it.optInt("code"), it.text("name"), it.optLong("size"), it.text("sha256"), it.optJSONArray("notes").strings()) }?.takeIf { it.code > now && it.size > 0 && Regex("[0-9a-f]{64}").matches(it.sha) }

fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
fun JSONObject.text(k: String): String = if (isNull(k)) "" else optString(k)

fun fileOf(j: JSONObject) = FileInfo(j.text("name"), j.text("path"), if (j.isNull("size")) null else j.getLong("size"), j.text("type"), j.optBoolean("image"), j.optLong("mtime"), j.optDouble("at", 0.0))
fun itemOf(j: JSONObject) = Item(j.getInt("id"), j.text("role"), j.text("text"), j.optJSONArray("steps").strings(), j.optJSONArray("files").objects().map(::fileOf), j.optDouble("at", 0.0))
fun approvalOf(j: JSONObject?) = j?.let { a -> Approval(a.text("id"), a.text("title"), a.text("note"), (a.optJSONArray("fields") ?: JSONArray()).let { f -> (0 until f.length()).map { f.getJSONArray(it).let { p -> p.getString(0) to p.getString(1) } } }, a.text("body")) }
fun memoriesOf(j: JSONObject) = Memories(j.optJSONArray("cats").strings(), j.optJSONArray("items").objects().map { Memo(it.text("id"), it.text("cat"), it.text("text"), it.text("date"), it.optBoolean("pinned")) },
    j.optJSONArray("diary").objects().map { Diary(it.text("title"), it.optJSONArray("items").strings()) }, j.optJSONArray("today").strings(), j.optBoolean("undo"))

fun planOf(j: JSONObject) = Plan(j.text("id"), j.text("kind") == "remind", j.text("name"), j.text("text"), j.text("rule"), j.text("repeat") == "once", j.optLong("next"), j.optBoolean("paused"), j.text("gone"), j.optJSONObject("last")?.let { Last(it.optLong("at"), it.text("text"), it.optBoolean("ok")) })
fun plansOf(j: JSONObject) = Plans(j.optJSONArray("items").objects().map(::planOf), j.optJSONArray("done").objects().map(::planOf), j.optJSONArray("quota").objects().map { it.text("name") to it.optInt("left") }, j.optJSONArray("auto").objects().map { Auto(it.text("name"), it.text("rule"), it.text("state"), it.optBoolean("ok", true)) })
fun dateText(c: Calendar) = "%04d-%02d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
/** 今天 08:00、明天 08:00、周五 08:00、1月15日 08:00 */
fun soon(at: Long, now: Long): String {
    val a = Calendar.getInstance().apply { timeInMillis = at }; val time = "%02d:%02d".format(a.get(Calendar.HOUR_OF_DAY), a.get(Calendar.MINUTE))
    fun off(n: Int) = dateText(Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, n) })
    val d = dateText(a); val word = when { d == off(0) -> "今天"; d == off(1) -> "明天"; d == off(2) -> "后天"; d == off(-1) -> "昨天"; (3..6).any { d == off(it) } -> "周" + "日一二三四五六"[a.get(Calendar.DAY_OF_WEEK) - 1]
        else -> "${a.get(Calendar.MONTH) + 1}月${a.get(Calendar.DAY_OF_MONTH)}日" }
    return "$word $time"
}

/** 服务只发“从 since 开始”的内容，前面的沿用手机上已有的 */
fun merge(old: List<Item>, since: Int, new: List<Item>) = if (since <= 0) new else old.filter { it.id < since } + new

/** 敬礼 1 秒 → 写字 → 30 秒后敲电脑；做完吃一分钟西瓜 → 喝茶 → 15 分钟后睡觉 */
data class Times(val status: String = "", val received: Long = 0, val started: Long = 0, val finished: Long = 0, val since: Long = 0)
fun next(t: Times, status: String, now: Long, lastAt: Long): Times = when {
    status == t.status -> t
    t.status == "" || t.status == "off" -> Times(status, started = if (status == "working") lastAt else 0, finished = if (status == "idle") lastAt else 0, since = if (status == "idle") lastAt else now)
    status == "working" && t.status == "blocked" -> t.copy(status = status, since = now)
    status == "working" -> Times(status, received = now, started = now, since = now)
    status == "idle" -> t.copy(status = status, finished = now, since = now)
    else -> t.copy(status = status, since = now)
}
fun mood(t: Times, now: Long): String = when (t.status) {
    "blocked" -> "received"
    "working" -> if (now - t.received < 1000) "received" else if (now - t.started < 30_000) "working" else "busy"
    "idle" -> if (now - t.finished < 60_000) "done" else if (now - t.since < 900_000) "idle" else "sleeping"
    else -> "sleeping"
}

/** 只允许 Tailscale 里的地址，免得扫到别的配对链接时把消息发到外面 */
fun cleanHost(raw: String, debug: Boolean = false): String? {
    val s = raw.trim().removePrefix("http://").trimEnd('/').lowercase()
    val m = Regex("""([a-z0-9.-]+?)(?::(\d{2,5}))?""").matchEntire(s) ?: return null
    val h = m.groupValues[1]; val port = m.groupValues[2].ifEmpty { "8790" }.toInt(); if (port > 65535) return null
    val n = h.split(".").map { p -> p.toIntOrNull()?.takeIf { it in 0..255 && it.toString() == p } ?: -1 }
    val ok = (n.size == 4 && n[0] == 100 && n[1] in 64..127 && n[2] >= 0 && n[3] >= 0) || h.endsWith(".ts.net") || (debug && h in setOf("10.0.2.2", "127.0.0.1"))
    return if (ok) "$h:$port" else null
}
fun day(at: Long, now: Long): String {
    fun start(t: Long, back: Int) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0); add(Calendar.DAY_OF_YEAR, -back) }.timeInMillis
    return if (at >= start(now, 0)) "今天" else if (at >= start(now, 1)) "昨天" else "更早"
}
fun greeting(hour: Int) = when (hour) { in 5..10 -> "早上好"; in 11..12 -> "中午好"; in 13..17 -> "下午好"; in 18..22 -> "晚上好"; else -> "夜深了" }
fun sizeText(n: Long?): String = when { n == null -> "文件已不在"; n < 1024 -> "$n B"; n < 1024 * 1024 -> "${n / 1024} KB"; else -> "%.1f MB".format(n / 1048576.0) }
fun flat(s: String) = s.filterNot { it.isWhitespace() }

/** 常见的 Markdown：段落、标题、多层列表、勾选、引用、代码、表格、分隔线。kind 是 p、h、quote、code、table、hr，或者列表前面的符号 */
data class Block(val kind: String, val text: String, val level: Int = 0, val rows: List<List<String>> = emptyList())
private val HEAD = Regex("^(#{1,6}) +(.+?)(?: +#+)?$"); private val DOT = Regex("^[-*+•] +(.+)$"); private val NUM = Regex("^(\\d+)[.、)] *(.+)$"); private val TICK = Regex("^\\[([ xX])] +(.+)$"); private val LINE = Regex("^([-*_])( *\\1){2,}$"); private val RULE = Regex("^[|:\\- ]*-[|:\\- ]*$")
fun cells(l: String) = l.trim().removePrefix("|").replace("\\|", "\u0001").removeSuffix("|").split("|").map { it.trim().replace("\u0001", "|").replace(Regex("<br */?>"), "\n") }
/** cards：聊天里把“选项、清单、图表、资料卡”代码块认成卡片；看文件时不认 */
fun blocks(src: String, cards: Boolean = false): List<Block> {
    var info = ""; fun fenced(code: String) = (if (cards) card(info, code) else null) ?: Block("code", code.trimEnd())
    val out = mutableListOf<Block>(); val para = StringBuilder(); val code = StringBuilder(); var fence = ""; val depth = ArrayDeque<Int>(); var near = false  // near：上一行是列表，缩进的下一行接着它
    var lines = src.removePrefix("\uFEFF").lines()
    if (lines.first().trim() == "---") { val e = lines.drop(1).take(40).indexOfFirst { it.trim() == "---" }; if (e > 0 && lines.subList(1, e + 1).all { it.isBlank() || ":" in it || it.trim().startsWith("-") }) lines = lines.drop(e + 2) }  // 开头的属性
    fun flush() { if (para.isNotBlank()) out += Block("p", para.toString().trim()); para.clear() }
    fun list(kind: String, text: String, indent: Int) { flush(); while (depth.isNotEmpty() && depth.last() > indent) depth.removeLast(); if (depth.isEmpty() || depth.last() < indent) depth.addLast(indent); out += Block(kind, text, (depth.size - 1).coerceAtMost(4)); near = true }
    for ((k, l) in lines.withIndex()) {
        val t = l.trim(); val indent = l.replace("\t", "    ").let { x -> x.length - x.trimStart().length }
        if (fence.isNotEmpty()) { if (t.startsWith(fence)) { out += fenced(code.toString()); code.clear(); fence = "" } else code.append(l).append('\n'); continue }
        if (t.startsWith("```") || t.startsWith("~~~")) { flush(); near = false; fence = t.take(3); info = t.trim('`', '~', ' '); continue }
        val h = HEAD.find(t); val b = DOT.find(t); val n = NUM.find(t); val last = out.lastOrNull()
        when {
            t.isEmpty() -> { flush(); near = false }
            h != null -> { flush(); depth.clear(); near = false; out += Block("h", h.groupValues[2], h.groupValues[1].length) }
            LINE.matches(t) -> { flush(); depth.clear(); near = false; out += Block("hr", "") }
            b != null -> { val c = TICK.find(b.groupValues[1]); if (c == null) list("•", b.groupValues[1], indent) else list(if (c.groupValues[1] == " ") "☐" else "☑", c.groupValues[2], indent) }
            n != null -> list(n.groupValues[1] + ".", n.groupValues[2], indent)
            t.startsWith(">") -> { flush(); near = false; val q = t.trimStart('>', ' '); if (last?.kind == "quote" && lines.getOrNull(k - 1)?.trim()?.startsWith(">") == true) out[out.lastIndex] = last.copy(text = last.text + "\n" + q) else out += Block("quote", q) }
            t.startsWith("|") -> { flush(); near = false; val go = last?.kind == "table" && lines.getOrNull(k - 1)?.trim()?.startsWith("|") == true
                if (!RULE.matches(t)) { if (go) out[out.lastIndex] = last!!.copy(rows = last.rows + listOf(cells(t))) else out += Block("table", "", rows = listOf(cells(t))) } }
            near && indent > 0 && last != null -> out[out.lastIndex] = last.copy(text = last.text + "\n" + t)
            else -> { near = false; if (indent == 0) depth.clear(); if (para.isNotEmpty()) para.append('\n'); para.append(t) }
        }
    }
    if (fence.isNotEmpty() && code.isNotBlank()) out += fenced(code.toString()); flush(); return out
}

// ---------- 卡片 ----------
val CARDS = setOf("选项", "清单", "图表", "资料卡")
private val INFO = Regex("^(选项|清单|图表|资料卡)(?:[\\s:：]+(.*))?$"); private val LEAD = Regex("^(?:[-*+•]|\\d+[.、)])\\s+"); private val NUMBER = Regex("[-−]?\\d[\\d,]*(?:\\.\\d+)?")
private fun plain(s: String) = s.replace("**", "").replace("`", "").trim()
private fun halves(l: String): Pair<String, String> { val t = l.trim().trim('|', '｜').trim(); val i = t.indexOfAny(charArrayOf('|', '｜')); return if (i < 0) t to "" else t.take(i).trim() to t.drop(i + 1).trim() }
/** 写得不对就返回 null，照普通代码块显示。rows：选项 [字, 说明]；清单 [字, 说明, x]；图表 [名字, 显示的数, 数]；资料卡 [标题, 按钮, 名字, 内容, …] */
fun card(info: String, src: String): Block? {
    val m = INFO.find(info) ?: return null; val kind = m.groupValues[1]; val title = plain(m.groupValues[2]); val lines = src.lines().map { it.trim() }.filter { it.isNotEmpty() }
    return when (kind) {
        "选项" -> { val r = lines.map { halves(it.replace(LEAD, "")).let { (a, b) -> listOf(plain(a), plain(b)) } }.distinctBy { it[0] }; if (r.size !in 1..8 || r.any { it[0].isEmpty() || it[0].length > 200 }) null else Block(kind, title, rows = r) }
        "清单" -> { val r = lines.map { l -> val t = l.replace(LEAD, ""); val c = TICK.find(t); val (a, b) = halves(c?.groupValues?.get(2) ?: t); listOf(plain(a), plain(b), if (c != null && c.groupValues[1] != " ") "x" else "") }; if (r.size !in 1..40 || r.any { it[0].isEmpty() }) null else Block(kind, title, rows = r) }
        "图表" -> { val (name, unit) = halves(title); val pairs = lines.filterNot { RULE.matches(it) }.map { halves(it.replace(LEAD, "")) }.let { l -> if (l.firstOrNull()?.second?.any(Char::isDigit) == false) l.drop(1) else l }  // 第一行可能是表头
            val r = pairs.map { (a, b) -> val v = plain(b).removePrefix("约").trim(); val n = NUMBER.findAll(v).toList().singleOrNull() ?: return null; Triple(plain(a), v.replaceRange(n.range, "").trim(), n.value) }
            if (r.size !in 2..31 || r.any { it.first.isEmpty() } || r.map { it.second }.distinct().size != 1) return null  // 单位不一样，不能画在一起
            val nums = r.map { it.third.replace(",", "").replace('−', '-').toDoubleOrNull() ?: return null }; if (nums.any { it < 0 } || nums.all { it == 0.0 }) return null
            val u = r[0].second.ifEmpty { unit }; val gap = if (u.firstOrNull()?.isLetter() == true) " " else ""; Block(kind, name, rows = r.mapIndexed { i, x -> listOf(x.first, x.third + gap + u, nums[i].toString()) }) }
        else -> { val out = mutableListOf<MutableList<String>>()
            for (l in lines) if (l.startsWith("#")) out += mutableListOf(plain(l.trimStart('#', ' ')), "") else { val c = out.lastOrNull() ?: return null
                if (l.startsWith(">")) c[1] = plain(l.trimStart('>', ' ')) else { val t = l.replace(LEAD, ""); val (a, b) = halves(t); val i = t.indexOf('：'); if (b.isNotEmpty()) { c += plain(a); c += b } else if (i in 1..8) { c += plain(t.take(i)); c += t.drop(i + 1).trim() } else { c += ""; c += a } } }
            if (out.size !in 1..10 || out.any { it[0].isEmpty() || it.size < 4 }) null else Block(kind, title, rows = out) }
    }
}
/** App 里能看的文件和各自的大小上限；别的交给其他应用 */
fun reads(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) { "md", "markdown" -> "md"; "txt" -> "txt"; "pdf" -> "pdf"; "docx" -> "docx"; else -> null }
fun readMax(kind: String) = when (kind) { "pdf" -> 200_000_000L; "docx" -> 50_000_000L; else -> 2_000_000L }
/** 先按 UTF-8 读，不对再按中文 Windows 的编码 */
fun decodeText(b: ByteArray): String = try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString() } catch (_: java.nio.charset.CharacterCodingException) { String(b, java.nio.charset.Charset.forName("GB18030")) }
/** 一格大概多宽，按字数估：汉字算 1，其他算 0.56 */
fun wide(s: String) = s.lines().maxOf { l -> l.replace(Regex("\\*\\*|`"), "").sumOf { if (it.code > 0x2E7F) 1.0 else 0.56 } }
