package com.wangzan101.mika.proactive

import android.content.SharedPreferences
import com.wangzan101.mika.core.proactive.NoticeRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.util.UUID

/** 本地关键词/重点人直达规则存储（SharedPreferences JSON）。 */
class NoticeRuleStore(private val prefs: SharedPreferences) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<List<NoticeRule>> = _state.asStateFlow()

    fun current(): List<NoticeRule> = _state.value

    fun add(keyword: String, appPackage: String? = null, highlight: Boolean = true, speak: Boolean = false): NoticeRule? {
        val clean = keyword.trim()
        if (clean.isEmpty()) return null
        val rule = NoticeRule(
            id = UUID.randomUUID().toString(),
            keyword = clean,
            appPackage = appPackage?.trim()?.takeIf { it.isNotEmpty() },
            highlight = highlight,
            speak = speak,
            enabled = true,
        )
        save(_state.value + rule)
        return rule
    }

    fun toggle(id: String, enabled: Boolean) {
        save(_state.value.map { if (it.id == id) it.copy(enabled = enabled) else it })
    }

    fun remove(id: String) {
        save(_state.value.filterNot { it.id == id })
    }

    private fun save(next: List<NoticeRule>) {
        val arr = JsonArray(next.map { r ->
            buildJsonObject {
                put("id", r.id)
                put("keyword", r.keyword)
                r.appPackage?.let { put("appPackage", it) }
                put("highlight", r.highlight)
                put("speak", r.speak)
                put("enabled", r.enabled)
            }
        })
        prefs.edit().putString(KEY, arr.toString()).apply()
        _state.value = next
    }

    private fun load(): List<NoticeRule> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            Json.parseToJsonElement(raw).jsonArray.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = (obj["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                val kw = (obj["keyword"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                NoticeRule(
                    id = id,
                    keyword = kw,
                    appPackage = (obj["appPackage"] as? JsonPrimitive)?.contentOrNull,
                    highlight = (obj["highlight"] as? JsonPrimitive)?.booleanOrNull ?: true,
                    speak = (obj["speak"] as? JsonPrimitive)?.booleanOrNull ?: false,
                    enabled = (obj["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true,
                )
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val KEY = "notice_rules_v1"
    }
}
