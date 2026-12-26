package app.kiminai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogicTest {
    @Test fun faces() {
        val t0 = 1_000_000_000L; var t = next(Times(), "idle", t0, t0 - 3_600_000); assertEquals("sleeping", mood(t, t0))
        t = next(t, "working", t0, 0); assertEquals("received", mood(t, t0 + 900)); assertEquals("working", mood(t, t0 + 1100)); assertEquals("busy", mood(t, t0 + 30_000))
        t = next(t, "blocked", t0 + 40_000, 0); assertEquals("received", mood(t, t0 + 41_000)); t = next(t, "working", t0 + 50_000, 0); assertEquals("busy", mood(t, t0 + 50_100))
        t = next(t, "idle", t0 + 60_000, 0); assertEquals("done", mood(t, t0 + 119_000)); assertEquals("idle", mood(t, t0 + 121_000)); assertEquals("sleeping", mood(t, t0 + 960_001)); assertEquals("sleeping", mood(next(t, "off", t0, 0), t0))
    }
    @Test fun hosts() {
        assertEquals("100.101.102.103:8790", cleanHost(" http://100.101.102.103:8790/ ")); assertEquals("100.64.0.1:8790", cleanHost("100.64.0.1")); assertEquals("my-mac.tail1.ts.net:8790", cleanHost("my-mac.tail1.ts.net"))
        for (h in listOf("example.com", "100.128.0.1", "192.168.1.2", "8.8.8.8", "100.101.102.103@evil.com", "100.101.102.103.evil.com", "100.101.102.103/x", "evil.com/.ts.net", "10.0.2.2", "", "100.64.0.1:99999")) assertNull(h, cleanHost(h))
        assertEquals("10.0.2.2:8791", cleanHost("10.0.2.2:8791", true))
    }
    @Test fun merging() {
        fun i(id: Int, t: String = "") = Item(id, "her", t, emptyList(), emptyList(), 0.0)
        assertEquals(listOf(0, 10, 20), merge(listOf(i(0), i(10), i(15)), 10, listOf(i(10), i(20))).map { it.id }); assertEquals(listOf(5), merge(listOf(i(0)), 0, listOf(i(5))).map { it.id })
    }
    @Test fun markdown() {
        assertEquals(listOf(Block("h", "标题", 1), Block("p", "一\n二"), Block("•", "甲"), Block("1.", "乙"), Block("code", "x = 1"), Block("table", "", rows = listOf(listOf("a", "b"), listOf("c", "d")))), blocks("# 标题\n一\n二\n- 甲\n1. 乙\n```py\nx = 1\n```\n| a | b |\n|---|---|\n| c | d |"))
    }
    @Test fun approvals() { val a = approvalOf(JSONObject("""{"id":"1","title":"要点“发送”吗？","note":"","fields":[["收件人","甲"]],"body":""}"""))!!; assertEquals("收件人" to "甲", a.fields[0]); assertNull(approvalOf(null)) }
    @Test fun times() {
        fun at(s: String) = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").parse(s)!!.time
        val now = at("2026-12-25 10:00")
        assertEquals(listOf("今天 08:00", "明天 08:00", "后天 08:00", "昨天 23:30", "周一 09:05", "1月15日 08:00"), listOf("2026-12-25 08:00", "2026-12-26 08:00", "2026-12-27 08:00", "2026-12-24 23:30", "2026-12-28 09:05", "2027-01-15 08:00").map { soon(at(it), now) })
    }
    @Test fun plans() { val p = planOf(JSONObject("""{"id":"a","kind":"do","name":"周报","text":"x","rule":"每月 15 日 08:00","next":5,"paused":false,"last":{"at":3,"text":"好","ok":true},"gone":null}""")); assertEquals(false, p.once); assertEquals("好", p.last!!.text); assertEquals("", p.gone); assertEquals(true, planOf(JSONObject("""{"repeat":"once"}""")).once) }
    @Test fun autos() { val p = plansOf(JSONObject("""{"items":[],"auto":[{"name":"整理长期记忆","rule":"每天最多一次","state":"今天整理过了","ok":true}]}""")); assertEquals("今天整理过了", p.auto[0].state); assertEquals(0, plansOf(JSONObject("{}")).auto.size) }
    @Test fun files() {
        assertEquals(listOf(Block("•", "甲\n接着写", 0), Block("•", "乙", 1), Block("1.", "丙", 2), Block("•", "丁", 0), Block("☑", "做完", 0), Block("☐", "没做", 0)), blocks("- 甲\n  接着写\n  - 乙\n    1. 丙\n- 丁\n- [x] 做完\n- [ ] 没做"))
        assertEquals(listOf(Block("quote", "一\n二"), Block("p", "三"), Block("hr", ""), Block("h", "小标题", 3)), blocks("> 一\n> 二\n\n三\n\n---\n### 小标题 ###"))
        assertEquals(listOf(Block("h", "正文", 1)), blocks("---\ntitle: x\ndate: 1\n---\n# 正文")); assertEquals(listOf("a|b", "", "c\nd"), cells("| a\\|b | | c<br>d |")); assertEquals(emptyList<Block>(), blocks(""))
        assertEquals(listOf(Block("code", "# 不是标题\n| 不是表格")), blocks("```\n# 不是标题\n| 不是表格")); assertEquals("中文", decodeText("中文".toByteArray(java.nio.charset.Charset.forName("GB18030")))); assertEquals(listOf("md", "txt", "docx", "pdf", null, null), listOf("a.MD", "b.txt", "c.docx", "d.PDF", "e.doc", "f").map(::reads))
    }
    @Test fun cards() {
        fun one(s: String) = blocks(s, true).single()
        val o = one("```选项\n- 周二 10:00 | 都有空\n2. **周三**｜接在课后\n3.5 小时\n```"); assertEquals("选项", o.kind); assertEquals(listOf(listOf("周二 10:00", "都有空"), listOf("周三", "接在课后"), listOf("3.5 小时", "")), o.rows)
        val l = one("```清单 这周要做的\n- [ ] 交作业 | 今天\n- [x] 回信\n买菜\n```"); assertEquals("这周要做的", l.text); assertEquals(listOf("", "x", ""), l.rows.map { it[2] }); assertEquals("今天", l.rows[0][1])
        val c = one("```图表 玩的时间 | 小时\n星期 | 时间\n一 | 1.5\n二 | 1,200\n```"); assertEquals("玩的时间", c.text); assertEquals(listOf("二", "1,200 小时", "1200.0"), c.rows[1]); assertEquals("50%", one("```图表 占用 | %\n甲 | 50\n乙 | 7\n```").rows[0][1])
        val d = one("```资料卡\n# 论文甲\n年份 | 2025\n讲什么：机器人\n> 下载这篇\n# 论文乙\n很短\n```"); assertEquals(listOf("论文甲", "下载这篇", "年份", "2025", "讲什么", "机器人"), d.rows[0]); assertEquals(listOf("论文乙", "", "", "很短"), d.rows[1])
        // 写得不对、别的代码、看文件时：照普通代码块显示，不丢字
        for (s in listOf("```选项\n```x", "```图表 a\n一 | 没有\n二 | 3\n```", "```图表 a\n一 | 3 万\n二 | 3000\n```", "```图表 a\n一 | 3-5\n二 | 3\n```", "```图表 a\n一 | -1\n二 | 3\n```", "```资料卡\n年份 | 1\n```", "```kotlin\n选项\n```")) assertEquals(s, "code", one(s).kind)
        assertEquals("code", blocks("```选项\n甲\n```").single().kind); assertEquals(listOf("p", "选项", "p"), blocks("前\n```选项\n甲\n乙\n```\n后", true).map { it.kind }); assertEquals("选项", one("```选项\n甲\n乙").kind)
    }
    @Test fun updates() { val h = "a".repeat(64); fun j(c: Int, s: String = h) = JSONObject("""{"code":$c,"name":"1.6","size":9,"sha256":"$s","notes":["甲"]}""")
        assertEquals(Update(7, "1.6", 9, h, listOf("甲")), updateOf(j(7), 6)); assertNull(updateOf(j(6), 6)); assertNull(updateOf(j(5), 6)); assertNull(updateOf(j(7, "x"), 6)); assertNull(updateOf(null, 6)); assertNull(updateOf(JSONObject(), 6)) }
    @Test fun sizes() { assertEquals("3 KB", sizeText(3500)); assertEquals("1.5 MB", sizeText(1_572_864)); assertEquals("文件已不在", sizeText(null)) }
}
