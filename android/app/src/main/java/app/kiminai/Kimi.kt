package app.kiminai

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

class App : Application() { override fun onCreate() { super.onCreate(); Kimi.begin(this) } }
class ApiError(message: String, val code: Int) : IOException(message)

class Attachment(val name: String) {
    val id: String = UUID.randomUUID().toString(); var file: File? = null; var image by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f); var path by mutableStateOf<String?>(null); var error by mutableStateOf<String?>(null); var job: Job? = null
}
class Pending(val text: String, val files: List<Attachment>, val baseline: Int, val conv: String?) {
    val id: String = UUID.randomUUID().toString(); var sent by mutableStateOf(false); var error by mutableStateOf<String?>(null)
}
class Notice(val text: String, val action: String? = null, val run: () -> Unit = {})

/** 整个 App 的状态，界面和后台提醒共用 */
object Kimi {
    private const val MAX = 100L * 1024 * 1024
    private lateinit var app: Application
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs by lazy { app.getSharedPreferences("kiminai", Context.MODE_PRIVATE) }

    var host by mutableStateOf(""); private set
    var key by mutableStateOf<String?>(null); private set
    var online by mutableStateOf(true); private set
    var loaded by mutableStateOf(false); private set
    var status by mutableStateOf(""); private set
    var conv by mutableStateOf<String?>(null); private set
    var title by mutableStateOf(""); private set
    var items by mutableStateOf(listOf<Item>()); private set
    var approval by mutableStateOf<Approval?>(null); private set
    var mood by mutableStateOf("sleeping"); private set
    var user by mutableStateOf(""); private set
    var plans by mutableStateOf<List<Plan>>(emptyList()); private set
    var older by mutableStateOf(false); private set
    var always by mutableStateOf(true); private set  // 一直连着，能主动通知
    private var expect = false; val waiting get() = busy && (expect || approval != null || pending.any { it.error == null })
    var notice by mutableStateOf<Notice?>(null)
    var draft by mutableStateOf("")
    val attachments = mutableStateListOf<Attachment>()
    val pending = mutableStateListOf<Pending>()
    val downloads = mutableStateMapOf<String, Float>()
    var halted by mutableStateOf(false)  // 这次是你叫停或拒绝的，不算做完
    private var times = Times(); private var rev = ""; private var loop: Job? = null; private val watchers = mutableSetOf<String>(); private val locks = mutableMapOf<String, Mutex>()

