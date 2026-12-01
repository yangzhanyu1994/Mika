package com.wangzan101.mika.memory

import android.content.Context
import android.os.Process
import android.util.AtomicFile
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.core.memory.MemoryCapturePolicy
import com.wangzan101.mika.core.memory.MemoryExtractor
import com.wangzan101.mika.core.memory.MemorySource
import com.wangzan101.mika.core.model.ModelRole
import com.wangzan101.mika.core.model.ModelSession
import com.wangzan101.mika.settings.KeystoreKeyCipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@Serializable
internal data class CaptureBatch(
    val conversationId: String,
    val eventId: String,
    val atMs: Long,
    val channel: String,
    val utterances: List<String>,
    val generation: Long,
)

internal class MemoryMaintenance(private val app: Context, private val runtime: MemoryRuntime) {
    private val settings = runtime.settings()
    private val directory = File(app.noBackupFilesDir, "memory-capture")
    private val cipher = KeystoreKeyCipher(MemoryRuntime.KEY_ALIAS)
    private val draining = Mutex()
    private val work get() = WorkManager.getInstance(app)

    fun schedule() {
        if (entries().isNotEmpty()) requestCapture()
        work.enqueueUniquePeriodicWork(
            "memory-dreaming", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MemoryDreamWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresDeviceIdle(true).build()).build(),
        )
    }

    fun enqueue(conversationId: String, eventId: String, atMs: Long, channel: String, utterances: List<String>) {
        val switches = settings.switches.value
        if (!switches.useMemory || !switches.autoRemember) return
        // Reject mixed batches too. A reply referring to an excluded utterance is also unsuitable.
        if (utterances.isEmpty() || utterances.any { !MemoryCapturePolicy.accepts(it) }) return
        if (channel == "Chat" && utterances.size == 1) {
            val quote = utterances.single()
            val preference = MemoryCapturePolicy.explicitlyRequestedPreference(quote)
            if (preference != null) {
                runtime.store().captureExplicitPreference(preference, MemorySource("user_said", quote, conversationId, atMs, channel, eventId))
                return
            }
        }
        if (!switches.cloudExtraction) return
        synchronized(this) {
            if (settings.switches.value.captureGeneration != switches.captureGeneration) return
            directory.mkdirs()
            val batch = CaptureBatch(conversationId, eventId, atMs, channel, utterances.takeLast(8), switches.captureGeneration)
            val file = AtomicFile(File(directory, "${UUID.randomUUID()}.bin"))
            val output = file.startWrite()
            try {
                output.write(cipher.encrypt(Json.encodeToString(CaptureBatch.serializer(), batch).encodeToByteArray()))
                file.finishWrite(output)
            } catch (e: Exception) {
                file.failWrite(output)
                throw e
            }
            entries().dropLast(64).forEach { AtomicFile(it).delete() }
            requestCapture()
        }
    }

    private fun requestCapture() {
        work.enqueueUniqueWork(
            "memory-capture", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<MemoryCaptureWorker>().setConstraints(network)
                .setInitialDelay(30, TimeUnit.SECONDS).build(),
        )
    }

    @Synchronized
    fun clear() {
        directory.listFiles()?.forEach { it.delete() }
    }

    private fun entries() = directory.listFiles().orEmpty().filter { it.extension == "bin" }.sortedBy { it.lastModified() }

    private fun enabled(batch: CaptureBatch): Boolean = settings.switches.value.let {
        it.useMemory && it.autoRemember && it.cloudExtraction && it.captureGeneration == batch.generation
    }

    suspend fun drain(): Boolean = draining.withLock { drainBatch() }

    private data class Pending(val path: File, val batch: CaptureBatch)

    private fun read(path: File): Pending? = synchronized(this) {
        val file = AtomicFile(path)
        if (!path.exists()) return null
        try {
            val bytes = cipher.decrypt(file.readFully())
            Pending(path, Json.decodeFromString(CaptureBatch.serializer(), bytes.decodeToString()))
        } catch (_: javax.crypto.AEADBadTagException) {
            file.delete()
            null
        } catch (_: kotlinx.serialization.SerializationException) {
            file.delete()
            null
        }
    }

    private fun stillExists(mika: MikaApp, batch: CaptureBatch): Boolean =
        if (batch.conversationId == "personal-main") {
            mika.personal.researchHistory().any { it.atMs == batch.atMs }
        } else {
            ConversationStore.shared(app).turns(batch.conversationId).any {
                if (batch.channel == "Chat") it.research && it.atMs == batch.atMs else it.runId == batch.eventId
            }
        }

    private suspend fun drainBatch(): Boolean {
        val mika = app as? MikaApp ?: return true
        val pending = entries().take(8).mapNotNull(::read).filter { entry ->
            val keep = enabled(entry.batch) && System.currentTimeMillis() - entry.batch.atMs <= MAX_AGE &&
                stillExists(mika, entry.batch)
            if (!keep) synchronized(this) { AtomicFile(entry.path).delete() }
            keep
        }
        val groups = pending.groupBy { Triple(it.batch.conversationId, it.batch.channel, it.batch.generation) }
        for (group in groups.values) {
            val maxEvents = if (group.first().batch.channel == "Chat") 8 else 1
            for (batchGroup in group.chunked(maxEvents)) {
                if (mika.taskState.activeConversations.value.isNotEmpty() ||
                    mika.researchChat.pending.value.isNotEmpty() || !process(mika, batchGroup)) return false
            }
        }
        return entries().isEmpty()
    }

    private suspend fun process(mika: MikaApp, entries: List<Pending>): Boolean {
        val first = entries.first().batch
        if (!enabled(first)) return false
        val session = ModelSession.fresh()
        val model = mika.providers.memoryExtractionModel(if (first.channel == "Chat") ModelRole.Chat else ModelRole.Main, session)
            ?: return false
        val store = runtime.store()
        if (!store.reloadIfNeeded()) return false
        val utterances = entries.flatMap { it.batch.utterances }
        val related = MemoryExtractor.related(utterances, store.items.value).filter { item ->
            !item.captureBlocked && (listOf(item.content) + item.keywords + item.relations.flatMap {
                listOf(it.subject, it.predicate, it.target)
            }).all(MemoryCapturePolicy::accepts)
        }
        val changes = MemoryExtractor(model).extract(utterances, related, store, automatic = true, commit = { apply ->
            synchronized(this) {
                if (entries.all { it.path.exists() && enabled(it.batch) && stillExists(mika, it.batch) }) apply()
                else emptyList()
            }
        }) { quote ->
            val normalized = Normalizer.normalize(quote, Normalizer.Form.NFKC)
            val batch = entries.lastOrNull { entry ->
                entry.batch.utterances.any { Normalizer.normalize(it, Normalizer.Form.NFKC).contains(normalized) }
            }?.batch ?: first
            MemorySource("user_said", quote, batch.conversationId, batch.atMs, batch.channel, batch.eventId)
        }
        synchronized(this) { entries.forEach { AtomicFile(it.path).delete() } }
        if (first.channel == "Work" && changes.isNotEmpty()) {
            runtime.mergeMemoryNotes(first.conversationId, first.eventId, MemoryExtractor.notes(changes))
        }
        return true
    }

    companion object {
        private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        private const val MAX_AGE = 24L * 60 * 60 * 1000
        val dispatcher = Executors.newSingleThreadExecutor { task ->
            Thread {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                task.run()
            }.apply { name = "mika-memory-maintenance"; isDaemon = true }
        }.asCoroutineDispatcher()
    }
}

class MemoryCaptureWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(MemoryMaintenance.dispatcher) {
        try {
            if (MemoryRuntime.of(applicationContext).maintenance.drain()) Result.success() else Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

class MemoryDreamWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(MemoryMaintenance.dispatcher) {
        try {
            val runtime = MemoryRuntime.of(applicationContext)
            if (runtime.settings().switches.value.useMemory) {
                val expired = runtime.store().dream(System.currentTimeMillis())
                if (expired.isNotEmpty()) runtime.stripMemory(expired)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
