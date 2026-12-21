package com.jack.youtuberadio.recording

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordingState(
    val isRecording: Boolean = false,
    val isSaving: Boolean = false,
    val title: String = "",
    val startedAt: Long = 0L,
    val bytes: Long = 0L,
    val lastSavedPath: String? = null,
    val error: String? = null,
)

/**
 * Records exactly what the player outputs. A [TeeAudioProcessor] in the player's audio chain hands
 * every decoded PCM buffer to [sink]; while a recording is active those buffers are written to a WAV
 * file, which is converted to AAC (.m4a) with Media3 Transformer when the recording stops.
 * Works for every source: YouTube live, YouTube videos and internet radio.
 */
@OptIn(UnstableApi::class)
object StreamRecorder {

    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private val lock = Any()
    private var sampleRate = 44_100
    private var channels = 2
    private var pcmEncoding = C.ENCODING_PCM_16BIT

    private var wavFile: File? = null
    private var out: BufferedOutputStream? = null
    private var dataBytes = 0L
    private var wavSampleRate = 0
    private var wavChannels = 0
    private var wavEncoding = 0
    private var lastUiUpdate = 0L

    val sink = object : TeeAudioProcessor.AudioBufferSink {
        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            synchronized(lock) {
                sampleRate = sampleRateHz
                channels = channelCount
                pcmEncoding = encoding
            }
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            synchronized(lock) {
                val o = out ?: return
                if (dataBytes == 0L) {
                    wavSampleRate = sampleRate
                    wavChannels = channels
                    wavEncoding = pcmEncoding
                }
                // Ignore buffers of a different format (e.g. after switching station mid-recording).
                if (sampleRate != wavSampleRate || channels != wavChannels || pcmEncoding != wavEncoding) return
                if (pcmEncoding != C.ENCODING_PCM_16BIT && pcmEncoding != C.ENCODING_PCM_FLOAT) return
                val n = buffer.remaining()
                if (n <= 0) return
                val bytes = ByteArray(n)
                buffer.duplicate().get(bytes)
                runCatching { o.write(bytes) }
                dataBytes += n
                val now = System.currentTimeMillis()
                if (now - lastUiUpdate > 1000) {
                    lastUiUpdate = now
                    val size = dataBytes
                    _state.update { it.copy(bytes = size) }
                }
            }
        }
    }

    fun start(context: Context, title: String) {
        synchronized(lock) {
            if (out != null) return
            val dir = File(context.cacheDir, "rec").apply { mkdirs() }
            val file = File(dir, "rec_${System.currentTimeMillis()}.wav")
            val stream = BufferedOutputStream(FileOutputStream(file), 256 * 1024)
            stream.write(ByteArray(44)) // header placeholder, filled in on stop
            wavFile = file
            out = stream
            dataBytes = 0L
        }
        _state.value = RecordingState(
            isRecording = true,
            title = title,
            startedAt = System.currentTimeMillis(),
        )
    }

    /** Stops recording and converts the result to .m4a. Must be called on the main thread. */
    fun stop(context: Context, onSaved: () -> Unit = {}) {
        val file: File
        val written: Long
        synchronized(lock) {
            val o = out ?: return
            runCatching { o.flush(); o.close() }
            out = null
            file = wavFile ?: return
            written = dataBytes
            wavFile = null
            if (written > 0) writeWavHeader(file, written, wavSampleRate, wavChannels, wavEncoding)
        }
        val title = _state.value.title
        if (written <= 0) {
            file.delete()
            _state.update { it.copy(isRecording = false, error = "No audio was captured. Start playback first.") }
            return
        }
        _state.update { it.copy(isRecording = false, isSaving = true, error = null) }

        val target = File(recordingsDir(context), "${safeName(title)} ${timestamp()}.m4a")
        val transformer = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    file.delete()
                    exportToMusic(context, target)
                    _state.update { it.copy(isSaving = false, lastSavedPath = target.absolutePath) }
                    onSaved()
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    // Keep the WAV so nothing is lost.
                    target.delete()
                    val wavTarget = File(recordingsDir(context), "${safeName(title)} ${timestamp()}.wav")
                    val moved = file.renameTo(wavTarget) || runCatching {
                        file.copyTo(wavTarget, overwrite = true)
                        file.delete()
                        true
                    }.getOrDefault(false)
                    if (moved) exportToMusic(context, wavTarget)
                    _state.update {
                        it.copy(
                            isSaving = false,
                            lastSavedPath = if (moved) wavTarget.absolutePath else null,
                        )
                    }
                    onSaved()
                }
            })
            .build()
        runCatching {
            transformer.start(MediaItem.fromUri(Uri.fromFile(file)), target.absolutePath)
        }.onFailure { err ->
            _state.update { it.copy(isSaving = false, error = err.localizedMessage) }
        }
    }

    fun clearError() = _state.update { it.copy(error = null) }

    fun recordingsDir(context: Context): File {
        val root = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        return File(root, "Recordings").apply { mkdirs() }
    }

    /** Also copies the recording to the public Music/YouTube Radio folder so other apps see it. */
    private fun exportToMusic(context: Context, file: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Audio.Media.MIME_TYPE, if (file.extension == "wav") "audio/wav" else "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/YouTube Radio")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values) ?: return
            resolver.openOutputStream(uri)?.use { os -> file.inputStream().use { it.copyTo(os) } }
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
    }

    private fun writeWavHeader(file: File, dataLen: Long, rate: Int, ch: Int, enc: Int) {
        val isFloat = enc == C.ENCODING_PCM_FLOAT
        val bits = if (isFloat) 32 else 16
        val blockAlign = ch * bits / 8
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt((36 + dataLen).coerceAtMost(0xFFFFFFFFL).toInt())
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort((if (isFloat) 3 else 1).toShort())
            putShort(ch.toShort())
            putInt(rate)
            putInt(rate * blockAlign)
            putShort(blockAlign.toShort())
            putShort(bits.toShort())
            put("data".toByteArray())
            putInt(dataLen.coerceAtMost(0xFFFFFFFFL).toInt())
        }
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header.array())
        }
    }

    private fun safeName(title: String) =
        title.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), " ").trim().take(60).ifBlank { "Recording" }

    private fun timestamp() = SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.US).format(Date())
}
