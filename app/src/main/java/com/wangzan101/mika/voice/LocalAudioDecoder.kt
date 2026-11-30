package com.wangzan101.mika.voice

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * 将工作区常见音频格式（WAV / M4A / MP3 / OGG / AAC / FLAC）解码并重采样为 16kHz 单声道 PCM16，
 * 供本地 SenseVoice / Silero VAD 直接推理。
 */
internal object LocalAudioDecoder {
    /** 将任意采样率的单声道 PCM16 线性重采样为 16kHz。 */
    fun resampleMono16k(samples: ShortArray, srcRate: Int): ShortArray {
        if (srcRate <= 0 || samples.isEmpty()) return ShortArray(0)
        if (srcRate == Wav.RATE) return samples
        val ratio = srcRate.toDouble() / Wav.RATE.toDouble()
        val outLen = (samples.size / ratio).roundToInt().coerceAtLeast(1)
        val out = ShortArray(outLen)
        val last = samples.size - 1
        for (i in 0 until outLen) {
            val pos = i * ratio
            val idx = pos.toInt().coerceIn(0, last)
            val next = (idx + 1).coerceAtMost(last)
            val frac = pos - idx
            val interpolated = samples[idx] * (1.0 - frac) + samples[next] * frac
            out[i] = interpolated.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    fun decodeToPcm16k(context: Context, audioBytes: ByteArray, fileName: String): ShortArray? {
        Wav.decodePcm16(audioBytes)?.let { (pcm, rate) ->
            return resampleMono16k(pcm, rate)
        }
        val ext = fileName.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }
        val suffix = if (ext.isNotEmpty()) ".$ext" else ".bin"
        val tempFile = File.createTempFile("mika_asr_", suffix, context.cacheDir)
        var extractor: MediaExtractor? = null
        var codec: MediaCodec? = null
        try {
            tempFile.writeBytes(audioBytes)
            extractor = MediaExtractor().apply { setDataSource(tempFile.absolutePath) }
            val trackIndex = (0 until extractor.trackCount).firstOrNull { i ->
                extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return null
            extractor.selectTrack(trackIndex)
            val format = extractor.getTrackFormat(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }
            val decoded = ArrayList<Short>(sampleRate * 10)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val read = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (read < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val slice = outBuf.duplicate().apply {
                                position(info.offset)
                                limit(info.offset + info.size)
                                order(ByteOrder.LITTLE_ENDIAN)
                            }
                            val ch = channels.coerceAtLeast(1)
                            val frameBytes = ch * 2
                            val frames = info.size / frameBytes
                            for (f in 0 until frames) {
                                var sum = 0
                                for (c in 0 until ch) sum += slice.short.toInt()
                                decoded.add((sum / ch).toShort())
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }
            return resampleMono16k(decoded.toShortArray(), sampleRate)
        } catch (_: Throwable) {
            return null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor?.release() }
            tempFile.delete()
        }
    }
}
