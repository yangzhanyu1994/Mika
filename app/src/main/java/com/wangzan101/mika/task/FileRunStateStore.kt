package com.wangzan101.mika.task

import com.wangzan101.mika.core.run.RunId
import com.wangzan101.mika.core.run.ChannelPeer
import com.wangzan101.mika.core.run.RunPhase
import com.wangzan101.mika.core.run.RunStore
import com.wangzan101.mika.core.run.StoredRun
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import android.util.Log

/**
 * Single-installation, single-writer run ledger. Old JSON arrays migrate on the
 * first successful save. Each new frame is one JSON object followed by LF; only
 * complete, synced frames are published in memory. No separate delta file can
 * survive a restore and accidentally override the restored run identities.
 */
class FileRunStateStore(
    private val file: File,
    private val compactor: Executor = background,
    private val compactThreshold: Int = 256,
) : RunStore {
    private val records = linkedMapOf<RunId, StoredRun>()
    private var observedBytes = file.length()
    private var committedBytes = 0L
    private var revision = 0L
    private var staleFrames = 0
    private var eligibleCount = 0
    private var compacting = false

    // Completion alone is not a licence to drop inbound, scheduled or queued deduplication keys.
    private fun StoredRun.disposable() = phase == RunPhase.Ended && !roundInProgress &&
        triggerWindowKey == null && followUpId == null && channelMessageId == null
    private var damaged = false

    init {
        if (file.isFile) runCatching {
            file.bufferedReader().use { input ->
                if (input.readLine() == HEADER) {
                    committedBytes = HEADER.length + 1L
                    // Never treat an unterminated frame (process death during append)
                    // as a committed record. Ignore only that tail, not earlier rows.
                    val size = file.length()
                    while (true) {
                        val line = input.readLine() ?: break
                        val end = committedBytes + line.toByteArray(Charsets.UTF_8).size + 1L
                        if (end > size) break
                        restore(Json.parseToJsonElement(line).jsonObject)
                        committedBytes = end
                    }
                } else {
                    Json.parseToJsonElement(file.readText()).jsonArray.forEach { restore(it.jsonObject) }
                }
            }
        }.onFailure {
            damaged = true
            runCatching { Log.e("MikaRunStore", "run ledger unreadable; preserving original") }
            runCatching { file.copyTo(File(file.parentFile, file.name + ".corrupt"), overwrite = true) }
        }
        eligibleCount = records.values.count { it.disposable() }
    }

    private fun restore(o: JsonObject) {
        val id = RunId(o.getValue("id").jsonPrimitive.content)
        if (records.containsKey(id)) staleFrames++
        if (o["phase"]?.jsonPrimitive?.content == "ended") records.remove(id) // retain completion order
        records[id] = StoredRun(
            id, o.getValue("threadId").jsonPrimitive.content, o.getValue("goal").jsonPrimitive.content,
            phase(o.getValue("phase").jsonPrimitive.content),
            o["reply"]?.jsonPrimitive?.contentOrNull, o["deliveryId"]?.jsonPrimitive?.contentOrNull,
            o["roundInProgress"]?.jsonPrimitive?.content == "true",
            o["triggerWindowKey"]?.jsonPrimitive?.contentOrNull,
            o["runSucceeded"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull(),
            channelPeer(o),
            o["channelMessageId"]?.jsonPrimitive?.contentOrNull,
            o["userText"]?.jsonPrimitive?.contentOrNull,
            o["followUpId"]?.jsonPrimitive?.contentOrNull,
            o["recordId"]?.jsonPrimitive?.contentOrNull,
            // 旧格式没有代次:按 0 读,和从没删过的对话一致
            o["epoch"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
        )
    }

    private fun encode(r: StoredRun) = buildJsonObject {
        put("id", r.id.value); put("threadId", r.threadId); put("goal", r.goal)
        put("phase", code(r.phase)); put("reply", r.reply)
        put("deliveryId", r.deliveryId)
        put("roundInProgress", r.roundInProgress)
        put("triggerWindowKey", r.triggerWindowKey)
        put("runSucceeded", r.runSucceeded)
        r.channelPeer?.let { peer -> put("channelPeer", buildJsonObject {
            put("channelId", peer.channelId); put("peerId", peer.peerId); put("threadId", peer.threadId)
        }) }
        put("channelMessageId", r.channelMessageId)
        put("userText", r.userText)
        put("followUpId", r.followUpId)
        put("recordId", r.recordId)
        put("epoch", r.epoch)
    }.toString() + "\n"

    /** Commit before returning: neither a notification nor a remote acknowledgement
     * may outrun persistent deduplication. The common path syncs just one record. */
    @Synchronized override fun save(record: StoredRun) {
        check(!damaged) { "refusing to replace damaged run ledger" }
        check(file.length() == observedBytes) { "run ledger changed outside writer" }
        file.parentFile?.mkdirs()
        if (committedBytes == 0L) {
            val snapshot = LinkedHashMap(records)
            if (record.phase == RunPhase.Ended) snapshot.remove(record.id)
            snapshot[record.id] = record
            val temp = writeSnapshot(snapshot.values)
            try {
                check(temp.renameTo(file)) { "run store rename failed" }
                committedBytes = file.length()
                staleFrames = 0
            } finally { temp.delete() }
        } else {
            val bytes = encode(record).toByteArray(Charsets.UTF_8)
            check(file.isFile && file.length() >= committedBytes) { "run ledger changed outside writer" }
            RandomAccessFile(file, "rw").use { out ->
                if (out.length() > committedBytes) {
                    out.setLength(committedBytes)
                    observedBytes = committedBytes
                }
                out.seek(committedBytes)
                try {
                    out.write(bytes)
                    out.fd.sync()
                } catch (e: Exception) {
                    runCatching { out.setLength(committedBytes); out.fd.sync() }
                        .onFailure { damaged = true }
                    throw e
                }
            }
            committedBytes += bytes.size
            if (record.id in records) staleFrames++
        }
        observedBytes = committedBytes
        if (records[record.id]?.disposable() == true) eligibleCount--
        if (record.phase == RunPhase.Ended) records.remove(record.id)
        if (record.disposable()) eligibleCount++
        records[record.id] = record
        revision++
        if (!compacting && (eligibleCount > HISTORY + SLACK ||
            staleFrames >= maxOf(compactThreshold, records.size / 2))) scheduleCompaction()
    }

    private fun writeSnapshot(rows: Collection<StoredRun>): File {
        val temp = File.createTempFile("mika-ledger-", ".tmp", file.absoluteFile.parentFile)
        try {
            FileOutputStream(temp).use { out ->
                val writer = out.bufferedWriter(Charsets.UTF_8)
                writer.write(HEADER + "\n")
                rows.forEach { writer.write(encode(it)) }
                writer.flush()
                out.fd.sync()
            }
            return temp
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }

    private fun scheduleCompaction() {
        compacting = true
        runCatching {
            compactor.execute {
                try {
                    val (expected, snapshot) = synchronized(this) { revision to records.values.toList() }
                    val expired = snapshot.filter { it.disposable() }.dropLast(HISTORY).mapTo(hashSetOf()) { it.id }
                    val temp = writeSnapshot(snapshot.filterNot { it.id in expired })
                    try {
                        synchronized(this) {
                            if (!damaged && revision == expected && file.length() == committedBytes && temp.renameTo(file)) {
                                committedBytes = file.length()
                                observedBytes = committedBytes
                                expired.forEach { records.remove(it) }
                                eligibleCount -= expired.size
                                staleFrames = 0
                            }
                        }
                    } finally { temp.delete() }
                } catch (_: Exception) {
                    // The already-synced ledger stays authoritative. Retry on a later save.
                } finally {
                    synchronized(this) { compacting = false }
                }
            }
        }.onFailure { compacting = false }
    }

    private companion object {
        const val HISTORY = 200
        const val SLACK = 32 // amortize the synced rewrite when runs arrive already terminal
        const val HEADER = "MIKA_RUNS_V4"
        val background: Executor = Executors.newSingleThreadExecutor { task ->
            Thread(task, "mika-run-compactor").apply { isDaemon = true }
        }
    }

    @Synchronized override fun get(id: RunId): StoredRun? = records[id]
    @Synchronized override fun all(): List<StoredRun> = records.values.toList()

    private fun channelPeer(o: JsonObject): ChannelPeer? {
        val peer = o["channelPeer"] as? JsonObject ?: return null
        return runCatching {
            ChannelPeer(peer.getValue("channelId").jsonPrimitive.content,
                peer.getValue("peerId").jsonPrimitive.content, peer.getValue("threadId").jsonPrimitive.content)
        }.getOrNull()
    }

    private fun code(phase: RunPhase): String = when (phase) {
        RunPhase.Queued -> "queued"
        RunPhase.Preparing -> "preparing"
        RunPhase.Running -> "running"
        is RunPhase.WaitingUser -> "waiting_user"
        is RunPhase.Parked -> "parked"
        is RunPhase.Paused -> "paused"
        RunPhase.Finishing -> "finishing"
        RunPhase.Aftercare -> "aftercare"
        RunPhase.Ended -> "ended"
        RunPhase.Interrupted -> "interrupted"
    }

    private fun phase(code: String): RunPhase = when (code) {
        "queued" -> RunPhase.Queued
        "preparing" -> RunPhase.Preparing
        "running" -> RunPhase.Running
        "waiting_user" -> RunPhase.WaitingUser()
        "parked" -> RunPhase.Parked("")
        "paused" -> RunPhase.Paused("")
        "finishing" -> RunPhase.Finishing
        "aftercare" -> RunPhase.Aftercare
        "ended" -> RunPhase.Ended
        else -> RunPhase.Interrupted
    }
}
