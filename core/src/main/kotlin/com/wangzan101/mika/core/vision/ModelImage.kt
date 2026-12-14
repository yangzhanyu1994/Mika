package com.wangzan101.mika.core.vision

import com.wangzan101.mika.core.model.Part
import kotlinx.coroutines.CancellationException
import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 发给任何模型的图片(主模型的读屏、截图、回看,看图模型,核查器)都按这一种编码:
 * JPEG,长边不超过 [MAX_SIDE],质量 [QUALITY]。全分辨率 PNG 一张要几千 token、上 MB,而读屏靠的是控件树,
 * 画面只要看得清版面和文字。哪些画面不能发(受保护页面、付款页)由调用方决定,这里只管编码。
 */
object ModelImage {
    const val MAX_SIDE = 1280
    const val QUALITY = 80
    internal const val UNREADABLE = "[Image could not be decoded. Do not infer its contents; tell the user if it is needed.]"

    /**
     * Android 有编码器时只发 JPEG；解码或转码失败时改发说明，不把原字节冒充可读图片。
     * 独立的 core 调用方没有编码器时保留原有直接发送路径。
     * [screenshotId]:是哪次读屏的画面;不是屏幕画面时为 null。
     */
    fun part(img: ByteArray, ops: ImageOps?, screenshotId: Int? = null): Part {
        if (ops == null) return image(img, mimeOf(img), pngSize(img), screenshotId)
        val jpeg = attempt { ops.toJpeg(img, MAX_SIDE, QUALITY) }
        if (jpeg == null || jpeg.isEmpty()) return Part.Text(UNREADABLE)
        return image(jpeg, "image/jpeg", attempt { ops.size(jpeg) }, screenshotId)
    }

    private fun image(bytes: ByteArray, mime: String, size: Pair<Int, Int>?, screenshotId: Int?) =
        Part.Image(Base64.getEncoder().encodeToString(bytes), mime, size?.first ?: 0, size?.second ?: 0, screenshotId)

    /** 按 [MAX_SIDE] 缩放后的尺寸(和 [ImageOps.toJpeg] 同一算法);估算用。 */
    fun scaled(width: Int, height: Int): Pair<Int, Int> {
        val f = MAX_SIDE.toDouble() / max(width, height)
        if (f >= 1.0) return width to height
        return max(1, (width * f).roundToInt()) to max(1, (height * f).roundToInt())
    }

    private inline fun <T> attempt(block: () -> T): T? = try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    private fun isJpeg(b: ByteArray) =
        b.size >= 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()

    private fun mimeOf(b: ByteArray): String = when {
        isJpeg(b) -> "image/jpeg"
        b.size >= 12 && String(b, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(b, 8, 4, Charsets.ISO_8859_1) == "WEBP" -> "image/webp"
        b.size >= 4 && String(b, 0, 4, Charsets.ISO_8859_1) == "GIF8" -> "image/gif"
        else -> "image/png"
    }

    /** PNG 的 IHDR 里直接读宽高;不是 PNG 为 null。 */
    private fun pngSize(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 24 || b[0] != 0x89.toByte() || b[1] != 'P'.code.toByte() || b[2] != 'N'.code.toByte() || b[3] != 'G'.code.toByte()) return null
        fun int(at: Int) = ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)
        return int(16) to int(20)
    }
}
