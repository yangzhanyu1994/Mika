package com.wangzan101.mika.plugin

import com.wangzan101.mika.core.plugin.ScriptRunner
import java.io.File

/**
 * 提示词钩子:把拼好的系统提示词依次过每个启用了 `promptTransform` 的插件脚本(stdin 进原提示词、stdout 出改写后)。
 * 单个脚本 3 秒超时或非零退出就用原提示词继续;`MIKA_MODEL` 进脚本环境,按模型作用域。结果按(内容 + 模型)缓存。
 */
class PluginPromptHook(
    private val registry: PluginRegistry,
    private val runner: ScriptRunner,
    private val modelName: () -> String,
    private val env: () -> Map<String, String> = { emptyMap() },
    private val timeoutMs: Long = 3000,
) {
    private data class CacheKey(val prompt: String, val model: String, val hooks: List<PluginRecord>)
    private val cache = LinkedHashMap<CacheKey, String>(32, 0.75f, true)

    suspend fun transform(prompt: String): String {
        val hooks = registry.enabledPlugins().mapNotNull { record ->
            val m = registry.manifest(record.id) ?: return@mapNotNull null
            if (PluginManifest.REWRITE_PROMPT !in m.permissions) return@mapNotNull null
            record to (m.promptTransform ?: return@mapNotNull null)
        }
        if (hooks.isEmpty()) return prompt
        val key = CacheKey(prompt, modelName(), hooks.map { it.first })
        synchronized(cache) { cache[key] }?.let { return it }
        var out = prompt
        for ((record, scriptPath) in hooks) {
            if (registry.record(record.id) != record || registry.manifest(record.id)?.promptTransform != scriptPath) return prompt
            val dir = registry.pluginDir(record.id) ?: return prompt
            val result = runner.runStdin(File(dir, scriptPath), out, env() + ("MIKA_MODEL" to key.model), timeoutMs)
            if (!result.timedOut && result.exitCode == 0) out = result.stdout
        }
        synchronized(cache) {
            cache[key] = out
            if (cache.size > 32) cache.remove(cache.keys.first())
        }
        return out
    }
}
