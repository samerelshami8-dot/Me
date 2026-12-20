package com.jack.youtuberadio.recording

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jack.youtuberadio.MainActivity
import com.jack.youtuberadio.R
import com.jack.youtuberadio.radio.YouTubeRadioExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordingState(
    val isRecording: Boolean = false,
    val title: String = "",
    val startedAt: Long = 0L,
    val bytes: Long = 0L,
    val filePath: String? = null,
    val error: String? = null,
)

/**
 * Records the currently playing stream to a file in the app's Music/Recordings folder.
 * Live streams (HLS) are captured segment by segment into a .ts file; regular videos are
 * downloaded as their audio track.
 */
class RecordingService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val url = intent.getStringExtra(EXTRA_URL)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "Recording"
                val isHls = intent.getBooleanExtra(EXTRA_HLS, false)
                val ext = intent.getStringExtra(EXTRA_EXT) ?: "m4a"
                if (url.isNullOrBlank() || job?.isActive == true) {
                    if (job?.isActive != true) stopSelf()
                    return START_NOT_STICKY
                }
                startInForeground(title)
                begin(url, title, isHls, ext)
            }
            ACTION_STOP -> finish()
            else -> if (job?.isActive != true) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(title: String) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.recording_channel),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(getString(R.string.recording_notification, title))
            .setOngoing(true)
            .setUsesChronometer(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.stop_recording), stopIntent)
            .build()

        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
    }

    private fun begin(url: String, title: String, isHls: Boolean, ext: String) {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val safeTitle = title.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), " ").trim().take(60).ifBlank { "Recording" }
        val out = File(recordingsDir(this), "$safeTitle $stamp.$ext")

        _state.value = RecordingState(
            isRecording = true,
            title = title,
            startedAt = System.currentTimeMillis(),
            filePath = out.absolutePath,
        )

        job = scope.launch {
            var error: String? = null
            try {
                if (isHls) recordHls(url, out) else recordProgressive(url, out)
            } catch (e: CancellationException) {
                // stopped by the user
            } catch (e: Exception) {
                error = e.localizedMessage ?: e.javaClass.simpleName
            } finally {
                if (out.exists() && out.length() == 0L) out.delete()
                _state.update { it.copy(isRecording = false, error = error, bytes = out.length()) }
                ServiceCompat.stopForeground(this@RecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun finish() {
        job?.cancel()
        if (job == null) stopSelf()
    }

    private fun fetchText(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", YouTubeRadioExtractor.USER_AGENT).build()
        YouTubeRadioExtractor.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body.string()
        }
    }

    private fun fetchBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", YouTubeRadioExtractor.USER_AGENT).build()
        YouTubeRadioExtractor.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body.bytes()
        }
    }

    /** Picks the audio-only rendition if there is one, otherwise the lowest-bandwidth variant. */
    private fun pickMediaPlaylist(masterUrl: String): String {
        val text = fetchText(masterUrl)
        if (!text.contains("#EXT-X-STREAM-INF")) return masterUrl
        val base = masterUrl.toHttpUrl()

        Regex("#EXT-X-MEDIA:[^\\n]*TYPE=AUDIO[^\\n]*URI=\"([^\"]+)\"").find(text)?.let { m ->
            return base.resolve(m.groupValues[1])?.toString() ?: m.groupValues[1]
        }

        val lines = text.lines().map { it.trim() }
        var best: Pair<Long, String>? = null
        lines.forEachIndexed { i, line ->
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bw = Regex("BANDWIDTH=(\\d+)").find(line)?.groupValues?.get(1)?.toLongOrNull() ?: Long.MAX_VALUE
                val uri = lines.drop(i + 1).firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                if (uri != null && (best == null || bw < best!!.first)) best = bw to uri
            }
        }
        val uri = best?.second ?: return masterUrl
        return base.resolve(uri)?.toString() ?: uri
    }

    private suspend fun recordHls(masterUrl: String, out: File) {
        val mediaUrl = pickMediaPlaylist(masterUrl)
        val base = mediaUrl.toHttpUrl()
        var lastSeq = -1L
        var failures = 0

        FileOutputStream(out, true).use { fos ->
            while (currentCoroutineContext().isActive) {
                val text = try {
                    fetchText(mediaUrl).also { failures = 0 }
                } catch (e: IOException) {
                    if (++failures > 5) throw e
                    delay(2_000)
                    continue
                }
                var seq = Regex("#EXT-X-MEDIA-SEQUENCE:(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val target = Regex("#EXT-X-TARGETDURATION:(\\d+)").find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 5L

                for (raw in text.lines()) {
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) continue
                    if (seq > lastSeq) {
                        currentCoroutineContext().ensureActive()
                        val segUrl = base.resolve(line)?.toString() ?: line
                        val bytes = runCatching { fetchBytes(segUrl) }.getOrNull()
                        if (bytes != null) {
                            fos.write(bytes)
                            fos.flush()
                            _state.update { it.copy(bytes = out.length()) }
                        }
                        lastSeq = seq
                    }
                    seq++
                }
                if (text.contains("#EXT-X-ENDLIST")) break
                delay((target * 1000 / 2).coerceIn(1_000, 5_000))
            }
        }
    }

    private suspend fun recordProgressive(url: String, out: File) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", YouTubeRadioExtractor.USER_AGENT)
            .header("Range", "bytes=0-")
            .build()
        YouTubeRadioExtractor.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val input = r.body.byteStream()
            FileOutputStream(out).use { fos ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buf)
                    if (n < 0) break
                    fos.write(buf, 0, n)
                    total += n
                    if (total % (512 * 1024) < n) _state.update { it.copy(bytes = total) }
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.jack.youtuberadio.RECORD_START"
        private const val ACTION_STOP = "com.jack.youtuberadio.RECORD_STOP"
        private const val EXTRA_URL = "url"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_HLS = "hls"
        private const val EXTRA_EXT = "ext"
        private const val CHANNEL_ID = "recordings"
        private const val NOTIFICATION_ID = 4201

        private val _state = MutableStateFlow(RecordingState())
        val state: StateFlow<RecordingState> = _state.asStateFlow()

        fun start(context: Context, url: String, title: String, isHls: Boolean, ext: String) {
            val intent = Intent(context, RecordingService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_HLS, isHls)
                .putExtra(EXTRA_EXT, ext)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, RecordingService::class.java).setAction(ACTION_STOP))
            }
        }

        fun recordingsDir(context: Context): File {
            val root = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            return File(root, "Recordings").apply { mkdirs() }
        }
    }
}
