package com.wangzan101.mika.channel

import com.wangzan101.mika.core.workspace.AtomicFiles
import com.wangzan101.mika.settings.KeyCipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
internal data class MissedDmText(val id: String, val text: String)

@Serializable
internal data class MissedDmState(
    val binding: String = "",
    val cursor: String = "",
    val messages: List<MissedDmText> = emptyList(),
    val live: List<String> = emptyList(),
    val truncated: Boolean = false,
)

internal data class MissedDmPage(val ids: List<String>, val text: List<MissedDmText>, val more: Boolean)

/** Encrypted owner-only review list. It deliberately has no task sink, sender, or attachment downloader. */
internal class MissedDmReview(private val file: File, private val cipher: KeyCipher) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private val _state = MutableStateFlow(read())
    val state = _state.asStateFlow()
    private val _incomplete = MutableStateFlow(_state.value.truncated)
    val incomplete = _incomplete.asStateFlow()

    @Synchronized fun setEnabled(binding: String, cursor: String, enabled: Boolean) {
        if (enabled && _state.value.binding == binding) return
        save(if (enabled) MissedDmState(binding, cursor) else MissedDmState())
        _incomplete.value = false
    }

    @Synchronized fun dismiss(binding: String, id: String) {
        val previous = _state.value
        if (previous.binding != binding) return
        save(previous.copy(messages = previous.messages.filterNot { it.id == id }))
    }

    @Synchronized fun receivedLive(binding: String, id: String) {
        val previous = _state.value
        if (previous.binding != binding || id.toBigDecimalOrNull() == null) return
        val entries = previous.messages.filterNot { it.id == id }
        val live = if (compareId(id, previous.cursor) >= 0 && id !in previous.live) {
            (previous.live + id).takeLast(MAX_LIVE)
        } else previous.live
        if (entries != previous.messages || live != previous.live) save(previous.copy(live = live, messages = entries))
    }

    suspend fun check(
        binding: String,
        upper: String,
        stillBound: () -> Boolean,
        page: suspend (lower: String, before: String, limit: Int) -> MissedDmPage,
    ) = lock.withLock {
        val starting = _state.value
        if (starting.binding != binding || !stillBound() || compareId(upper, starting.cursor) <= 0) return@withLock
        try {
            val found = mutableListOf<MissedDmText>()
            var before = upper
            var done = false
            repeat(MAX_PAGES) {
                if (done) return@repeat
                if (!stillBound() || _state.value.binding != binding) return@withLock
                val result = page(starting.cursor, before, PAGE_SIZE)
                found += result.text.filter {
                    compareId(it.id, starting.cursor) > 0 && compareId(it.id, before) < 0
                }
                val oldest = result.ids.minWithOrNull(Comparator { a, b -> compareId(a, b) })
                done = !result.more || (oldest != null && compareId(oldest, starting.cursor) <= 0)
                if (!done) {
                    check(oldest != null && compareId(oldest, before) < 0) { "History pagination did not progress" }
                    before = oldest
                }
            }
            synchronized(this) {
                val latest = _state.value
                if (latest.binding != binding || latest.cursor != starting.cursor || !stillBound()) return@synchronized
                val combined = (latest.messages + found.filterNot { it.id in latest.live })
                    .distinctBy { it.id }
                    .sortedWith { a, b -> compareId(a.id, b.id) }
                // Keep newest review entries. Cap or network errors are visible instead of pretending history is complete.
                val truncated = !done || combined.size > MAX_STORED
                save(latest.copy(
                    cursor = upper,
                    messages = combined.takeLast(MAX_STORED),
                    live = latest.live.filter { compareId(it, upper) >= 0 },
                    truncated = latest.truncated || truncated,
                ))
                _incomplete.value = _state.value.truncated
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Never expose provider response details. Existing socket receive stays online.
            if (_state.value.binding == binding && stillBound()) _incomplete.value = true
        }
    }

    private fun read(): MissedDmState = runCatching {
        if (!file.isFile) MissedDmState()
        else json.decodeFromString(MissedDmState.serializer(), cipher.decrypt(file.readBytes()).decodeToString())
    }.getOrDefault(MissedDmState())

    private fun save(next: MissedDmState) {
        if (next.binding.isEmpty()) {
            if (file.exists()) check(file.delete()) { "Could not clear history" }
        } else {
            file.parentFile?.mkdirs()
            val bytes = json.encodeToString(MissedDmState.serializer(), next).encodeToByteArray()
            AtomicFiles.write(file, cipher.encrypt(bytes), durable = true)
        }
        _state.value = next
    }

    companion object {
        private const val MAX_PAGES = 5
        private const val PAGE_SIZE = 50
        private const val MAX_LIVE = 1000
        private const val MAX_STORED = 100
        private fun compareId(left: String, right: String): Int =
            requireNotNull(left.toBigDecimalOrNull()).compareTo(requireNotNull(right.toBigDecimalOrNull()))

        fun discordCursor(now: Long): String = ((now - 1420070400000L).coerceAtLeast(0L) shl 22).toString()
        fun slackCursor(now: Long): String = java.math.BigDecimal.valueOf(now, 3).toPlainString()
    }
}
