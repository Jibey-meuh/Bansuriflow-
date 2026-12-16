package com.bansuriflow.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.bansuriflow.core.Fingering
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Vos enregistrements de chaque note, rangés sur le téléphone (un petit fichier par note). */
class SampleStore(context: Context) {
    private val dir = File(context.filesDir, "samples").apply { mkdirs() }
    private val cache = HashMap<String, FloatArray?>()

    fun key(f: Fingering) = "${f.swara.name}_${f.octave}"
    private fun file(key: String) = File(dir, "$key.f32")

    fun has(f: Fingering) = file(key(f)).exists()

    fun delete(f: Fingering) { file(key(f)).delete(); cache.remove(key(f)) }

    fun load(key: String): FloatArray? = cache.getOrPut(key) {
        val file = file(key)
        if (!file.exists()) null else {
            val bb = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            FloatArray(bb.remaining() / 4) { bb.float }
        }
    }

    /**
     * Enregistre 10,5 s au micro, garde la note à partir de son attaque (10 s max), et règle le volume.
     * Renvoie un message d'erreur, ou null si tout va bien.
     */
    @SuppressLint("MissingPermission")
    suspend fun record(f: Fingering): String? = withContext(Dispatchers.IO) {
        val sr = AudioOut.SAMPLE_RATE
        val total = (sr * 10.5).toInt()
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val rec = AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT, maxOf(minBuf, 8192 * 4))
        val data = FloatArray(total)
        try {
            rec.startRecording()
            var read = 0
            while (read < total) {
                val r = rec.read(data, read, minOf(4096, total - read), AudioRecord.READ_BLOCKING)
                if (r < 0) return@withContext "Micro indisponible"
                read += r
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
        val peak = data.maxOf { abs(it) }
        if (peak < 0.02f) return@withContext "Son trop faible : jouez la note plus près du téléphone."
        val start = (data.indexOfFirst { abs(it) > peak * 0.2f } - sr / 100).coerceAtLeast(0)
        val len = minOf(sr * 10, data.size - start)
        if (len < sr / 2) return@withContext "Note trop courte : commencez à jouer juste après avoir touché le bouton, et tenez-la 10 secondes."
        val gain = 0.7f / peak
        val fade = sr / 200
        val out = FloatArray(len) { i ->
            val env = if (i < fade) i.toFloat() / fade else if (i > len - fade * 4) (len - i).toFloat() / (fade * 4) else 1f
            data[start + i] * gain * env
        }
        val bb = ByteBuffer.allocate(out.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        out.forEach { bb.putFloat(it) }
        file(key(f)).writeBytes(bb.array())
        cache.remove(key(f))
        null
    }
}
