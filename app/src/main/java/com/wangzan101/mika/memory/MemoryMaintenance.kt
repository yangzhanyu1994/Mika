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
        work.enqueueUniquePeriodicWork(
            "memory-capture-recovery", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MemoryCaptureWorker>(1, TimeUnit.HOURS).setConstraints(network).build(),
        )
        work.enqueueUniquePeriodicWork(
            "memory-dreaming", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MemoryDreamWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresDeviceIdle(true).build()).build(),
        )
    }

    @Synchronized
    fun enqueue(conversationId: String, eventId: String, atMs: Long, channel: String, utterances: List<String>) {
        val settings = settings.switches.value
        if (!settings.useMemory || !settings.autoRemember || !settings.cloudExtraction) return
        // Reject mixed batches too. A reply referring to an excluded utterance is also unsuitable.
        if (utterances.isEmpty() || utterances.any { !MemoryCapturePolicy.accepts(it) }) return
        directory.mkdirs()
        val batch = CaptureBatch(conversationId, eventId, atMs, channel, utterances.takeLast(8), settings.captureGeneration)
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
        work.enqueueUniqueWork(
            "memory-capture", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<MemoryCaptureWorker>().setConstraints(network)
                .setInitialDelay(10, TimeUnit.SECONDS).build(),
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

    private suspend fun drainBatch(): Boolean {
        val mika = app as? MikaApp ?: return true
        for (path in entries().take(8)) {
            if (mika.taskState.activeConversations.value.isNotEmpty() ||
                mika.researchChat.pending.value.isNotEmpty()) return false
            val file = AtomicFile(path)
            val batch = synchronized(this) {
                if (!path.exists()) return@synchronized null
                try {
                    val bytes = cipher.decrypt(file.readFully())
                    Json.decodeFromString(CaptureBatch.serializer(), bytes.decodeToString())
                } catch (_: javax.crypto.AEADBadTagException) {
                    file.delete()
                    null
                } catch (_: kotlinx.serialization.SerializationException) {
                    file.delete()
                    null
                }
            } ?: continue
            if (!enabled(batch) || System.currentTimeMillis() - batch.atMs > MAX_AGE ||
                ConversationStore.shared(app).turns(batch.conversationId).none { if (batch.channel == "Chat") it.research && it.atMs == batch.atMs else it.runId == batch.eventId }) {
                synchronized(this) { file.delete() }
                continue
            }
            val session = ModelSession.fresh()
            val model = mika.providers.modelFor(ModelRole.Light, session)
                ?: mika.providers.modelFor(if (batch.channel == "Chat") ModelRole.Chat else ModelRole.Main, session)
                ?: return false
            val store = runtime.store()
            if (!store.reloadIfNeeded()) return false
            val related = MemoryExtractor.related(batch.utterances, store.items.value).filter { item ->
                (listOf(item.content) + item.keywords + item.relations.flatMap {
                    listOf(it.subject, it.predicate, it.target)
                }).all(MemoryCapturePolicy::accepts)
            }
            if (!enabled(batch)) continue
            val changes = MemoryExtractor(model).extract(batch.utterances, related, store, automatic = true, commit = { apply ->
                synchronized(this) {
                    if (path.exists() && enabled(batch)) apply() else emptyList()
                }
            }) { quote ->
                MemorySource("user_said", quote, batch.conversationId, batch.atMs, batch.channel, batch.eventId)
            }
            synchronized(this) { file.delete() }
            if (batch.channel == "Work" && changes.isNotEmpty()) {
                val notes = MemoryExtractor.notes(changes)
                runtime.mergeMemoryNotes(batch.conversationId, batch.eventId, notes)
            }
        }
        return entries().isEmpty()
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
