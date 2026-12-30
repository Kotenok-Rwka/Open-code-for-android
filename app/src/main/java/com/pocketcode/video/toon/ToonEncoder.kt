package com.pocketcode.video.toon

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Собирает MP4 без ffmpeg: кадры рисуются в Bitmap, кодируются в H.264, звук в AAC, потом всё склеивается.
 * Видео и звук кодируются в отдельные временные файлы, чтобы не возиться с порядком кусков при записи.
 */
class ToonEncoder(
    private val w: Int,
    private val h: Int,
    private val fps: Int,
    /** Битрейт видео: текст и плоские цвета на 720p требуют больше 3 Мбит/с, иначе кадр «мылит». */
    private val bitrate: Int = 4_500_000,
) {
    private class Sink(val codec: MediaCodec, val muxer: MediaMuxer) {
        var track = -1
        var started = false
        var done = false
        val info = MediaCodec.BufferInfo()

        /** Забирает готовые куски из кодека. Возвращает true, когда кодек сообщил о конце потока. */
        fun drain(timeoutUs: Long): Boolean {
            while (true) {
                val i = codec.dequeueOutputBuffer(info, timeoutUs)
                when {
                    i == MediaCodec.INFO_TRY_AGAIN_LATER -> return done
                    i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!started) {
                            track = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            started = true
                        }
                    }
                    i >= 0 -> {
                        val buf = codec.getOutputBuffer(i)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && buf != null && started) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(track, buf, info)
                        }
                        codec.releaseOutputBuffer(i, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            done = true
                            return true
                        }
                    }
                }
            }
        }

        fun nextInput(): Int {
            while (true) {
                val i = codec.dequeueInputBuffer(10_000)
                if (i >= 0) return i
                drain(0)
            }
        }

        fun finish() {
            var guard = 0
            while (!done && guard < 500) {
                drain(10_000)
                guard++
            }
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }

        fun abort() {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { muxer.release() }
        }
    }

    /** Рисует [frames] кадров; [draw] получает номер кадра и холст размером w×h. */
    fun encodeVideo(out: File, frames: Int, draw: (Int, Canvas) -> Unit, progress: (Float) -> Unit, cancelled: () -> Boolean) {
        val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val sink = Sink(codec, MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4))
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val argb = IntArray(w * h)
            val yuv = ByteArray(YuvConvert.size(w, h))
            for (n in 0 until frames) {
                if (cancelled()) throw java.util.concurrent.CancellationException("Отменено")
                draw(n, canvas)
                bmp.getPixels(argb, 0, w, 0, 0, w, h)
                YuvConvert.toI420(argb, w, h, yuv)
                val idx = sink.nextInput()
                val pts = n * 1_000_000L / fps
                feedFrame(codec, idx, yuv, pts)
                sink.drain(0)
                if (n % 5 == 0) progress(n.toFloat() / frames)
            }
            val idx = sink.nextInput()
            codec.queueInputBuffer(idx, 0, 0, frames * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            sink.finish()
            bmp.recycle()
        } catch (e: Throwable) {
            sink.abort()
            throw e
        }
    }

    private fun feedFrame(codec: MediaCodec, idx: Int, i420: ByteArray, pts: Long) {
        val img = codec.getInputImage(idx)
        if (img != null) {
            val planes = img.planes
            val ySize = w * h
            val cSize = (w / 2) * (h / 2)
            copyPlane(planes[0], i420, 0, w, h)
            if (planes.size >= 3) {
                copyPlane(planes[1], i420, ySize, w / 2, h / 2)
                copyPlane(planes[2], i420, ySize + cSize, w / 2, h / 2)
            } else if (planes.size == 2) {
                // Полуплоскостной NV12 (частый случай на телефонах): U и V в одной плоскости вперемешку.
                // Порядок U/V по Image API не определить; NV21 даст зеркальные цвета, но не упадёт.
                val pl = planes[1]
                val buf = pl.buffer
                val rs = pl.rowStride
                val ps = pl.pixelStride
                for (r in 0 until h / 2) {
                    for (cx in 0 until w / 2) {
                        val at = r * rs + cx * ps
                        if (at < buf.limit()) buf.put(at, i420[ySize + r * (w / 2) + cx])
                        if (ps >= 2 && at + 1 < buf.limit()) buf.put(at + 1, i420[ySize + cSize + r * (w / 2) + cx])
                    }
                }
            }
            codec.queueInputBuffer(idx, 0, i420.size, pts, 0)
            return
        }
        val buf = codec.getInputBuffer(idx) ?: throw IllegalStateException("Кодек не дал буфер для кадра")
        buf.clear()
        buf.put(i420)
        codec.queueInputBuffer(idx, 0, i420.size, pts, 0)
    }

    /** Копирует плоскость с учётом rowStride/pixelStride: буфер кодека обычно шире картинки. */
    private fun copyPlane(pl: android.media.Image.Plane, src: ByteArray, srcOffset: Int, pw: Int, ph: Int) {
        val buf = pl.buffer
        val rs = pl.rowStride
        val ps = pl.pixelStride
        for (r in 0 until ph) {
            val row = r * rs
            val sRow = srcOffset + r * pw
            for (cx in 0 until pw) {
                val at = row + cx * ps
                if (at < buf.limit()) buf.put(at, src[sRow + cx])
            }
        }
    }

    /** Кодирует звук (моно 16 бит) в AAC внутри m4a. */
    fun encodeAudio(out: File, samples: ShortArray, rate: Int, cancelled: () -> Boolean) {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val sink = Sink(codec, MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4))
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            var pos = 0
            while (pos < samples.size) {
                if (cancelled()) throw java.util.concurrent.CancellationException("Отменено")
                val idx = sink.nextInput()
                val buf = codec.getInputBuffer(idx) ?: throw IllegalStateException("Кодек не дал буфер для звука")
                buf.clear()
                val n = minOf(samples.size - pos, buf.capacity() / 2)
                val bb = buf.order(java.nio.ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until n) bb.putShort(samples[pos + i])
                codec.queueInputBuffer(idx, 0, n * 2, pos * 1_000_000L / rate, 0)
                pos += n
                sink.drain(0)
            }
            val idx = sink.nextInput()
            codec.queueInputBuffer(idx, 0, 0, samples.size * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            sink.finish()
        } catch (e: Throwable) {
            sink.abort()
            throw e
        }
    }

    /** Склеивает видеодорожку из одного файла и звук из другого в готовый MP4. */
    fun mux(video: File, audio: File?, out: File) {
        val vx = MediaExtractor().apply { setDataSource(video.absolutePath) }
        val ax = audio?.let { MediaExtractor().apply { setDataSource(it.absolutePath) } }
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            val vt = firstTrack(vx, "video/") ?: throw IllegalStateException("В видеофайле нет дорожки")
            vx.selectTrack(vt)
            val vFormat = vx.getTrackFormat(vt)
            val vTrack = muxer.addTrack(vFormat)
            // Поворот из склеенного видео переносим в итоговый файл: без него вертикальные сцены
            // с поворотом 90° проигрываются боком.
            rotation(vFormat)?.let { if (it != 0) muxer.setOrientationHint(it) }
            var aTrack = -1
            if (ax != null) {
                val at = firstTrack(ax, "audio/")
                if (at != null) {
                    ax.selectTrack(at)
                    aTrack = muxer.addTrack(ax.getTrackFormat(at))
                }
            }
            muxer.start()
            started = true
            val buf = ByteBuffer.allocate(2 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val vTime = vx.sampleTime
                val aTime = if (aTrack >= 0 && ax != null) ax.sampleTime else -1L
                if (vTime < 0 && aTime < 0) break
                val useVideo = vTime >= 0 && (aTime < 0 || vTime <= aTime)
                val src = if (useVideo) vx else ax!!
                buf.clear()
                val size = src.readSampleData(buf, 0)
                if (size < 0) {
                    // дорожка кончилась раньше времени: пропускаем её дальше
                    if (useVideo) break else { src.advance(); continue }
                }
                val flags = if (src.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, src.sampleTime, flags)
                muxer.writeSampleData(if (useVideo) vTrack else aTrack, buf, info)
                src.advance()
            }
        } finally {
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            vx.release()
            ax?.release()
        }
    }

    private fun rotation(fmt: MediaFormat): Int? =
        if (fmt.containsKey(MediaFormat.KEY_ROTATION)) runCatching { fmt.getInteger(MediaFormat.KEY_ROTATION) }.getOrNull() else null

    private fun firstTrack(x: MediaExtractor, prefix: String): Int? {
        for (i in 0 until x.trackCount) {
            if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true) return i
        }
        return null
    }
}

