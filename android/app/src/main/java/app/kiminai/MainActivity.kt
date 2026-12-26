package app.kiminai

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.zIndex

class MainActivity : ComponentActivity() {
    private var link by mutableStateOf(""); private var goChat by mutableIntStateOf(0); private var shot: Uri? = null
    private val album = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { take(it) }
    private val files = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { take(it) }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> shot?.takeIf { ok }?.let { take(listOf(it)) } }
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private fun take(l: List<Uri>) { if (l.isNotEmpty()) { Kimi.attach(l); goChat++ } }
    private fun auth() = "$packageName.files"

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved); enableEdgeToEdge(); shot = saved?.getString("shot")?.let(Uri::parse); if (saved == null) handle(intent)
        setContent { val dark = androidx.compose.foundation.isSystemInDarkTheme(); LaunchedEffect(dark) { enableEdgeToEdge() }; Look { if (Kimi.key == null) Box(Modifier.fillMaxSize()) { Pair(link); Toast(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()) } else Main() } }
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); shot?.let { out.putString("shot", it.toString()) } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); handle(i) }
    override fun onStart() { super.onStart(); Kimi.watch("screen", true); if (Kimi.key != null) Kimi.home() }
    override fun onPause() { super.onPause(); if (!isChangingConfigurations) WatchService.leave(this) }
    override fun onStop() { super.onStop(); Kimi.watch("screen", false) }
    override fun onResume() { super.onResume(); WatchService.enter(this) }

    @Suppress("DEPRECATION") private fun handle(i: Intent?) { when (i?.action) {
        Intent.ACTION_VIEW -> if (i.data?.scheme == "content") { if (Kimi.key == null) Kimi.notice = Notice("先配对，再用她打开文件") else doc = outside(i.data!!) } else link = i.data?.getQueryParameter("host")?.let { cleanHost(it, BuildConfig.DEBUG) } ?: ""
        Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> {
            if (Kimi.key == null) { Kimi.notice = Notice("先配对，再分享给她"); return }
            val l = if (i.action == Intent.ACTION_SEND) listOfNotNull(i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)) else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            i.getStringExtra(Intent.EXTRA_TEXT)?.let { Kimi.draft = (Kimi.draft + "\n" + it).trim().take(8000) }; if (l.isEmpty()) goChat++ else take(l)
        }
    }; setIntent(Intent()) }

    private var doc by mutableStateOf<Doc?>(null)
    private fun openFile(f: FileInfo) { val k = reads(f.name); if (k != null && (f.size ?: 0) <= readMax(k)) doc = Doc(f.name, k, f, f.path) { Kimi.fetch(f) } else send(f, false) }
    /** 别的应用里点开的文件，只读来看，不上传 */
    private fun outside(u: Uri): Doc { val name = try { contentResolver.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: Exception) { null } ?: u.lastPathSegment ?: "文件"
        val k = reads(name) ?: when (contentResolver.getType(u)) { "application/pdf" -> "pdf"; "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"; "text/markdown", "text/x-markdown" -> "md"; else -> "txt" }
        return Doc(name, k, null, name) { withContext(Dispatchers.IO) { val dir = File(cacheDir, "view"); dir.deleteRecursively(); dir.mkdirs(); val f = File(dir, "文件"); var all = 0L
            contentResolver.openInputStream(u)!!.use { s -> f.outputStream().use { o -> val b = ByteArray(65536); while (true) { val n = s.read(b); if (n < 0) break; all += n; if (all > readMax(k)) throw ApiError("文件太大，请用别的应用打开", 0); o.write(b, 0, n) } } }; f } } }
    private fun pick(k: String) = try { when (k) {
        "camera" -> { val f = File(cacheDir, "camera").apply { mkdirs() }.resolve("照片 ${java.text.SimpleDateFormat("MM-dd HH.mm.ss", java.util.Locale.CHINA).format(java.util.Date())}.jpg"); shot = FileProvider.getUriForFile(this, auth(), f); camera.launch(shot!!) }
        "album" -> album.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        else -> files.launch(arrayOf("*/*"))
    } } catch (_: ActivityNotFoundException) { Kimi.notice = Notice("手机上没有能用的应用") }
    private fun send(f: FileInfo, share: Boolean) { Kimi.act { val u = FileProvider.getUriForFile(this, auth(), Kimi.fetch(f)); val i = if (share) Intent(Intent.ACTION_SEND).setType(f.type).putExtra(Intent.EXTRA_STREAM, u) else Intent(Intent.ACTION_VIEW).setDataAndType(u, f.type)
        i.clipData = ClipData.newRawUri(f.name, u); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); try { startActivity(if (share) Intent.createChooser(i, null) else i) } catch (_: ActivityNotFoundException) { Kimi.notice = Notice("没有能打开它的应用", "分享") { send(f, true) } } } }

    /** 打开系统的安装界面。签名和现在的不一样时，系统会拒绝 */
    private fun install(f: File) { val u = FileProvider.getUriForFile(this, auth(), f); try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) } catch (_: ActivityNotFoundException) { Kimi.notice = Notice("打不开安装界面，请用浏览器下载") } }

    @Composable private fun Main() {
        val drawer = rememberDrawerState(DrawerValue.Closed); val scope = rememberCoroutineScope(); val fold = remember { Fold(0f) }; var page by remember { mutableStateOf("") }; var big by remember { mutableStateOf<FileInfo?>(null) }
        LaunchedEffect(goChat) { if (goChat > 0) { page = ""; drawer.close(); fold.to(1f) } }
        LaunchedEffect(Unit) { WatchService.keep(this@MainActivity) }  // 刚配对好
        LaunchedEffect(Kimi.pending.size) { if ((Kimi.pending.isNotEmpty() || Kimi.always) && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        LaunchedEffect(Kimi.loaded) { if (Kimi.loaded && Kimi.busy) fold.to(1f) }  // 打开时她正忙，直接看进度
        LaunchedEffect(Kimi.approval?.id) { if (Kimi.approval != null) { drawer.close(); Sheets.hidden = null } }
        Box(Modifier.fillMaxSize()) {
            ModalNavigationDrawer({ ModalDrawerSheet(Modifier.widthIn(max = 330.dp), RoundedCornerShape(0.dp, 28.dp, 28.dp, 0.dp), C.bg, windowInsets = androidx.compose.foundation.layout.WindowInsets(0)) { Talks(drawer.targetValue == DrawerValue.Open, { scope.launch { drawer.close() } }, { new -> scope.launch { fold.to(if (new) 0f else 1f) } }) { page = it } } }, drawerState = drawer, gesturesEnabled = page.isEmpty()) {
                Box(Modifier.fillMaxSize().graphicsLayer { val o = drawer.currentOffset; if (!o.isNaN()) { val k = (1f + o / 330.dp.toPx()).coerceIn(0f, 1f); translationX = k * 46.dp.toPx(); scaleX = 1f - k * 0.035f; scaleY = scaleX } }) {
                    Chat(fold, { scope.launch { drawer.open() } }, { big = it }, ::openFile, ::pick) { page = it }
                }
            }
            BackHandler(drawer.targetValue == DrawerValue.Open) { scope.launch { drawer.close() } }
            AnimatedContent(page, transitionSpec = { if (targetState.isNotEmpty()) slideInHorizontally(soft()) { it } togetherWith fadeOut(tween(200)) else fadeIn(tween(1)) togetherWith slideOutHorizontally(tween(220)) { it } }, label = "") { p -> when (p) {
                "plans" -> { BackHandler { page = "" }; PlansPage { page = "" } }
                "memory" -> { BackHandler { page = "" }; MemoryPage { page = "" } }
                "files" -> { BackHandler { page = "" }; FilesPage({ page = "" }, { big = it }, ::openFile) { send(it, true) } }
            } }
            big?.let { f -> Viewer(f, { send(it, true) }) { big = null } }
            AnimatedContent(doc, Modifier.zIndex(8f), transitionSpec = { if (targetState != null) slideInHorizontally(soft()) { it } togetherWith fadeOut(tween(200)) else fadeIn(tween(1)) togetherWith slideOutHorizontally(tween(220)) { it } }, label = "") { d -> if (d != null) DocPage(d, { send(it, true) }, { send(it, false) }) { doc = null } }
            if (Kimi.offer) Kimi.update?.let { UpdateSheet(it, ::install) }
            Kimi.approval?.let { a -> if (Sheets.hidden != a.id) key(a.id) { Confirm(a) } }
            Toast(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 70.dp))
        }
    }
}
