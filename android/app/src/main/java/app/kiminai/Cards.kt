package app.kiminai

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 一条回答和它后面的聊天。after：后面你说过的话；点卡片只是替你说一句，点过什么从聊天里就能看出来，不另外记 */
class Reply(val id: String, val after: List<String>, val say: (String) -> Unit) { fun said(t: String) = after.any { flat(it) == flat(t) } }

@Composable fun CardView(b: Block, r: Reply) = DisableSelection { when (b.kind) { "选项" -> Options(b, r); "清单" -> Checks(b, r); "图表" -> Chart(b); else -> Deck(b, r) } }

@Composable private fun Options(b: Block, r: Reply) = Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
    val hap = LocalHapticFeedback.current; val open = r.after.isEmpty(); val pick = r.after.firstOrNull()?.let { a -> b.rows.firstOrNull { flat(it[0]) == flat(a) } }
    if (b.text.isNotEmpty()) Text(b.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    b.rows.forEach { o -> val on = o === pick; val a by animateFloatAsState(if (open || on) 1f else 0.5f, label = ""); val bg by animateColorAsState(if (on) C.violet.copy(alpha = 0.12f) else C.card, label = "")
        Surface(Modifier.fillMaxWidth().graphicsLayer { alpha = a }.press(open) { hap.performHapticFeedback(HapticFeedbackType.LongPress); r.say(o[0]) }.semantics { selected = on }, RoundedCornerShape(16.dp), bg, border = BorderStroke(1.dp, if (on) C.violet else C.edge)) {
            Row(Modifier.heightIn(min = 56.dp).padding(16.dp, 11.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(o[0], fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold); if (o[1].isNotEmpty()) Text(o[1], color = C.dim, fontSize = 14.sp, lineHeight = 20.sp) }
                if (on) Icon(Icons.tick, null, Modifier.size(20.dp), C.violet) } }
    }
}

@Composable private fun Checks(b: Block, r: Reply) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    val hap = LocalHapticFeedback.current; val key = { t: String -> r.id + ":" + Integer.toHexString(t.hashCode()) }
    val done = b.rows.map { Kimi.ticks[key(it[0])] ?: (it[2] == "x") }; val k = done.count { it }; val part by animateFloatAsState(k.toFloat() / done.size, label = "")
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), C.card) { Column(Modifier.padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(17.dp, 9.dp, 17.dp, 7.dp), Arrangement.spacedBy(12.dp)) { Text(b.text.ifEmpty { "清单" }, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold); Text("做完 $k / ${done.size}", color = C.dim, fontSize = 15.sp) }
        Box(Modifier.padding(17.dp, 3.dp, 17.dp, 10.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(C.line)) { Box(Modifier.fillMaxWidth(part).fillMaxHeight().clip(CircleShape).background(C.violet)) }
        b.rows.forEachIndexed { i, x -> val on = done[i]; val fill by animateColorAsState(if (on) C.violet else Color.Transparent, label = "")
            HorizontalDivider(color = C.line)
            Row(Modifier.fillMaxWidth().press { hap.performHapticFeedback(HapticFeedbackType.TextHandleMove); Kimi.tick(key(x[0]), !on) }.semantics { role = Role.Checkbox; toggleableState = ToggleableState(on) }.heightIn(min = 48.dp).padding(17.dp, 10.dp), Arrangement.spacedBy(13.dp)) {
                Box(Modifier.padding(top = 1.dp).size(23.dp).clip(CircleShape).background(fill).border(2.dp, if (on) C.violet else C.edge, CircleShape), Alignment.Center) { if (on) Icon(Icons.tick, null, Modifier.size(14.dp), C.onViolet) }
                Column(Modifier.weight(1f)) { Text(androidx.compose.ui.text.buildAnnotatedString { withStyle(androidx.compose.ui.text.SpanStyle(textDecoration = if (on) TextDecoration.LineThrough else null)) { append(x[0]) } }, color = if (on) C.dim else C.text, fontSize = 16.sp, lineHeight = 24.sp)
                    if (x[1].isNotEmpty()) Text(x[1], color = C.dim, fontSize = 14.sp, lineHeight = 20.sp) }
            } }
    } }
    if (r.after.isEmpty() && k < done.size) BigButton("提醒我剩下的", Modifier.width(170.dp), true) { r.say("提醒我剩下的：" + b.rows.filterIndexed { i, _ -> !done[i] }.joinToString("、") { it[0] }) }
}

