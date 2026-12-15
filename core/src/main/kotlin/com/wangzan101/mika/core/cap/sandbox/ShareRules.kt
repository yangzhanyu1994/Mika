package com.wangzan101.mika.core.cap.sandbox

import com.wangzan101.mika.core.workspace.SandboxError
import com.wangzan101.mika.core.workspace.SandboxPaths

/** 存到「下载/Mika」的规则;share_file 工具和沙箱里的 `mika share` 共用,两条路一样严。 */
object ShareRules {
    const val MAX_BYTES = 100L shl 20

    /**
     * Only normalize the sandbox path and check the two names here. No host File is an
     * authorization token: the caller must open the relative path under its own workspace
     * with WorkspaceFileGate and enforce the size limit on that same handle.
     */
    fun check(path: String, name: String?): Pair<String, String> {
        val p = SandboxPaths.normalize(path)?.takeIf(SandboxPaths::isWritable)
            ?: throw SandboxError("path_outside_workspace", "Only files inside /workspace can be shared.", recoverable = true)
        val rel = p.removePrefix(SandboxPaths.WORKSPACE).trimStart('/')
        if (rel.isEmpty()) throw SandboxError("not_a_file", "A file is required.", recoverable = true)
        val sourceName = rel.substringAfterLast('/')
        val given = name?.trim() ?: sourceName
        if (!plainName(given)) throw SandboxError("invalid_arguments", "name: must be a plain file name without control characters", recoverable = true)
        val saveAs = fitName(given)
        if (refusedType(saveAs) || refusedType(sourceName)) {
            throw SandboxError("share_refused_type", "App installation packages (.apk, .apks, .xapk, .aab) cannot be shared.", recoverable = false)
        }
        return rel to saveAs
    }

    fun checkSize(size: Long) {
        if (size > MAX_BYTES) throw SandboxError("file_too_large", "At most 100 MB can be shared.", recoverable = true)
    }

    fun plainName(n: String): Boolean = SandboxPaths.plainName(n)

    /** 不让导出:安装包放进「下载」里,用户一点就可能装上沙箱里做出来的 App。 */
    private val REFUSED_TYPES = setOf("apk", "apks", "xapk", "aab")

    fun refusedType(name: String): Boolean = name.substringAfterLast('.', "").trim().lowercase() in REFUSED_TYPES

    /** 文件名上限 255 字节(UTF-8),留出系统加「 (n)」序号的余地。 */
    const val NAME_MAX_BYTES = 240

    /** 按 UTF-8 字节(和可选的字数)截短,保留扩展名(扩展名本身太长时不保留),不劈开字符。 */
    fun fitName(name: String, maxBytes: Int = NAME_MAX_BYTES, maxChars: Int = Int.MAX_VALUE): String {
        fun bytes(t: String) = t.toByteArray(Charsets.UTF_8).size
        fun chars(t: String) = t.codePointCount(0, t.length)
        if (bytes(name) <= maxBytes && chars(name) <= maxChars) return name
        val dot = name.lastIndexOf('.')
        val ext = if (dot > 0) name.substring(dot) else ""
        val keepExt = ext.isNotEmpty() && bytes(ext) <= 32 && chars(ext) < maxChars
        val base = if (keepExt) name.substring(0, dot) else name
        val roomBytes = maxBytes - if (keepExt) bytes(ext) else 0
        val roomChars = if (maxChars == Int.MAX_VALUE) Int.MAX_VALUE else maxChars - if (keepExt) chars(ext) else 0
        val sb = StringBuilder()
        var used = 0
        var count = 0
        var i = 0
        while (i < base.length && count < roomChars) {
            val cp = base.codePointAt(i)
            val n = bytes(String(Character.toChars(cp)))
            if (used + n > roomBytes) break
            sb.appendCodePoint(cp)
            used += n
            count++
            i += Character.charCount(cp)
        }
        return sb.toString() + if (keepExt) ext else ""
    }

    fun hiddenChar(cp: Int): Boolean = SandboxPaths.hiddenChar(cp)
}
