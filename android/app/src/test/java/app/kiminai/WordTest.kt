package app.kiminai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class WordTest {
    private val ns = """xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math" xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture" xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing""""
    private val t = "http://schemas.openxmlformats.org/officeDocument/2006/relationships/"
    private fun zip(vararg parts: Pair<String, String>) = File.createTempFile("word", ".docx").apply { deleteOnExit(); ZipOutputStream(outputStream()).use { z -> parts.forEach { (n, s) -> z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray()); z.closeEntry() } } }
    private fun doc(body: String, vararg more: Pair<String, String>) = zip("_rels/.rels" to """<Relationships xmlns="x"><Relationship Id="a" Type="${t}officeDocument" Target="word/document.xml"/></Relationships>""",
        "word/_rels/document.xml.rels" to """<Relationships xmlns="x"><Relationship Id="s" Type="${t}styles" Target="styles.xml"/><Relationship Id="n" Type="${t}numbering" Target="/word/numbering.xml"/><Relationship Id="f" Type="${t}footnotes" Target="footnotes.xml"/><Relationship Id="h" Type="${t}hyperlink" Target="https://example.com/a" TargetMode="External"/><Relationship Id="j" Type="${t}hyperlink" Target="javascript:x" TargetMode="External"/></Relationships>""",
        "word/document.xml" to "<w:document $ns><w:body>$body<w:sectPr/></w:body></w:document>", *more)
    private fun p(text: String, pr: String = "") = "<w:p><w:pPr>$pr</w:pPr>${r(text)}</w:p>"
    private fun r(text: String, pr: String = "") = "<w:r><w:rPr>$pr</w:rPr><w:t xml:space=\"preserve\">$text</w:t></w:r>"
    private fun num(id: Int, l: Int) = "<w:numPr><w:ilvl w:val=\"$l\"/><w:numId w:val=\"$id\"/></w:numPr>"
    private fun why(f: File) = try { word(f); "" } catch (e: WordError) { e.message!! }

    @Test fun text() {
        assertEquals(listOf(Block("p", "你好 **重点**普通*斜*~~删~~"), Block("p", "第一行\n第二行\u2003后面"), Block("p", "10⁻³ 和 CO₂ 和 x^(ab)"), Block("p", "\\*不是斜体\\* \\[a](b) \\`c\\`")), word(doc(
            "<w:p>${r("你好 ")}${r("重", "<w:b/>")}${r("点", "<w:b w:val=\"1\"/>")}${r("普通", "<w:b w:val=\"0\"/>")}${r("斜", "<w:i/>")}${r("删", "<w:strike/>")}${r("看不见", "<w:vanish/>")}<w:del>${r("删掉的")}</w:del><w:moveFrom>${r("挪走的")}</w:moveFrom></w:p>" +
            "<w:p/><w:p><w:pPr><w:tabs><w:tab w:val=\"left\" w:pos=\"1\"/></w:tabs></w:pPr>${r("第一行")}<w:r><w:br/></w:r>${r("第二行")}<w:r><w:tab/><w:br w:type=\"page\"/></w:r>${r("后面")}</w:p>" +
            "<w:p>${r("10")}${r("-3", "<w:vertAlign w:val=\"superscript\"/>")}${r(" 和 CO")}${r("2", "<w:vertAlign w:val=\"subscript\"/>")}${r(" 和 x")}${r("ab", "<w:vertAlign w:val=\"superscript\"/>")}</w:p>" + p("*不是斜体* [a](b) `c`"))))
    }
    @Test fun headings() {
        val styles = "<w:styles $ns><w:style w:styleId=\"1\"><w:name w:val=\"heading 1\"/><w:pPr><w:numPr><w:numId w:val=\"1\"/></w:numPr><w:outlineLvl w:val=\"0\"/></w:pPr></w:style><w:style w:styleId=\"2\"><w:name w:val=\"heading 2\"/><w:pPr><w:numPr><w:ilvl w:val=\"1\"/><w:numId w:val=\"1\"/></w:numPr><w:outlineLvl w:val=\"1\"/></w:pPr></w:style><w:style w:styleId=\"我的\"><w:name w:val=\"我的标题\"/><w:basedOn w:val=\"2\"/></w:style><w:style w:styleId=\"t\"><w:name w:val=\"Title\"/></w:style><w:style w:styleId=\"c\"><w:name w:val=\"toc 1\"/></w:style><w:style w:styleId=\"环\"><w:name w:val=\"x\"/><w:basedOn w:val=\"环\"/></w:style></w:styles>"
        val nums = "<w:numbering $ns><w:abstractNum w:abstractNumId=\"0\"><w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"chineseCounting\"/><w:lvlText w:val=\"第%1章\"/></w:lvl><w:lvl w:ilvl=\"1\"><w:start w:val=\"1\"/><w:numFmt w:val=\"decimal\"/><w:lvlText w:val=\"%1.%2\"/><w:isLgl/></w:lvl></w:abstractNum><w:abstractNum w:abstractNumId=\"5\"><w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"lowerLetter\"/><w:lvlText w:val=\"%1)\"/></w:lvl><w:lvl w:ilvl=\"1\"><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"\uF0B7\"/></w:lvl></w:abstractNum><w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num><w:num w:numId=\"2\"><w:abstractNumId w:val=\"5\"/></w:num><w:num w:numId=\"3\"><w:abstractNumId w:val=\"5\"/><w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"1\"/></w:lvlOverride></w:num></w:numbering>"
        fun s(id: String) = "<w:pStyle w:val=\"$id\"/>"
        val out = word(doc(p("书名", s("t")) + "<w:p><w:pPr>${s("c")}</w:pPr>${r("引言")}<w:r><w:tab/></w:r>${r("12")}</w:p>" + p("引言", s("1")) + p("背景", s("2")) + p("方法", s("我的")) + p("结果", s("1")) + p("数据", s("2")) + p("没编号", s("1") + num(0, 0)) + p("甲", num(2, 0)) + p("子", num(2, 1)) + p("乙", num(2, 0)) + p("重来", num(3, 0)) + p("怪", s("环")) + p("坏编号", num(99, 0)), "word/styles.xml" to styles, "word/numbering.xml" to nums))
        assertEquals(listOf(Block("h", "书名", 1), Block("p", "引言"), Block("h", "第一章 引言", 1), Block("h", "1.1 背景", 2), Block("h", "1.2 方法", 2), Block("h", "第二章 结果", 1), Block("h", "2.1 数据", 2), Block("h", "没编号", 1), Block("a)", "甲"), Block("•", "子", 1), Block("b)", "乙"), Block("a)", "重来"), Block("p", "怪"), Block("p", "坏编号")), out)
    }
    @Test fun tables() {
        fun c(t: String, pr: String = "") = "<w:tc><w:tcPr>$pr</w:tcPr>${p(t)}</w:tc>"
        val inner = "<w:tbl><w:tr>${c("内1")}${c("内2")}</w:tr></w:tbl>"
        assertEquals(listOf(Block("table", "", rows = listOf(listOf("姓名", "成绩", ""), listOf("甲", "90", "内1｜内2"), listOf("", "91", "好\n很好")))), word(doc("<w:tbl><w:tr>${c("姓名")}${c("成绩", "<w:gridSpan w:val=\"2\"/>")}</w:tr><w:tr>${c("甲", "<w:vMerge w:val=\"restart\"/>")}${c("90")}<w:tc>$inner<w:p/></w:tc></w:tr><w:tr>${c("多余", "<w:vMerge/>")}${c("91")}<w:tc>${p("好")}${p("很好")}</w:tc></w:tr></w:tbl>")))
        assertEquals(listOf(Block("p", "框里的字")), word(doc("<w:tbl><w:tr>${c("框里的字")}</w:tr></w:tbl>")))
        assertEquals(listOf(60, 60, 5), word(doc("<w:tbl>" + "<w:tr>${c("a")}${c("b")}</w:tr>".repeat(125) + "</w:tbl>")).map { it.rows.size })
    }
    @Test fun marks() {
        val pic = "<w:r><w:drawing><wp:docPr id=\"1\" descr=\"一只猫\"/><a:graphic><pic:pic><pic:nvPicPr/></pic:pic></a:graphic></w:drawing></w:r>"
        val box = "<w:r><mc:AlternateContent><mc:Choice><w:txbxContent>${p("文本框")}</w:txbxContent></mc:Choice><mc:Fallback><w:txbxContent>${p("文本框")}</w:txbxContent></mc:Fallback></mc:AlternateContent></w:r>"
        val notes = "<w:footnotes $ns><w:footnote w:type=\"separator\" w:id=\"-1\">${p("线")}</w:footnote><w:footnote w:id=\"2\">${p("出处")}</w:footnote></w:footnotes>"
        assertEquals(listOf(Block("p", "［图片：一只猫］"), Block("p", "文本框"), Block("p", "外面还有"), Block("p", "设 ［公式］ 成立［注1］"), Block("p", "[网站](https://example.com/a) 和坏链接"), Block("hr", ""), Block("p", "［注1］出处")), word(doc(
            "<w:p>$pic</w:p><w:p>${r("外面")}$box${r("还有")}</w:p><w:p>${r("设 ")}<m:oMath><m:r><m:t>x2</m:t></m:r></m:oMath>${r(" 成立")}<w:r><w:footnoteReference w:id=\"2\"/></w:r></w:p><w:p><w:hyperlink r:id=\"h\">${r("网站")}</w:hyperlink>${r(" 和")}<w:hyperlink r:id=\"j\">${r("坏链接")}</w:hyperlink></w:p>", "word/footnotes.xml" to notes)))
    }
    @Test fun broken() {
        fun raw(b: ByteArray) = File.createTempFile("word", ".docx").apply { deleteOnExit(); writeBytes(b) }
        assertTrue("有密码" in why(raw(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 1, 2, 3)))); assertTrue("坏了" in why(raw("不是压缩包".toByteArray()))); assertTrue("坏了" in why(raw(ByteArray(0)))); assertTrue("不是 Word" in why(zip("a.txt" to "x")))
        assertTrue("坏了" in why(zip("word/document.xml" to "<w:document $ns><w:body>"))); assertTrue("坏了" in why(zip("word/document.xml" to "")))
        assertTrue("不正常" in why(zip("word/document.xml" to "<!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><w:document $ns><w:body>${p("&x;")}</w:body></w:document>")))
        assertTrue("太大" in why(zip("word/document.xml" to " ".repeat(40_100_000)))); assertEquals(emptyList<Block>(), word(doc("<w:p/>")))
        val half = doc(p("字".repeat(5000))).readBytes(); assertTrue(why(raw(half.copyOf(half.size / 2))).isNotEmpty())
    }
}
