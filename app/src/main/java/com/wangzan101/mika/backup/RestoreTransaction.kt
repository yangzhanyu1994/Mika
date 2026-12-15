package com.wangzan101.mika.backup

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * App-private sibling of files/ and shared_prefs/, never a ZIP destination.
 * Stage the final on-device form, not a second copy of the decrypted ZIP.
 * The journal is local; the archive cannot supply a journal or an absolute path.
 * A process death before the journal is removed is treated as an aborted restore.
 */
internal class RestoreTransaction(
    private val directory: File,
    private val resolve: (String) -> File,
    private val beforeReplace: (Int) -> Unit = {},
) {
    @Serializable
    private data class Item(val path: String, val hadOriginal: Boolean)

    private val journal = File(directory, "pending.json")
    private fun staged(index: Int) = File(directory, "new-$index")
    private fun original(index: Int) = File(directory, "old-$index")

    private fun move(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun write(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { output ->
            output.write(bytes)
            output.fd.sync()
        }
    }

    private fun discard() {
        // No rollback material may be removed while the journal is authoritative.
        if (journal.exists()) return
        if (directory.exists()) directory.deleteRecursively()
    }

    fun recover() {
        if (!directory.exists()) return
        if (journal.exists()) {
            val items = Json.decodeFromString<List<Item>>(journal.readText())
            for (i in items.indices.reversed()) {
                if (staged(i).exists()) continue // not yet published
                val item = items[i]
                val target = resolve(item.path)
                if (item.hadOriginal) {
                    // Missing old file means a previous recovery already moved it back.
                    if (original(i).exists()) move(original(i), target)
                    else check(target.isFile) { "Restore rollback missing original" }
                } else {
                    check(!target.exists() || (target.isFile && target.delete())) { "Restore rollback failed" }
                }
            }
            check(journal.delete()) { "Could not finish restore rollback" }
        }
        discard()
    }

    fun replace(paths: List<String>, bytesFor: (Int) -> ByteArray) =
        replaceStreaming(paths, {}) { index, output -> output.write(bytesFor(index)) }

    fun replaceStreaming(
        paths: List<String>,
        checkActive: () -> Unit,
        writeTo: (Int, java.io.OutputStream) -> Unit,
    ) {
        recover()
        if (paths.isEmpty()) return
        if (!directory.mkdir()) throw BackupException("Cannot create restore staging directory")
        try {
            val items = paths.mapIndexed { i, path ->
                val target = resolve(path)
                checkActive()
                FileOutputStream(staged(i)).use { output ->
                    writeTo(i, output)
                    output.fd.sync()
                }
                val existed = target.exists()
                if (existed) {
                    check(target.isFile) { "Invalid restore destination" }
                    target.inputStream().use { input ->
                        FileOutputStream(original(i)).use { output ->
                            input.copyTo(output)
                            output.fd.sync()
                        }
                    }
                }
                Item(path, existed)
            }
            // Last cancellation boundary: once journaled, finish the commit or roll back as a unit.
            checkActive()
            val pending = File(directory, "preparing")
            write(pending, Json.encodeToString(items).encodeToByteArray())
            move(pending, journal)
            items.forEachIndexed { i, item ->
                val target = resolve(item.path)
                val parent = checkNotNull(target.parentFile)
                check(parent.isDirectory || parent.mkdirs()) { "Cannot create restore destination" }
                check(if (item.hadOriginal) target.isFile else !target.exists()) { "Restore destination changed" }
                beforeReplace(i)
                move(staged(i), target)
            }
            // Removing the journal is the commit point. Only then may old copies disappear.
            check(journal.delete()) { "Cannot commit restore" }
        } catch (failure: Exception) {
            try {
                recover()
            } catch (rollback: Exception) {
                throw BackupException("Restore interrupted; recovery pending").also {
                    it.addSuppressed(failure)
                    it.addSuppressed(rollback)
                }
            }
            if (failure is BackupException || failure is java.util.concurrent.CancellationException) throw failure
            throw BackupException("Restore aborted; no files replaced").also { it.initCause(failure) }
        }
        discard()
    }
}