    fun begin(a: Application) {
        app = a; host = prefs.getString("host", "")!!; key = prefs.getString("key", null); always = prefs.getBoolean("always", true)
        prefs.getString("ticks", "")!!.lines().filter { it.length > 2 }.forEach { ticks[it.drop(2)] = it[0] == '1' }
        io.launch { listOf("up", "camera", "view", "files/app").forEach { d -> File(app.cacheDir, d).listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }?.forEach { it.deleteRecursively() } } }
        scope.launch { while (true) { mood = face(System.currentTimeMillis()); delay(500) } }
    }

    // ---------- 通知用的记号 ----------
    var seen get() = prefs.getInt("seen", -1); set(v) = prefs.edit().putInt("seen", v).apply()
    var alarms get() = prefs.getString("alarms", "[]")!!; set(v) = prefs.edit().putString("alarms", v).apply()
    /** PDF 上次看到哪：页号加页内的比例，留最近 60 个文件 */
    fun place(k: String): Float = prefs.getString("places", "")!!.lines().firstOrNull { it.substringAfter('\t') == k }?.substringBefore('\t')?.toFloatOrNull() ?: 0f
    fun place(k: String, at: Float) { val l = prefs.getString("places", "")!!.lines().filter { it.isNotEmpty() && it.substringAfter('\t') != k }; prefs.edit().putString("places", (l + "$at\t$k").takeLast(60).joinToString("\n")).apply() }
    /** 清单上打的勾，只记在手机上，留最近 400 个 */
    val ticks = mutableStateMapOf<String, Boolean>()
    fun tick(k: String, on: Boolean) { ticks[k] = on; val l = prefs.getString("ticks", "")!!.lines().filter { it.isNotEmpty() && it.drop(2) != k }; prefs.edit().putString("ticks", (l + "${if (on) 1 else 0} $k").takeLast(400).joinToString("\n")).apply() }
    fun always(on: Boolean) { always = on; prefs.edit().putBoolean("always", on).apply() }
    /** 这条提醒是不是第一次来 */
    fun first(k: String): Boolean { val l = prefs.getString("rung", "")!!.split("\n"); if (k in l) return false; prefs.edit().putString("rung", (l + k).takeLast(60).joinToString("\n")).apply(); return true }

    // ---------- 连接 ----------
    private suspend fun <T> http(method: String, path: String, wait: Int = 20_000, use: (HttpURLConnection) -> T): T {
        val c = URL("http://$host$path").openConnection() as HttpURLConnection
        val job = io.async {
            try {
                c.requestMethod = method; c.connectTimeout = 8000; c.readTimeout = wait; c.useCaches = false; c.instanceFollowRedirects = false
                key?.let { c.setRequestProperty("Authorization", "Bearer $it") }; use(c)
            } finally { c.disconnect() }
        }
        try { return job.await() } catch (e: CancellationException) { job.cancel(); io.launch { c.disconnect() }; throw e }
    }
    private fun check(c: HttpURLConnection) {
        if (c.responseCode in 200..299) return
        val m = try { JSONObject(c.errorStream.readBytes().decodeToString()).text("error") } catch (_: Exception) { "" }
        throw ApiError(m.ifEmpty { "电脑返回了 ${c.responseCode}" }, c.responseCode)
    }
    private fun json(c: HttpURLConnection): JSONObject { check(c); return try { JSONObject(c.inputStream.readBytes().decodeToString()) } catch (e: JSONException) { throw IOException(e) } }
    suspend fun get(path: String, wait: Int = 20_000) = http("GET", path, wait, ::json)
    suspend fun post(path: String, body: JSONObject = JSONObject(), wait: Int = 40_000) = http("POST", path, wait) { c ->
        c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toString().encodeToByteArray()) }; json(c)
    }
    /** 边收边用的声音：第一次可能要等模型加载 */
    suspend fun stream(path: String, use: (Int, java.io.InputStream) -> Unit) = http("GET", path, 130_000) { c -> check(c); use(c.getHeaderFieldInt("X-Rate", 24000), c.inputStream) }
    fun why(e: Exception) = if (e is ApiError) e.message!! else "连不上电脑，看看手机上的 Tailscale 开了没有"
    fun q(s: String): String = URLEncoder.encode(s, "UTF-8")
    /** 做一件事，出错就在底部提示 */
    fun act(done: () -> Unit = {}, f: suspend () -> Unit) = scope.launch {
        try { f() } catch (e: CancellationException) { throw e } catch (e: Exception) { if (e is ApiError && e.code == 401) forget("这台手机没有配对，或已经被移除") else notice = Notice(why(e)) } finally { done() }
    }
    suspend fun pair(address: String, code: String) {
        host = cleanHost(address, BuildConfig.DEBUG) ?: throw ApiError("地址要用电脑上显示的 Tailscale 地址", 0)
        val k = post("/v1/pair", JSONObject().put("code", code).put("name", "${Build.MANUFACTURER} ${Build.MODEL}")).getString("key")
        prefs.edit().putString("host", host).putString("key", k).remove("seen").apply(); key = k; clear(); restart(); home()
    }
    fun forget(why: String? = null) { Alarms.set(app, emptyList()); prefs.edit().remove("key").remove("seen").apply(); key = null; WatchService.keep(app); loop?.cancel(); clear(); Voice.stop(); File(app.cacheDir, "files").deleteRecursively(); File(app.cacheDir, "voice").deleteRecursively(); File(app.cacheDir, "view").deleteRecursively(); prefs.edit().remove("places").remove("ticks").apply(); ticks.clear(); why?.let { notice = Notice(it) } }
    private fun clear() { rev = ""; conv = null; items = emptyList(); approval = null; status = ""; times = Times(); loaded = false; online = true; user = ""; plans = emptyList(); older = false; expect = false; pending.clear(); attachments.clear() }

    // ---------- 实时同步 ----------
    fun watch(who: String, on: Boolean) { if (on) watchers += who else watchers -= who; if (watchers.isEmpty()) loop?.cancel() else if (loop?.isActive != true) restart() }
    fun restart() {
        loop?.cancel(); if (watchers.isEmpty() || key == null) return
        loop = scope.launch {
            var pause = 500L
            while (isActive) try {
                val since = items.lastOrNull { it.role == "me" }?.id ?: 0
                take(get("/v1/sync?conv=${conv ?: ""}&since=$since&rev=$rev&wait=${if (online) 25 else 0}", 40_000)); online = true; pause = 500
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (e is ApiError && e.code == 401) { forget("这台手机没有配对，或已经被移除"); return@launch }
                online = false; rev = ""; delay(pause); pause = (pause * 2).coerceAtMost(8000)
            }
        }
    }
    private fun face(now: Long) = mood(times, now).let { if (it == "done" && halted) "idle" else it }
    private fun take(d: JSONObject) {
        if (d.optBoolean("same")) { rev = d.text("rev"); return }
        val c = d.text("conv").ifEmpty { null }; val same = c == conv
        items = merge(if (same) items else emptyList(), if (same) d.optInt("since") else 0, d.optJSONArray("items").objects().map(::itemOf))
        if (!same || d.optInt("since") <= 0) older = d.optBoolean("older"); if (!always) seen = d.optInt("ev", seen)
        conv = c; title = d.text("title"); rev = d.text("rev"); approval = approvalOf(d.optJSONObject("approval")); if (d.text("status") == "working" && status != "blocked" && status != "working") halted = false; if (status == "working" && d.text("status") == "idle") expect = false; status = d.text("status")
        val now = System.currentTimeMillis(); times = next(times, status, now, ((items.lastOrNull()?.at ?: 0.0) * 1000).toLong()); mood = face(now); loaded = true
        settle()
    }
    /** 已经出现在聊天里的，不用再显示成“已送到” */
    private fun settle() { pending.removeAll { p -> p.sent && (p.conv != conv || items.any { it.role == "me" && it.id > p.baseline && flat(it.text) == flat(p.text) }) } }
    fun home() = scope.launch {
        try { val h = get("/v1/home", 40_000); if (h.has("app")) fresh(h.optJSONObject("app")); user = h.text("user"); plans = h.optJSONArray("plans").objects().map(::planOf); Alarms.set(app, get("/v1/events?after=-1&wait=0").optJSONArray("alarms").objects()) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
    }

    fun more() { val c = conv; val first = items.firstOrNull()?.id ?: return; act { val d = get("/v1/older?conv=${c ?: ""}&before=$first"); if (conv == c && items.firstOrNull()?.id == first) { items = d.optJSONArray("items").objects().map(::itemOf) + items; older = d.optBoolean("older") } } }

    // ---------- 说话 ----------
    fun send(text: String, files: List<Attachment> = emptyList()) {
        val p = Pending(text.trim().ifEmpty { "看看这些文件" }, files, items.lastOrNull()?.id ?: -1, conv); pending += p; halted = false; deliver(p)
    }
    fun deliver(p: Pending) = scope.launch {
        p.error = null
        try { post("/v1/send", JSONObject().put("id", p.id).put("text", p.text).put("files", JSONArray(p.files.mapNotNull { it.path })), 80_000); p.sent = true; expect = true; settle() } catch (e: CancellationException) { throw e } catch (e: Exception) { p.error = why(e) }
    }
    val busy get() = status == "working" || status == "blocked" || pending.any { it.error == null }

    // ---------- 传给她 ----------
    fun attach(uris: List<Uri>) {
        val room = 10 - attachments.size; if (uris.size > room) notice = Notice("一次最多带 10 个文件")
        uris.take(room.coerceAtLeast(0)).forEach { u ->
            if (u.scheme != "content" || (u.authority == app.packageName + ".files" && u.pathSegments.firstOrNull() != "camera")) return@forEach
            var name = "文件"; var size = -1L
            try { app.contentResolver.query(u, null, null, null, null)?.use { c -> if (c.moveToFirst()) { c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }; c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) } } } } catch (_: Exception) { }
            if (size > MAX) { notice = Notice("“$name”超过 100 MB，传不了"); return@forEach }
            val type = app.contentResolver.getType(u) ?: ""; if (!name.contains('.')) MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.let { name += ".$it" }
            val heic = type == "image/heic" || type == "image/heif"; if (heic) name = name.substringBeforeLast('.') + ".jpg"
            val a = Attachment(name); a.image = type.startsWith("image/"); attachments += a; a.job = scope.launch { prepare(a, u, heic); if (a.error == null) upload(a) }
        }
    }
    private suspend fun prepare(a: Attachment, u: Uri, heic: Boolean) = withContext(Dispatchers.IO) {
        try {
            val f = File(app.cacheDir, "up").apply { mkdirs() }.resolve(a.id)
            if (heic && Build.VERSION.SDK_INT >= 28) { val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(app.contentResolver, u)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }; f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }
            else (app.contentResolver.openInputStream(u) ?: throw IOException()).use { i -> f.outputStream().use { o -> val b = ByteArray(65536); var n = 0L; while (true) { val r = i.read(b); if (r < 0) break; n += r; if (n > MAX) throw ApiError("超过 100 MB", 0); o.write(b, 0, r) } } }
            if (f.length() == 0L) throw ApiError("是空文件", 0); a.file = f
        } catch (e: CancellationException) { throw e } catch (e: Exception) { a.error = if (e is ApiError) e.message else "读不到这个文件" }
    }
    /** 每次传 1 MB，断了从电脑已收到的位置接着传 */
    private suspend fun upload(a: Attachment) {
        val f = a.file ?: return; val size = f.length(); var tries = 0; var at = -1L; a.error = null
        while (a.path == null) try {
            if (at < 0) at = get("/v1/upload/${a.id}").getLong("received")
            val part = withContext(Dispatchers.IO) { RandomAccessFile(f, "r").use { r -> r.seek(at); ByteArray(minOf(1L shl 20, size - at).toInt()).also(r::readFully) } }
            val d = http("PUT", "/v1/upload/${a.id}?name=${q(a.name)}&size=$size&offset=$at", 40_000) { c -> c.doOutput = true; c.setFixedLengthStreamingMode(part.size); c.outputStream.use { it.write(part) }; json(c) }
            at = d.getLong("received"); a.progress = at.toFloat() / size; tries = 0; d.optJSONObject("file")?.let { a.path = it.text("path") }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if ((e is ApiError && e.code != 409) || ++tries > 5) { a.error = why(e); return }; at = -1; delay(700L * tries)
        }
    }
    fun retry(a: Attachment) { if (a.file != null) a.job = scope.launch { upload(a) } }
    fun drop(a: Attachment) { a.job?.cancel(); attachments -= a; a.file?.let { f -> io.launch { f.delete() } } }

    // ---------- 她给的文件 ----------
    suspend fun fetch(f: FileInfo): File = pull(f.path, "/v1/file?path=${q(f.path)}", File(app.cacheDir, "files/" + Integer.toHexString((f.path + "|" + f.version + "|" + f.size).hashCode()) + "/" + f.name.replace(Regex("[/\\\\]"), "_").trimStart('.').ifEmpty { "文件" }))
    /** 下载，断了接着下；id 用来看进度，也免得同一个文件同时下两份 */
    private suspend fun pull(id: String, path: String, out: File): File = locks.getOrPut(id) { Mutex() }.withLock {
        val dir = out.parentFile!!
        if (withContext(Dispatchers.IO) { out.exists() }) return@withLock out
        val part = File(dir, "part"); var tries = 0; downloads[id] = 0f
        try {
            while (true) try {
                http("GET", path, 40_000) { c ->
                    dir.mkdirs(); val have = part.length(); if (have > 0) c.setRequestProperty("Range", "bytes=$have-"); check(c)
                    val on = c.responseCode == 206; var n = if (on) have else 0L; val total = n + c.contentLengthLong
                    java.io.FileOutputStream(part, on).use { o -> c.inputStream.use { i -> val b = ByteArray(65536); while (true) { val r = i.read(b); if (r < 0) break; o.write(b, 0, r); n += r; if (total > 0) downloads[id] = n.toFloat() / total } } }
                    if (n != total || !part.renameTo(out)) throw IOException()
                }
                break
            } catch (e: CancellationException) { throw e } catch (e: IOException) { if (e is ApiError || ++tries > 4) throw e; delay(700L * tries) }
        } finally { downloads -= id }
        out
    }

    // ---------- 更新 App ----------
    var update by mutableStateOf<Update?>(null); var offer by mutableStateOf(false)
    private fun fresh(j: JSONObject?) { update = updateOf(j, BuildConfig.VERSION_CODE); update?.let { if (first("app${it.code}")) notice = Notice("基米奈有新版 ${it.name}", "看看") { offer = true } } }
    suspend fun checkUpdate() { val u = updateOf(get("/v1/app").optJSONObject("app"), BuildConfig.VERSION_CODE); update = u; if (u != null) offer = true else notice = Notice("已经是最新的 ${BuildConfig.VERSION_NAME}") }
    /** 下好并核对过的安装包；先再问一次版本，免得提示之后又换了新的 */
    suspend fun installer(): File {
        val u = updateOf(get("/v1/app").optJSONObject("app"), BuildConfig.VERSION_CODE) ?: throw ApiError("安装包正在换，过一会儿再试", 0); update = u
        val f = pull("app", "/kiminai.apk", File(app.cacheDir, "files/app/${u.sha.take(16)}/基米奈-${u.name.filter { it.isLetterOrDigit() || it == '.' }}.apk"))
        val ok = withContext(Dispatchers.IO) { val m = java.security.MessageDigest.getInstance("SHA-256"); f.inputStream().use { s -> val b = ByteArray(65536); while (true) { val n = s.read(b); if (n < 0) break; m.update(b, 0, n) } }
            m.digest().joinToString("") { "%02x".format(it) } == u.sha && app.packageManager.getPackageArchiveInfo(f.path, 0)?.packageName == app.packageName }
        if (!ok) { f.parentFile?.deleteRecursively(); throw ApiError("安装包不对，可能刚换过，请再试一次", 0) }
        return f
    }
    suspend fun saveToPhone(f: FileInfo) {
        val src = fetch(f)
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, src.name); put(MediaStore.Downloads.MIME_TYPE, f.type); put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/基米奈"); put(MediaStore.Downloads.IS_PENDING, 1) }
                val r = app.contentResolver; val u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw ApiError("手机不让保存", 0)
                try { r.openOutputStream(u)!!.use { o -> src.inputStream().use { it.copyTo(o) } }; r.update(u, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null) } catch (e: Exception) { r.delete(u, null, null); throw e }
            } else throw ApiError("请用“分享”保存", 0)
        }
        notice = Notice("已存到“下载/基米奈”")
    }
}
