package app.kiminai

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.util.Calendar

@Composable private fun Chip(t: String, on: Boolean, modifier: Modifier = Modifier, f: () -> Unit) = Surface(modifier.height(44.dp).press(onClick = f), RoundedCornerShape(13.dp), if (on) C.me else Color.Transparent, border = BorderStroke(1.dp, if (on) C.violet else C.line)) { Box(Modifier.padding(horizontal = 6.dp), Alignment.Center) { Text(t, fontSize = 15.sp, maxLines = 1) } }

/** 提醒和定时任务：看、停用、删除、马上做一次，也可以自己加 */
@Composable fun PlansPage(back: () -> Unit) {
    var l by remember { mutableStateOf<Plans?>(null) }; var error by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var look by remember { mutableStateOf<Plan?>(null) }; var adding by remember { mutableStateOf(false) }; val ctx = LocalContext.current
    LaunchedEffect(Kimi.status, Kimi.plans) { try { l = plansOf(Kimi.get("/v1/tasks")); error = "" } catch (e: CancellationException) { throw e } catch (e: Exception) { error = Kimi.why(e) } }
    fun change(done: () -> Unit = {}, vararg kv: kotlin.Pair<String, Any>) { if (busy) return; busy = true; Kimi.act({ busy = false }) { l = plansOf(Kimi.post("/v1/tasks", JSONObject(kv.toMap()))); done(); Kimi.home() } }
    Box(Modifier.fillMaxSize().background(C.bg)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Head("提醒和定时", back) { IconButton(Icons.plus, "加一条", tint = C.violet) { adding = true } }
            val v = l; val now = System.currentTimeMillis()
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 6.dp, 16.dp, 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item("always") { Card(Modifier.fillMaxWidth()) { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(end = 12.dp)) { Text("主动找我", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (Kimi.always) "她做完事、要你确认或有新待办时通知你。通知栏会一直有一条“基米奈在线”。" else "现在只有提醒会响。别的事要打开 App 才看得到。", Modifier.padding(top = 3.dp), C.dim, 13.5.sp, lineHeight = 20.sp) }; Switch(Kimi.always, { Kimi.always(it); WatchService.keep(ctx) }) } } }
                if (v == null) item("wait") { Text(error.ifEmpty { "正在打开…" }, Modifier.padding(6.dp), C.dim, 15.sp) }
                else {
                    if (v.items.isEmpty()) item("empty") { Column(Modifier.fillMaxWidth().padding(vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) { Face("idle", Modifier.size(140.dp)); Text("还没有安排", Modifier.padding(top = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold); Text("直接和她说就行，比如“明早 8 点提醒我交作业”。", Modifier.padding(top = 4.dp), C.dim, 14.5.sp) } }
                    items(v.items, { it.id }) { p -> Card(Modifier.animateItem().fillMaxWidth().graphicsLayer { alpha = if (p.paused) 0.55f else 1f }.press(label = "查看") { look = p }) { Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                        Icon(if (p.remind) Icons.bell else Icons.clock, if (p.remind) "提醒" else "定时任务", Modifier.padding(top = 2.dp).size(23.dp), C.violet)
                        Column(Modifier.weight(1f)) { Text(p.name, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis); Text(if (p.paused) "${p.rule}，已停用" else if (p.once) soon(p.next * 1000, now) else "${p.rule}，下次${soon(p.next * 1000, now)}", Modifier.padding(top = 2.dp), C.dim, 14.sp)
                            if (!p.remind && p.last != null) Text("${soon(p.last.at * 1000, now)}：${p.last.text.ifEmpty { "做完了" }}", Modifier.padding(top = 5.dp), if (p.last.ok) C.dim else C.amber, 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) } } } }
                    if (v.auto.isNotEmpty()) { item("autos") { Text("她自动做的", Modifier.padding(6.dp, 12.dp, 0.dp, 0.dp), C.dim, 13.5.sp, fontWeight = FontWeight.SemiBold) }
                        item("auto") { Card(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { v.auto.forEach { a -> Column { Text(a.name, fontSize = 16.sp); Text(a.rule, Modifier.padding(top = 2.dp), C.dim, 14.sp); Text(a.state, Modifier.padding(top = 2.dp), if (a.ok) C.dim else C.amber, 14.sp) } } } } } }
                    if (v.done.isNotEmpty()) item("old") { Text("以前的", Modifier.padding(6.dp, 12.dp, 0.dp, 0.dp), C.dim, 13.5.sp, fontWeight = FontWeight.SemiBold) }
                    items(v.done, { "d" + it.id }) { p -> Row(Modifier.animateItem().fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(vertical = 6.dp)) { Text(p.name, color = C.dim, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("${p.rule}，${if (p.gone == "删除") "已删除" else "做过了"}", color = C.dim, fontSize = 13.sp) }
                        if (p.gone == "删除") IconText("恢复") { change({}, "op" to "restore", "id" to p.id) } } }
                    if (v.quota.isNotEmpty()) item("quota") { Text("AGY 额度：" + v.quota.joinToString("，") { "${it.first}还剩 ${it.second}%" } + "。提醒不用额度，定时任务每做一次用一点。", Modifier.padding(6.dp, 10.dp), C.dim, 13.5.sp, lineHeight = 20.sp) }
                }
            }
        }
        look?.let { p -> key(p.id) { Sheet({ look = null }) { Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp, 2.dp, 20.dp, 20.dp), Arrangement.spacedBy(12.dp)) {
            Text(p.name, fontSize = 20.sp, fontWeight = FontWeight.SemiBold); Text((if (p.remind) "提醒，" else "定时任务，") + p.rule, color = C.dim, fontSize = 15.sp); if (p.text != p.name) Text(p.text, fontSize = 16.sp, lineHeight = 24.sp)
            if (!p.remind && p.last != null) Card(Modifier.fillMaxWidth()) { Text("上次 ${soon(p.last.at * 1000, System.currentTimeMillis())}", color = C.dim, fontSize = 13.5.sp); Text(p.last.text.ifEmpty { "做完了" }, Modifier.padding(top = 4.dp), fontSize = 15.sp, lineHeight = 22.sp) }
            if (!p.remind) BigButton("马上做一次", Modifier.fillMaxWidth(), true, !busy) { change({ look = null; Kimi.notice = Notice("好，她有空就做") }, "op" to "run", "id" to p.id) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("删除", Modifier.weight(1f), color = C.red, enabled = !busy) { change({ look = null; Kimi.notice = Notice("已删除", "撤销") { change({}, "op" to "restore", "id" to p.id) } }, "op" to "delete", "id" to p.id) }
                BigButton(if (p.paused) "启用" else "停用", Modifier.weight(1f), enabled = !busy) { change({ look = null }, "op" to if (p.paused) "resume" else "pause", "id" to p.id) } }
        } } } }
        if (adding) Sheet({ adding = false }) { Add(busy) { m -> change({ adding = false; Kimi.notice = Notice("加好了") }, *m) } }
    }
}
@Composable private fun Add(busy: Boolean, save: (Array<kotlin.Pair<String, Any>>) -> Unit) {
    val ctx = LocalContext.current; val start = remember { Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1); set(Calendar.MINUTE, 0) } }
    var remind by remember { mutableStateOf(true) }; var t by remember { mutableStateOf("") }; var rep by remember { mutableIntStateOf(0) }; var days by remember { mutableStateOf(setOf(1)) }; var h by remember { mutableIntStateOf(start.get(Calendar.HOUR_OF_DAY)) }; var min by remember { mutableIntStateOf(0) }
    var date by remember { mutableStateOf(dateText(start)) }
    Column(Modifier.animateContentSize(soft()).verticalScroll(rememberScrollState()).padding(20.dp, 2.dp, 20.dp, 20.dp), Arrangement.spacedBy(13.dp)) {
        Text("加一条", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip("提醒我", remind, Modifier.weight(1f)) { remind = true }; Chip("让她去做", !remind, Modifier.weight(1f)) { remind = false } }
        Field(t, { t = it.take(if (remind) 300 else 2000) }, if (remind) "提醒什么" else "写清楚做什么、结果怎么给", Modifier.fillMaxWidth(), lines = 6)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("一次", "每天", "工作日", "每周").forEachIndexed { i, n -> Chip(n, rep == i, Modifier.weight(1f)) { rep = i } } }
        if (rep == 0) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { val quick = listOf("今天", "明天", "后天").mapIndexed { i, n -> n to dateText(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, i) }) }
            quick.forEach { (n, d) -> Chip(n, date == d, Modifier.weight(1f)) { date = d } }; val other = quick.none { it.second == date }
            Chip(if (other) date.drop(5) else "选日期", other, Modifier.weight(1.2f)) { val (y, m, d) = date.split("-").map { it.toInt() }; DatePickerDialog(ctx, { _, a, b, c -> date = "%04d-%02d-%02d".format(a, b + 1, c) }, y, m - 1, d).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show() } }
        if (rep == 3) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { "一二三四五六日".forEachIndexed { i, n -> Chip("$n", i + 1 in days, Modifier.weight(1f)) { days = if (i + 1 in days) (days - (i + 1)).ifEmpty { days } else days + (i + 1) } } }
        Chip("%02d:%02d".format(h, min), true, Modifier.fillMaxWidth()) { TimePickerDialog(ctx, { _, a, b -> h = a; min = b }, h, min, true).show() }
        BigButton(if (busy) "正在保存…" else "保存", Modifier.fillMaxWidth(), true, !busy && t.isNotBlank()) { save(arrayOf("op" to "add", "kind" to if (remind) "remind" else "do", "text" to t, "time" to "%02d:%02d".format(h, min), "repeat" to listOf("once", "daily", "weekly", "weekly")[rep], "date" to date, "days" to if (rep == 2) "1,2,3,4,5" else days.sorted().joinToString(","))) }
        Text(if (remind) "手机自己也会定好闹钟，断网也会响。" else "每次会用一点额度。发送、删除这类操作，她还是会先问你。", color = C.dim, fontSize = 13.5.sp)
    }
}