/** 名字放得下就画竖的，点一根看那一个；名字长就画横的，数直接写在后面 */
@Composable private fun Chart(b: Block) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(18.dp), C.card) { BoxWithConstraints(Modifier.padding(13.dp, 13.dp, 13.dp, 8.dp)) {
    val n = b.rows.size; val nums = remember(b) { b.rows.map { it[2].toFloat() } }; val top = nums.max(); val slot = maxWidth.value / n * 1f / LocalDensity.current.fontScale; val need = remember(b) { b.rows.maxOf { wide(it[0]) } * 13.5 + 5 }; val every = ceil(need / slot).toInt()
    val soft = C.violet.copy(alpha = 0.45f); var at by remember(b) { mutableIntStateOf(nums.indexOf(top)) }
    Column {
        if (b.text.isNotEmpty()) Text(b.text, Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
        if (every > 1 && n <= 12) Column(Modifier.padding(4.dp, 8.dp, 4.dp, 6.dp), Arrangement.spacedBy(11.dp)) { b.rows.forEachIndexed { i, x -> Column(Modifier.clearAndSetSemantics { contentDescription = "${x[0]}，${x[1]}" }, Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { Text(x[0], Modifier.weight(1f), fontSize = 14.5.sp, lineHeight = 21.sp); Text(x[1], fontSize = 14.5.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold) }
            Box(Modifier.fillMaxWidth(nums[i] / top).height(10.dp).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(if (nums[i] == top) C.violet else soft)) } } }
        else {
            Row(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(8.dp)) { Text(b.rows[at][1], Modifier.alignByBaseline(), fontSize = 28.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold); Text(b.rows[at][0], Modifier.alignByBaseline().weight(1f), C.dim, 15.sp) }
            Row(Modifier.fillMaxWidth().height(132.dp).padding(top = 8.dp), verticalAlignment = Alignment.Bottom) { b.rows.forEachIndexed { i, x ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, null) { at = i }.clearAndSetSemantics { contentDescription = "${x[0]}，${x[1]}"; selected = at == i; onClick { at = i; true } }, Alignment.BottomCenter) {
                    val c by animateColorAsState(if (at == i) C.violet else soft, label = ""); Box(Modifier.widthIn(max = 24.dp).fillMaxWidth(0.68f).fillMaxHeight(nums[i] / top).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)).background(c)) } } }
            HorizontalDivider(color = C.edge)
            // 名字多了就隔几个写一个；写的那几个可以占旁边的空
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) { b.rows.forEachIndexed { i, x -> Box(Modifier.weight(1f).layout { m, c -> val p = m.measure(c.copy(minWidth = 0, maxWidth = c.maxWidth * maxOf(every, 1))); layout(c.maxWidth, c.constrainHeight(p.height)) { p.place((c.maxWidth - p.width) / 2, 0) } }) {
                if (i % maxOf(every, 1) == 0) Text(x[0], color = if (at == i) C.text else C.dim, fontSize = 13.sp, fontWeight = if (at == i) FontWeight.SemiBold else null, maxLines = 1) } } }
        }
    }
} }

/** 左右滑的资料卡：松手后停在一张的开头 */
@Composable private fun Deck(b: Block, r: Reply) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val one = b.rows.size == 1; val w = if (one) maxWidth else (maxWidth - 56.dp).coerceAtMost(300.dp); val s = rememberScrollState(); val step = with(LocalDensity.current) { (w + 11.dp).toPx() }
    LaunchedEffect(s.isScrollInProgress) { if (!s.isScrollInProgress && s.value < s.maxValue) { val to = ((s.value / step).roundToInt() * step).roundToInt().coerceAtMost(s.maxValue); if (to != s.value) s.animateScrollTo(to, soft()) } }
    Row(Modifier.layout { m, c -> val e = 16.dp.roundToPx(); val p = m.measure(c.offset(horizontal = 2 * e)); layout(c.maxWidth, p.height) { p.place(-e, 0) } }.horizontalScroll(s, !one).padding(horizontal = 16.dp).height(IntrinsicSize.Max), Arrangement.spacedBy(11.dp)) { b.rows.forEach { x ->
        Surface(Modifier.width(w).fillMaxHeight(), RoundedCornerShape(18.dp), C.card) { Column(Modifier.padding(17.dp, 15.dp)) {
            Text(x[0], fontSize = 16.5.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold)
            Column(Modifier.weight(1f).padding(top = 10.dp, bottom = if (x[1].isEmpty()) 0.dp else 13.dp), Arrangement.spacedBy(5.dp)) { x.drop(2).chunked(2).forEach { (k, v) ->
                if (k.isEmpty()) Text(rich(v), fontSize = 15.sp, lineHeight = 22.sp) else Row { Text(k, Modifier.width(with(LocalDensity.current) { 62.sp.toDp() } + 6.dp).padding(end = 6.dp), C.dim, 15.sp, lineHeight = 22.sp); Text(rich(v), Modifier.weight(1f), fontSize = 15.sp, lineHeight = 22.sp) } } }
            if (x[1].isNotEmpty()) { val t = x[1] + "：" + x[0]; val on = r.said(t)
                Surface(Modifier.fillMaxWidth().heightIn(min = 46.dp).press(!on) { r.say(t) }, RoundedCornerShape(14.dp), if (on) C.violet.copy(alpha = 0.12f) else Color.Transparent, border = BorderStroke(1.dp, if (on) C.violet else C.edge)) { Box(Modifier.padding(10.dp, 8.dp), Alignment.Center) { Text(if (on) "已经告诉她" else x[1], fontWeight = FontWeight.SemiBold) } } }
        } } } }
}
