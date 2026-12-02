package com.wangzan101.mika.knowledge

import com.wangzan101.mika.core.screenmap.ScreenGraph
import com.wangzan101.mika.core.screenmap.ScreenGraphCodec
import com.wangzan101.mika.core.screenmap.ScreenMapStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * 屏图落盘：`<dir>/knowledge/apps/<app>/screens.json`。原子写（临时文件 + ATOMIC_MOVE，旧文件在新文件就位前一直完好），
 * 读失败/损坏返回 null 不抛（先例 [com.wangzan101.mika.replay.FileRouteStore]）。全进程一把锁。
 */
class FileScreenMapStore(dir: File) : ScreenMapStore {
    private data class Cached(val lastModified: Long, val length: Long, val graph: ScreenGraph)

    private val root = File(dir, "knowledge/apps")
    private val cache = mutableMapOf<String, Cached>()

    @Synchronized override fun load(app: String): ScreenGraph? {
        val key = safe(app)
        val f = fileOf(app)
        if (!f.isFile) {
            cache.remove(key)
            return null
        }
        val mtime = f.lastModified()
        val len = f.length()
        cache[key]?.takeIf { it.lastModified == mtime && it.length == len }?.let { return it.graph }
        val decoded = runCatching { ScreenGraphCodec.decode(f.readText()) }.getOrNull()
        if (decoded != null) {
            cache[key] = Cached(mtime, len, decoded)
        } else {
            cache.remove(key)
        }
        return decoded
    }

    @Synchronized override fun save(app: String, graph: ScreenGraph) {
        val key = safe(app)
        val f = fileOf(app)
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        tmp.writeText(ScreenGraphCodec.encode(graph))
        val moved = runCatching {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        }
        if (moved.isSuccess) {
            cache[key] = Cached(f.lastModified(), f.length(), graph)
        } else {
            tmp.delete()
        }
    }

    @Synchronized override fun apps(): List<String> =
        root.listFiles { it.isDirectory }?.map { it.name } ?: emptyList()

    private fun fileOf(app: String) = File(root, "${safe(app)}/screens.json")

    companion object {
        private val UNSAFE = Regex("[^A-Za-z0-9._-]")
        private fun safe(s: String) = UNSAFE.replace(s, "_").ifEmpty { "_" }.let { if (it == "." || it == "..") "_" else it }
    }
}
