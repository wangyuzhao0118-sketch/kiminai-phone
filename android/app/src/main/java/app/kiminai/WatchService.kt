package app.kiminai

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** 连着电脑等通知：她主动找你、做完、要你确认。平时 4 分钟才来回一次，有事马上到。
 *  “主动找我”关掉时，只在她替你做事、你又离开 App 时运行，做完就结束。 */
class WatchService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); private var loop: Job? = null; private var well = true; private var network: Network? = null
    private val cm by lazy { getSystemService(ConnectivityManager::class.java) }
    private val change = object : ConnectivityManager.NetworkCallback() { override fun onAvailable(n: Network) { scope.launch { if (network != null && (n != network || !well)) listen(); network = n } } }  // 换了网络，旧连接不会自己断，重新连
    override fun onBind(i: Intent?) = null
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        Notes.channels(this); post(); starting = false
        if (Kimi.key == null || (!Kimi.always && front)) { stopSelf(); return START_NOT_STICKY }  // 刚切走又回来了，不用提醒
        if (loop == null) {
            listen(); try { cm.registerDefaultNetworkCallback(change) } catch (_: RuntimeException) { }
            scope.launch { snapshotFlow { Kimi.pending.any { it.error != null } }.collect { if (it && !front) Notes.show(this@WatchService, "done", "有一条消息没发出去", "打开 App 重试", 3) } }
            if (!Kimi.always) scope.launch { delay(3 * 3600_000L); stopSelf() }
        }
        return if (Kimi.always) START_STICKY else START_NOT_STICKY
    }
    private fun post() {
        val n = Notes.build(this, if (Kimi.always) "online" else "work", if (!Kimi.always) "基米奈在做事" else if (well) "基米奈在线" else "暂时连不上电脑", if (!Kimi.always) "做完或要你确认时会提醒" else if (well) "有事会告诉你" else "提醒照样会响，连上后补上其他通知", true)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
    }
    private fun listen() {
        loop?.cancel(); loop = scope.launch {
            var pause = 1000L; var rev = ""
            while (isActive) try {
                val d = Kimi.get("/v1/events?after=${Kimi.seen}&rev=$rev&wait=${if (well) 240 else 0}", 275_000); if (!well) { well = true; post() }; pause = 1000
                rev = d.text("rev"); Alarms.set(this@WatchService, d.optJSONArray("alarms").objects()); var end = false
                d.optJSONArray("items").objects().forEach { e -> val k = e.text("kind"); if (k == "done" || k == "fail") { Notes.cancel(this@WatchService, 2); end = true }; if (!front || k == "remind" || k == "info") Notes.event(this@WatchService, k, e.text("title"), e.text("text"), e.text("key")) }
                Kimi.seen = d.optInt("last"); if (end && !Kimi.always) { stopSelf(); return@launch }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                if (e is ApiError && e.code == 401) { Kimi.forget("这台手机没有配对，或已经被移除"); stopSelf(); return@launch }
                if (well && pause > 4000) { well = false; post() }; delay(pause); pause = (pause * 2).coerceAtMost(300_000)
            }
        }
    }
    override fun onDestroy() { scope.cancel(); try { cm.unregisterNetworkCallback(change) } catch (_: RuntimeException) { } }
    companion object {
        private var starting = false; var front = false; private set
        private fun go(c: Context) { try { c.startForegroundService(Intent(c, WatchService::class.java)); starting = true } catch (_: IllegalStateException) { } catch (_: SecurityException) { } }
        /** 还没启动完就叫停，安卓会让 App 崩溃，所以那时只做标记，由它自己退出 */
        private fun halt(c: Context) { if (!starting) c.stopService(Intent(c, WatchService::class.java)) }
        fun leave(c: Context) { front = false; if (Kimi.key != null && !Kimi.always && Kimi.waiting) go(c) }
        fun enter(c: Context) { front = true; keep(c); Notes.cancel(c, 2); Notes.cancel(c, 3) }
        fun keep(c: Context) { if (Kimi.key != null && Kimi.always) go(c) else halt(c) }
    }
}

object Notes {
    private fun nm(c: Context) = c.getSystemService(NotificationManager::class.java)
    fun channels(c: Context) = nm(c).createNotificationChannels(listOf(
        NotificationChannel("online", "保持连接", NotificationManager.IMPORTANCE_MIN), NotificationChannel("work", "正在做事", NotificationManager.IMPORTANCE_LOW), NotificationChannel("ask", "等你确认", NotificationManager.IMPORTANCE_HIGH),
        NotificationChannel("remind", "提醒", NotificationManager.IMPORTANCE_HIGH), NotificationChannel("done", "做完了", NotificationManager.IMPORTANCE_DEFAULT)))
    fun build(c: Context, channel: String, title: String, text: String, stay: Boolean = false): Notification {
        val open = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun b() = Notification.Builder(c, channel).setSmallIcon(R.drawable.notify).setContentTitle(title).setContentIntent(open).setAutoCancel(!stay).setOngoing(stay).setShowWhen(!stay).setColor(0xFF6450D2.toInt())
        return b().setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(b().build()).build()  // 手机设成锁屏隐藏内容时，只显示标题
    }
    fun show(c: Context, channel: String, title: String, text: String, id: Int) { channels(c); nm(c).notify(id, build(c, channel, title, text)) }
    fun cancel(c: Context, id: Int) = nm(c).cancel(id)
    /** 提醒有两条路：电脑发来的和手机自己的闹钟，哪个先到算哪个，不响两次 */
    fun event(c: Context, kind: String, title: String, text: String, key: String) {
        if (kind == "remind" && !Kimi.first(key)) return
        show(c, when (kind) { "ask" -> "ask"; "remind" -> "remind"; else -> "done" }, title, text, when (kind) { "ask" -> 2; "remind", "info" -> key.hashCode() or 0x100; else -> if (title.startsWith("基米奈")) 3 else title.hashCode() or 0x100 })
    }
}

/** 手机自己的闹钟，断网、Tailscale 没开时提醒也会响 */
object Alarms {
    private fun pending(c: Context, key: String, text: String) = PendingIntent.getBroadcast(c, 0, Intent(c, AlarmReceiver::class.java).setData(Uri.parse("kiminai-alarm:$key")).putExtra("text", text), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    fun set(c: Context, l: List<JSONObject>, force: Boolean = false) {
        val now = JSONArray(l).toString(); if (now == Kimi.alarms && !force) return
        val am = c.getSystemService(AlarmManager::class.java); val keys = l.map { it.text("key") }.toSet()
        JSONArray(Kimi.alarms).objects().filter { it.text("key") !in keys }.forEach { am.cancel(pending(c, it.text("key"), "")) }
        l.forEach { a -> val at = a.optLong("at") * 1000; val p = pending(c, a.text("key"), a.text("text")); if (at > System.currentTimeMillis()) { if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p) } }
        Kimi.alarms = now
    }
}
class AlarmReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { val key = i.data?.schemeSpecificPart ?: return; if (Kimi.key != null) Notes.event(c, "remind", "提醒", i.getStringExtra("text") ?: "", key); WatchService.keep(c) } }
/** 手机重启或更新 App 后，重新定好闹钟、连上电脑*/
class BootReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { if (Kimi.key == null) return; Alarms.set(c, JSONArray(Kimi.alarms).objects(), true); WatchService.keep(c) } }
