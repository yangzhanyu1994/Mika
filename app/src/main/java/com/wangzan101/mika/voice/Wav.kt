package com.wangzan101.mika.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 把 16 位单声道 PCM 包成标准 WAV(44 字节头 + 小端数据),给服务商的转文字接口上传用。 */
object Wav {
    const val RATE = 16_000
    private const val HEADER = 44

    fun encode(pcm16: ShortArray, rate: Int = RATE): ByteArray {
        val buf = header(pcm16.size * 2, rate)
        for (s in pcm16) buf.putShort(s)
        return buf.array()
    }

    internal fun encode(pcm16: ByteArray, rate: Int): ByteArray {
        require(pcm16.size % 2 == 0)
        return header(pcm16.size, rate).put(pcm16).array()
    }

    private fun header(dataSize: Int, rate: Int): ByteBuffer {
        val buf = ByteBuffer.allocate(HEADER + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataSize)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16)              // fmt 块长度
        buf.putShort(1)             // PCM
        buf.putShort(1)             // 单声道
        buf.putInt(rate)
        buf.putInt(rate * 2)        // 每秒字节数 = 采样率 × 声道 × 2 字节
        buf.putShort(2)             // 块对齐
        buf.putShort(16)            // 位深
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataSize)
        return buf
    }

    /** 一段全零的静音 WAV,用来试探某个模型能不能转文字(不需要真录音)。 */
    fun silence(ms: Int, rate: Int = RATE): ByteArray = encode(ShortArray(rate * ms / 1000), rate)

    /** 解析标准 16-bit PCM WAV，多声道自动混缩为单声道，返回 `(单声道 PCM16, 采样率)`。 */
    fun decodePcm16(wav: ByteArray): Pair<ShortArray, Int>? {
        if (wav.size < HEADER) return null
        if (wav[0] != 'R'.code.toByte() || wav[1] != 'I'.code.toByte() || wav[2] != 'F'.code.toByte() || wav[3] != 'F'.code.toByte()) return null
        if (wav[8] != 'W'.code.toByte() || wav[9] != 'A'.code.toByte() || wav[10] != 'V'.code.toByte() || wav[11] != 'E'.code.toByte()) return null
        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var channels = 0
        var sampleRate = 0
        var bitsPerSample = 0
        var audioFormat = 0
        var dataOffset = -1
        var dataSize = 0
        while (pos + 8 <= wav.size) {
            val id0 = wav[pos].toInt() and 0xFF
            val id1 = wav[pos + 1].toInt() and 0xFF
            val id2 = wav[pos + 2].toInt() and 0xFF
            val id3 = wav[pos + 3].toInt() and 0xFF
            val size = buf.getInt(pos + 4)
            if (size < 0 || pos + 8L + size > wav.size) break
            val bodyStart = pos + 8
            if (id0 == 'f'.code && id1 == 'm'.code && id2 == 't'.code && id3 == ' '.code && size >= 16) {
                audioFormat = buf.getShort(bodyStart).toInt() and 0xFFFF
                channels = buf.getShort(bodyStart + 2).toInt() and 0xFFFF
                sampleRate = buf.getInt(bodyStart + 4)
                bitsPerSample = buf.getShort(bodyStart + 14).toInt() and 0xFFFF
            } else if (id0 == 'd'.code && id1 == 'a'.code && id2 == 't'.code && id3 == 'a'.code) {
                dataOffset = bodyStart
                dataSize = size
                break
            }
            val padded = if (size % 2 == 1) size + 1 else size
            pos = bodyStart + padded
        }
        if (audioFormat != 1 || bitsPerSample != 16 || channels <= 0 || sampleRate <= 0 || dataOffset < 0) return null
        val frameBytes = channels * 2
        val frameCount = dataSize / frameBytes
        if (frameCount <= 0) return ShortArray(0) to sampleRate
        val out = ShortArray(frameCount)
        if (channels == 1) {
            for (i in 0 until frameCount) {
                out[i] = buf.getShort(dataOffset + i * 2)
            }
        } else {
            for (i in 0 until frameCount) {
                var sum = 0
                val base = dataOffset + i * frameBytes
                for (ch in 0 until channels) {
                    sum += buf.getShort(base + ch * 2).toInt()
                }
                out[i] = (sum / channels).toShort()
            }
        }
        return out to sampleRate
    }
}