/**
 * Склейка сцен, нарисованных нейросетью, в один MP4 без перекодирования и без ffmpeg.
 * Каждая сцена обрезается по своей длительности, чтобы картинка совпадала с голосом.
 */
object ToonVideoJoin {
    private fun rotOf(fmt: MediaFormat): Int =
        if (fmt.containsKey(MediaFormat.KEY_ROTATION)) runCatching { fmt.getInteger(MediaFormat.KEY_ROTATION) }.getOrDefault(0) else 0

    fun concat(clips: List<File>, segSeconds: List<Double>, out: File) {
        require(clips.isNotEmpty()) { "Нет сцен для склейки" }
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        var firstFormat: MediaFormat? = null
        var firstRot = 0
        val extractors = ArrayList<MediaExtractor>()
        try {
            var videoTrack = -1
            var offsetUs = 0L
            val buf = ByteBuffer.allocate(8 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            for ((i, clip) in clips.withIndex()) {
                val ex = MediaExtractor().apply { setDataSource(clip.absolutePath) }
                extractors += ex
                val track = (0 until ex.trackCount).firstOrNull {
                    ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                } ?: throw IllegalStateException("В сцене ${i + 1} нет видео: ${clip.name}")
                val fmt = ex.getTrackFormat(track)
                val rot = rotOf(fmt)
                val first = firstFormat
                if (first == null) {
                    firstFormat = fmt
                    firstRot = rot
                    videoTrack = muxer.addTrack(fmt)
                    if (rot != 0) muxer.setOrientationHint(rot)
                    muxer.start()
                    started = true
                } else {
                    val w = fmt.getInteger(MediaFormat.KEY_WIDTH)
                    val h = fmt.getInteger(MediaFormat.KEY_HEIGHT)
                    val w0 = first.getInteger(MediaFormat.KEY_WIDTH)
                    val h0 = first.getInteger(MediaFormat.KEY_HEIGHT)
                    val mime = fmt.getString(MediaFormat.KEY_MIME)
                    val mime0 = first.getString(MediaFormat.KEY_MIME)
                    // Без перекодирования нельзя смешать кадры разного размера, кодека или поворота.
                    if (w != w0 || h != h0 || mime != mime0 || rot != firstRot) {
                        throw IllegalStateException(
                            "Сцены получились разного формата (${w}×${h}, ${mime ?: "?"}, поворот $rot° вместо ${w0}×${h0}, ${mime0 ?: "?"}, поворот $firstRot°). " +
                                "Нейросеть вернула разный формат: повторите или выберите другую модель.",
                        )
                    }
                }
                ex.selectTrack(track)
                val needSec = segSeconds.getOrNull(i) ?: Double.MAX_VALUE
                val segUs = if (needSec >= Double.MAX_VALUE / 2) Long.MAX_VALUE else (needSec.coerceAtLeast(0.1) * 1_000_000.0).toLong()
                var firstTs = -1L
                var written = 0
                while (true) {
                    val ts = ex.sampleTime
                    if (ts < 0) break
                    if (firstTs < 0) firstTs = ts
                    val rel = ts - firstTs
                    if (rel >= segUs) break
                    buf.clear()
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0) break
                    info.set(0, size, offsetUs + rel, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(videoTrack, buf, info)
                    ex.advance()
                    written++
                }
                if (written == 0) throw IllegalStateException("Сцена ${i + 1} пустая: в файле нет кадров (${clip.name})")
                // Сдвиг ведём по длине сцены в раскладке, а не по длине файла: голос и субтитры
                // рассчитаны на сцену целиком. Если сервис вернул файл короче, кадр просто стоит до конца сцены.
                offsetUs += segUs.coerceAtMost(3_600_000_000L)
            }
        } finally {
            if (started) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            extractors.forEach { runCatching { it.release() } }
        }
    }
}
