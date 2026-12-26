package app.kiminai

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/** 点了才念。电脑边合成边传，先攒 1.5 秒再放；没跟上就停下重新攒，不会一顿一顿。听过的存在手机里，再点马上放 */
object Voice {
    var at by mutableStateOf<String?>(null); private set      // 正在念哪一条
    var sounding by mutableStateOf(false); private set        // 已经出声；false 是还在准备
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate); private var job: Job? = null
    fun key(conv: String?, i: Item) = "${conv ?: ""}-${i.id}-${i.text.hashCode()}"
    fun toggle(c: Context, conv: String?, i: Item) { val k = key(conv, i); if (at == k) { stop(); return }; stop(); at = k; sounding = false
        job = scope.launch { try { play(c.applicationContext, k, "/v1/say?conv=${conv ?: ""}&id=${i.id}") } catch (e: CancellationException) { throw e } catch (e: Exception) { Kimi.notice = Notice(Kimi.why(e)) } finally { if (at == k) { at = null; sounding = false } } } }
    fun stop() { job?.cancel(); job = null; at = null; sounding = false }

    private class Feed(val file: File) { @Volatile var rate = 0; @Volatile var size = 0L; @Volatile var ended = false }
    private suspend fun play(c: Context, k: String, path: String) = coroutineScope {
        val dir = File(c.cacheDir, "voice").apply { mkdirs() }; val old = dir.listFiles().orEmpty().firstOrNull { it.name.startsWith("$k.") && it.name.endsWith(".pcm") }; val f: Feed
        if (old != null) { old.setLastModified(System.currentTimeMillis()); f = Feed(old).apply { rate = old.name.split(".")[1].toInt(); size = old.length(); ended = true } }
        else {
            dir.listFiles().orEmpty().filter { it.name.endsWith(".part") }.forEach { it.delete() }; dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(20).forEach { it.delete() }
            f = Feed(File(dir, "$k.part"))
            launch { Kimi.stream(path) { r, input -> f.rate = r; f.file.outputStream().use { o -> val b = ByteArray(16384); while (true) { val n = input.read(b); if (n < 0) break; o.write(b, 0, n); f.size += n } } }; f.ended = true }
        }
        val am = c.getSystemService(AudioManager::class.java); val me = coroutineContext[Job]!!; val attr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(attr).setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) me.cancel() }.build()
        val noisy = object : BroadcastReceiver() { override fun onReceive(x: Context, i: Intent) { me.cancel() } }  // 拔了耳机就停，不突然外放
        while (!f.ended && f.size < f.rate * 3L || f.rate == 0) delay(40)
        am.requestAudioFocus(focus); val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY); if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED) else c.registerReceiver(noisy, filter)
        val fmt = AudioFormat.Builder().setSampleRate(f.rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val t = AudioTrack.Builder().setAudioAttributes(attr).setAudioFormat(fmt).setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(maxOf(f.rate, AudioTrack.getMinBufferSize(f.rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2)).build()
        try {
            t.play(); sounding = true
            withContext(Dispatchers.IO) { RandomAccessFile(f.file, "r").use { r ->
                val b = ByteArray(9600); var done = 0L
                while (isActive) {
                    val left = f.size - done
                    if (left < 2) { if (f.ended && f.size - done < 2) break; while (isActive && !f.ended && f.size - done < f.rate * 3L) delay(40); continue }
                    val n = r.read(b, 0, minOf(b.size.toLong(), left).toInt() and 1.inv()); var w = 0
                    while (isActive && w < n) { val x = t.write(b, w, n - w, AudioTrack.WRITE_NON_BLOCKING); if (x < 0) throw java.io.IOException("放不出声音"); if (x == 0) delay(20); w += x }
                    done += n
                }
                val left = done / 2 - (t.playbackHeadPosition.toLong() and 0xffffffffL); t.stop(); delay(left.coerceAtLeast(0) * 1000 / f.rate + 120)  // 等最后一点放完
            } }
        } finally { try { t.pause(); t.flush() } catch (_: IllegalStateException) { }; t.release(); c.unregisterReceiver(noisy); am.abandonAudioFocusRequest(focus); if (f.ended && old == null) f.file.renameTo(File(dir, "$k.${f.rate}.pcm")) }
    }
}
