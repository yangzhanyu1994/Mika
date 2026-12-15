package com.wangzan101.mika.backup

import com.wangzan101.mika.core.memory.TaskMemory
import com.wangzan101.mika.settings.KeyCipher
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Portable ZIP payload in a password-protected envelope. Plain ZIPs are legacy.
 *
 * Why this exists: secrets are AES-GCM encrypted with AndroidKeyStore keys, and uninstall
 * invalidates those keys, so raw files cannot be carried to a differently signed install.
 * Export runs while the old install is still installed, decrypts transferable secrets with its
 * KeyStore keys, and packs the plaintext into one ZIP. Import on the fresh install
 * re-encrypts every secret under the new install's fresh KeyStore keys.
 *
 * The UI never exports an unprotected ZIP. Temporary snapshots are always encrypted.
 *
 * This class is pure JVM (no Android APIs) so unit tests can run it with a fake [KeyCipher].
 * The only Android-specific part is [create], which wires the real KeyStore ciphers.
 */
open class BackupException(message: String) : Exception(message)
class BackupTooLargeException : BackupException("Backup exceeds the size limit")
internal class BackupOverwriteRequired(val fingerprint: String) :
    BackupException("Import needs confirmation before replacing existing data")

@Serializable
data class BackupEntryInfo(
    /** Path inside the ZIP: `files/<relative path>` or `shared_prefs/<name>`. */
    val path: String,
    /** True when the file was decrypted on export and must be re-encrypted on import. */
    val encrypted: Boolean,
    /** KeyStore alias used for the file, when [encrypted]. */
    val alias: String? = null,
)

@Serializable
data class BackupManifest(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val appVersionName: String,
    val appVersionCode: Long,
    val exportedAtEpochMs: Long,
    val entries: List<BackupEntryInfo>,
    /** prefs file -> key -> KeyStore alias, for values decrypted on export and re-encrypted on import. */
    val decryptedPrefs: Map<String, Map<String, String>> = emptyMap(),
    /** Provider keys that could not be decrypted on export and were left out. */
    val skippedProviderKeys: List<String> = emptyList(),
    /** Prefs keys that could not be decrypted on export and were dropped. */
    val skippedPrefs: Map<String, List<String>> = emptyMap(),
    /** Directories and files deliberately not included (large or not transferable). */
    val excluded: List<String> = emptyList(),
) {
    companion object {
        const val CURRENT_FORMAT_VERSION = 1
    }
}

class BackupEngine(
    private val filesDir: File,
    private val sharedPrefsDir: File,
    private val cipherFor: (String) -> KeyCipher,
    private val clock: () -> Long = System::currentTimeMillis,
    private val appVersionName: String = "",
    private val appVersionCode: Long = 0,
    private val onRestored: (BackupManifest) -> Unit = {},
    private val reloadPrefs: (Set<String>) -> Unit = {},
    private val maxBackupBytes: Long = MAX_BACKUP_BYTES,
    private val checkActive: () -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Files under [filesDir] whose whole content is one [KeyCipher] ciphertext (IV + data). */
    private val encryptedFiles: Map<String, String> = mapOf(
        "settings/net-proxy.bin" to "mika-net-proxy",
        "settings/container-proxy.bin" to "mika-container-proxy",
        "settings/mcp-token.bin" to "mika-mcp-token",
        "settings/remote-relay.bin" to "mika-remote-relay",
        "settings/mcp-server-secrets.bin" to "mika-mcp-servers",
        "settings/decision-model.bin" to "mika-decision-key",
        "memory/memory.bin" to "mika-memory",
        "memory/capture-exclusions.bin" to "mika-memory",
        "memory/profile.bin" to "mika-memory",
        TASK_MEMORY_PATH to "mika-memory",
        "memory/$TASK_MEMORY_PATH" to "mika-memory", // older nested layout
        "proactive/topics.bin" to "mika-proactive-topics",
        "proactive/contacts.bin" to "mika-proactive-contacts",
        "proactive/digest.bin" to "mika-proactive-digest",
        "proactive/journal.bin" to "mika-proactive-journal",
        "call-history-v2.enc" to "mika-call-history",
        "wechat/account.enc" to "mika-wechat-account",
        "telegram/account.enc" to "mika-telegram-account",
        "discord/account.enc" to "mika-discord-account",
        "slack/account.enc" to "mika-slack-account",
        "workflows-v1.bin" to "mika-workflows",
        "saved-checklists-v1.bin" to "mika-saved-checklists",
    )

    /** Directories under [filesDir] that are deliberately not backed up (large, regenerable). */
    private val excludedDirs = listOf("sandbox", "library-attachments")

    companion object {
        /** Aggregate decompressed size. Only structured records need whole-value transforms. */
        const val MAX_BACKUP_BYTES: Long = 128L * 1024 * 1024
        private const val MAX_ENTRIES = 32_768
        private const val MAX_STRUCTURED = 8 * 1024 * 1024
        private const val TASK_MEMORY_PATH = "task_memory/task_memory.bin"
        private const val MANIFEST_PATH = "manifest.json"
        private val localOnly = setOf(
            "files/sms-login-consent.txt",
            "files/settings/device-access.bin",
            "files/discord/missed-dm.enc",
            "files/slack/missed-dm.enc",
        )
        private val restoreLock = Any()

        private fun transactionDir(files: File) = File(files.parentFile, ".mika-restore-${files.name}")

        /** Called before stores are initialized, so a killed import cannot leave a mixed install. */
        internal fun recoverInterruptedRestore(context: android.content.Context) {
            if (!transactionDir(context.filesDir).exists()) return
            synchronized(restoreLock) { create(context).transaction.recover() }
        }
        private const val PROVIDER_KEYS_PATH = "settings/provider-keys.json"
        private const val PROVIDER_KEYS_ALIAS = "mika-provider-keys"

        fun create(context: android.content.Context, checkActive: () -> Unit = {}): BackupEngine {
            val app = context.applicationContext
            return BackupEngine(
                filesDir = app.filesDir,
                checkActive = checkActive,
                sharedPrefsDir = File(app.applicationInfo.dataDir, "shared_prefs"),
                cipherFor = { alias -> com.wangzan101.mika.settings.KeystoreKeyCipher(alias) },
                appVersionName = com.wangzan101.mika.BuildConfig.VERSION_NAME,
                appVersionCode = com.wangzan101.mika.BuildConfig.VERSION_CODE.toLong(),
                onRestored = BackupRestoreGate::markRestored,
                reloadPrefs = { names ->
                    @Suppress("DEPRECATION")
                    names.forEach { name ->
                        runCatching { app.getSharedPreferences(name, android.content.Context.MODE_MULTI_PROCESS).all }
                    }
                },
            )
        }
    }

    private val transaction = RestoreTransaction(transactionDir(filesDir), ::targetFile)

    /** True when this install already has chats or provider settings (import would replace them). */
    fun hasExistingData(): Boolean {
        val conversations = File(filesDir, "conversations")
        if (conversations.isDirectory && conversations.listFiles()?.isNotEmpty() == true) return true
        return File(filesDir, "settings/providers.json").isFile
    }

    private fun <T> withSnapshot(action: (BackupEnvelope) -> T): T = synchronized(restoreLock) {
        checkActive()
        // Outside files/ and shared_prefs/. A killed process leaves only ciphertext.
        val snapshot = File(filesDir.parentFile, ".mika-backup-${filesDir.name}.tmp")
        if (snapshot.exists() && !snapshot.delete()) throw BackupException("Cannot clear previous backup")
        if (!snapshot.createNewFile()) throw BackupException("Cannot stage backup")
        try {
            action(BackupEnvelope(snapshot, checkActive))
        } finally {
            snapshot.delete()
        }
    }

    /** Null is for legacy ZIP compatibility. Interactive exports always require a password. */
    fun export(output: OutputStream, password: CharArray? = null): BackupManifest = export(password) { output }

    /** Do not open the destination until the entire protected snapshot passes preflight. */
    fun export(password: CharArray? = null, openOutput: () -> OutputStream): BackupManifest = withSnapshot { snapshot ->
        transaction.recover()
        val manifest = snapshot.encode(password) { output ->
            ZipOutputStream(output).use { zip -> writeZip(zip) }
        }
        snapshot.publish(password != null, openOutput)
        manifest
    }

    private fun writeZip(zip: ZipOutputStream): BackupManifest {
        val entries = mutableListOf<BackupEntryInfo>()
        val decryptedPrefs = mutableMapOf<String, Map<String, String>>()
        val skippedProviderKeys = mutableListOf<String>()
        val skippedPrefs = mutableMapOf<String, List<String>>()
        var total = 0L
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        fun addPayload(path: String, input: InputStream) {
            input.use {
                if (entries.size > MAX_ENTRIES || (path != MANIFEST_PATH && entries.size == MAX_ENTRIES)) {
                    throw BackupTooLargeException()
                }
                zip.putNextEntry(ZipEntry(path))
                while (true) {
                    checkActive()
                    val count = input.read(buffer)
                    if (count == -1) break
                    total += count
                    if (total > maxBackupBytes) throw BackupTooLargeException()
                    zip.write(buffer, 0, count)
                }
                zip.closeEntry()
            }
        }

        collectFiles().forEach { (zipPath, file) ->
            val rel = zipPath.removePrefix("files/")
            if (file.length() > maxBackupBytes) throw BackupTooLargeException()
            when {
                rel == PROVIDER_KEYS_PATH -> {
                    val (plain, skipped) = decryptProviderKeys(file.readStructured())
                    skippedProviderKeys += skipped
                    addPayload(zipPath, plain.structuredStream())
                    entries += BackupEntryInfo(zipPath, encrypted = true, alias = PROVIDER_KEYS_ALIAS)
                }
                encryptedFiles.containsKey(rel) -> {
                    val alias = encryptedFiles.getValue(rel)
                    val bytes = file.readStructured()
                    val plain = try {
                        cipherFor(alias).decrypt(bytes)
                    } catch (_: Exception) {
                        throw BackupException("Could not decrypt $rel: the backup cannot be completed")
                    }
                    addPayload(zipPath, plain.structuredStream())
                    entries += BackupEntryInfo(zipPath, encrypted = true, alias = alias)
                }
                else -> {
                    addPayload(zipPath, file.inputStream())
                    entries += BackupEntryInfo(zipPath, encrypted = false)
                }
            }
        }

        sharedPrefsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".xml") && !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            ?.sortedBy { it.name }
            ?.forEach { file ->
                val zipPath = "shared_prefs/${file.name}"
                if (file.length() > maxBackupBytes) throw BackupTooLargeException()
                val bytes = file.readStructured()
                val (plain, transformed, skipped) = BackupPrefs.transformForExport(bytes, file.name, cipherFor)
                if (transformed.isNotEmpty()) decryptedPrefs[file.name] = transformed
                if (skipped.isNotEmpty()) skippedPrefs[file.name] = skipped
                addPayload(zipPath, plain.structuredStream())
                entries += BackupEntryInfo(zipPath, encrypted = transformed.isNotEmpty())
            }

        val manifest = BackupManifest(
            appVersionName = appVersionName,
            appVersionCode = appVersionCode,
            exportedAtEpochMs = clock(),
            entries = entries,
            decryptedPrefs = decryptedPrefs,
            skippedProviderKeys = skippedProviderKeys,
            skippedPrefs = skippedPrefs,
            excluded = excludedDirs.map { "$it/ (large, not included)" } +
                listOf("noBackupFilesDir/adb/ (wireless-debugging key, must re-pair)") + localOnly + "files/plugins/",
        )
        val manifestBytes = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)
        addPayload(MANIFEST_PATH, manifestBytes.structuredStream())
        return manifest
    }

    private fun ByteArray.structuredStream(): InputStream {
        if (size > MAX_STRUCTURED) throw BackupTooLargeException()
        return inputStream()
    }

    private fun File.readStructured(): ByteArray = inputStream().use { it.readStructured() }

    private fun InputStream.readStructured(): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            checkActive()
            val count = read(buffer)
            if (count == -1) break
            if (count + output.size() > MAX_STRUCTURED) throw BackupTooLargeException()
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    /** Consume a fresh stream only to choose the dialog. Restore rechecks the actual header. */
    fun isEncrypted(input: InputStream): Boolean = BackupEnvelope.isProtected(input)

    fun inspect(input: InputStream, password: CharArray? = null): BackupManifest = withSnapshot { snapshot ->
        snapshot.receive(input, password)
        readBackup(snapshot).manifest
    }

    fun import(input: InputStream, replace: Boolean = false, password: CharArray? = null): BackupManifest =
        restore(input, null, replace, password)

    internal fun importConfirmed(input: InputStream, fingerprint: String, password: CharArray? = null): BackupManifest =
        restore(input, fingerprint, false, password)

    private fun restore(
        input: InputStream,
        confirmedFingerprint: String?,
        replace: Boolean,
        password: CharArray?,
    ): BackupManifest = withSnapshot { snapshot ->
        val digest = MessageDigest.getInstance("SHA-256")
        snapshot.receive(DigestInputStream(input, digest), password)
        val fingerprint = Base64.getEncoder().encodeToString(digest.digest())
        val (manifest, order) = readBackup(snapshot)
        checkActive()
        transaction.recover()
        val skipped = mutableListOf<String>()
        val prefAliases = mutableMapOf<String, Map<String, String>>()
        val taskPath = "files/$TASK_MEMORY_PATH"
        var recoveredTask: ByteArray? = null
        val protectedTargets = localOnly.map(::targetFile).toSet()
        val targets = manifest.entries.associateWith { targetFile(it.path) }
        if (targets.values.toSet().size != targets.size) throw BackupException("Duplicate backup destination")
        val byPath = manifest.entries.associateBy { it.path }
        val candidates = order.map { byPath.getValue(it) }.filterNot {
            val skip = it.path in localOnly || pluginPath(it.path) || targets.getValue(it) in protectedTargets
            if (skip) skipped += it.path
            skip
        }
        var wouldOverwrite = hasExistingData()
        ZipInputStream(snapshot.open()).use { zip ->
            for (entry in candidates) {
                checkActive()
                zip.advanceTo(entry.path)
                val target = targets.getValue(entry)
                if (target.exists() && !target.isFile) throw BackupException("Invalid backup destination")
                val compare = !replace && confirmedFingerprint == null && !wouldOverwrite && target.isFile
                if (entry.path.startsWith("shared_prefs/")) {
                    val fileName = entry.path.removePrefix("shared_prefs/")
                    val declared = manifest.decryptedPrefs[fileName].orEmpty()
                    BackupPrefs.validateAliases(fileName, declared)
                    val values = BackupPrefs.values(zip.readStructured(), declared)
                    val aliases = BackupPrefs.importAliases(fileName, values)
                    if (aliases.isNotEmpty()) prefAliases[fileName] = aliases
                    if (compare) {
                        val current = runCatching {
                            if (target.length() > maxBackupBytes) throw BackupTooLargeException()
                            BackupPrefs.values(target.readStructured(), aliases, cipherFor)
                        }.getOrNull()
                        wouldOverwrite = current != values
                    }
                } else {
                    if (entry.path == taskPath) {
                        val bytes = zip.readStructured()
                        if (!validTaskMemory(bytes)) {
                            // Older exports could contain install-bound ciphertext here.
                            recoveredTask = runCatching {
                                cipherFor(encryptedFiles.getValue(TASK_MEMORY_PATH)).decrypt(bytes)
                            }.getOrNull()?.takeIf(::validTaskMemory)
                            if (recoveredTask == null) {
                                if (entry.encrypted) throw BackupException("Invalid task memory backup")
                                skipped += taskPath
                                continue
                            }
                        }
                    }
                    if (compare) wouldOverwrite = localAlias(entry.path) != null || !matches(target, zip)
                }
            }
        }
        if ((confirmedFingerprint != null || !replace && wouldOverwrite) && confirmedFingerprint != fingerprint) {
            throw BackupOverwriteRequired(fingerprint)
        }
        val skippedPaths = skipped.toSet()
        val restored = candidates.filterNot { it.path in skippedPaths }
        val prefs = restored.mapNotNull { entry ->
            entry.path.takeIf { it.startsWith("shared_prefs/") && it.endsWith(".xml") }
                ?.removePrefix("shared_prefs/")?.removeSuffix(".xml")
        }.filter { '/' !in it }.toSet()
        checkActive()
        ZipInputStream(snapshot.open()).use { zip ->
            transaction.replaceStreaming(restored.map { it.path }, checkActive) { index, output ->
                val info = restored[index]
                zip.advanceTo(info.path)
                val alias = localAlias(info.path)
                when {
                    info.path == "files/$PROVIDER_KEYS_PATH" -> output.write(encryptProviderKeys(zip.readStructured()))
                    info.path.startsWith("shared_prefs/") -> {
                        val fileName = info.path.removePrefix("shared_prefs/")
                        val aliases = prefAliases[fileName].orEmpty()
                        val bytes = zip.readStructured()
                        output.write(if (aliases.isEmpty()) bytes else BackupPrefs.transformForImport(bytes, fileName, aliases, cipherFor))
                    }
                    alias != null -> {
                        val bytes = if (info.path == taskPath) recoveredTask ?: zip.readStructured() else zip.readStructured()
                        try {
                            output.write(cipherFor(alias).encrypt(bytes))
                        } catch (_: Exception) {
                            throw BackupException("Could not encrypt ${info.path}")
                        }
                    }
                    else -> zip.copyTo(output)
                }
            }
        }
        if (prefs.isNotEmpty()) runCatching { reloadPrefs(prefs) }
        val applied = restored.map { entry ->
            val alias = localAlias(entry.path)
            entry.copy(encrypted = alias != null || entry.path.removePrefix("shared_prefs/") in prefAliases, alias = alias)
        }
        manifest.copy(entries = applied, decryptedPrefs = prefAliases, excluded = manifest.excluded + skipped).also(onRestored)
    }

    private fun validTaskMemory(bytes: ByteArray): Boolean = runCatching {
        json.decodeFromString<List<TaskMemory>>(bytes.decodeToString(throwOnInvalidSequence = true))
    }.isSuccess

    private fun localAlias(path: String): String? = when {
        path == "files/$PROVIDER_KEYS_PATH" -> PROVIDER_KEYS_ALIAS
        path.startsWith("files/") -> encryptedFiles[path.removePrefix("files/")]
        else -> null
    }

    // Plugins contain executable code and their activation state. Never transfer consent.
    private fun pluginPath(path: String) = path == "files/plugins" || path.startsWith("files/plugins/")

    /** Only replay the already verified, immutable snapshot. Manifest and data order can differ. */
    private fun ZipInputStream.advanceTo(path: String) {
        while (true) {
            val entry = nextEntry ?: throw BackupException("Missing staged entry")
            if (entry.name == path) return
        }
    }

    private fun matches(target: File, input: InputStream): Boolean = try {
        java.io.DataInputStream(target.inputStream().buffered()).use { existing ->
            val left = ByteArray(DEFAULT_BUFFER_SIZE)
            val right = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(left)
                if (count == -1) break
                existing.readFully(right, 0, count)
                if ((0 until count).any { left[it] != right[it] }) return@use false
            }
            existing.read() == -1
        }
    } catch (_: java.io.IOException) {
        false
    }

    /** Files to include, as (ZIP path, file), in deterministic order. */
    private fun collectFiles(): List<Pair<String, File>> {
        if (!filesDir.isDirectory) return emptyList()
        val protectedTargets = localOnly.map(::targetFile).toSet()
        return filesDir.walkTopDown()
            .onEnter { dir -> dir == filesDir || (dir != File(filesDir, "plugins") && dir.name !in excludedDirs && !java.nio.file.Files.isSymbolicLink(dir.toPath())) }
            .filter { it.isFile && !it.name.endsWith(".tmp") && !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            .map { file -> "files/${file.relativeTo(filesDir).invariantSeparatorsPath}" to file }
            .filterNot { (path, file) -> pluginPath(path) || path in localOnly || file.canonicalFile in protectedTargets }
            .sortedBy { it.first }
            .toList()
    }

    private fun targetFile(zipPath: String): File {
        val root = when {
            zipPath.startsWith("files/") -> filesDir
            zipPath.startsWith("shared_prefs/") -> sharedPrefsDir
            else -> throw BackupException("Backup entry has an unexpected path: $zipPath")
        }
        val rel = zipPath.substringAfter('/')
        val target = File(root, rel)
        val canonicalRoot = root.canonicalFile
        val canonicalTarget = target.canonicalFile
        if (!canonicalTarget.path.startsWith(canonicalRoot.path + File.separator) ||
            canonicalTarget != File(canonicalRoot, rel)) {
            throw BackupException("Backup entry escapes its directory: $zipPath")
        }
        return canonicalTarget
    }

    /** provider-keys.json: JSON map providerId -> base64(ciphertext). Returns plaintext JSON + skipped ids. */
    private fun decryptProviderKeys(bytes: ByteArray): Pair<ByteArray, List<String>> {
        val root = try {
            json.decodeFromString<JsonObject>(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            throw BackupException("provider-keys.json is not valid JSON")
        }
        val cipher = cipherFor(PROVIDER_KEYS_ALIAS)
        val skipped = mutableListOf<String>()
        val plain = buildJsonObject {
            root.entries.forEach { (id, value) ->
                val decrypted = runCatching {
                    String(cipher.decrypt(Base64.getDecoder().decode(value.jsonPrimitive.content)), Charsets.UTF_8)
                }.getOrNull()
                if (decrypted == null) skipped += id else put(id, decrypted)
            }
        }
        return json.encodeToString(plain).toByteArray(Charsets.UTF_8) to skipped
    }

    /** Re-encrypt a plaintext provider-keys.json (as written by [decryptProviderKeys]) for this install. */
    private fun encryptProviderKeys(bytes: ByteArray): ByteArray {
        val root = try {
            json.decodeFromString<JsonObject>(String(bytes, Charsets.UTF_8))
        } catch (e: Exception) {
            throw BackupException("provider-keys.json in the backup is not valid JSON")
        }
        val cipher = cipherFor(PROVIDER_KEYS_ALIAS)
        val encrypted = buildJsonObject {
            root.entries.forEach { (id, value) ->
                val plain = value.jsonPrimitive.content.toByteArray(Charsets.UTF_8)
                put(id, Base64.getEncoder().encodeToString(cipher.encrypt(plain)))
            }
        }
        return json.encodeToString(encrypted).toByteArray(Charsets.UTF_8)
    }

    private data class Inventory(val manifest: BackupManifest, val order: List<String>)

    /** Validate paths, CRCs, metadata and expanded sizes without retaining file bodies. */
    private fun readBackup(snapshot: BackupEnvelope): Inventory {
        val payloads = mutableListOf<String>()
        var total = 0L
        var pathChars = 0L
        var manifestBytes: ByteArray? = null
        val seenPaths = mutableSetOf<String>()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        try {
            ZipInputStream(snapshot.open()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (name.isBlank() || name.contains("..") || name.contains('\\') || name.startsWith("/") || name.endsWith("/")) {
                        throw BackupException("Backup has an unsafe entry name: $name")
                    }
                    if (!seenPaths.add(name)) throw BackupException("Backup contains the same entry twice")
                    pathChars += name.length
                    if (pathChars > MAX_STRUCTURED || name.length > 4096 || seenPaths.size > MAX_ENTRIES + 1) throw BackupTooLargeException()
                    if (name == MANIFEST_PATH) {
                        val bytes = zip.readStructured()
                        manifestBytes = bytes
                        total += bytes.size
                        if (total > maxBackupBytes) throw BackupTooLargeException()
                    } else {
                        payloads += name
                        val structured = localAlias(name) != null || name.startsWith("shared_prefs/")
                        var size = 0L
                        while (true) {
                            checkActive()
                            val count = zip.read(buffer)
                            if (count == -1) break
                            total += count
                            size += count
                            if (total > maxBackupBytes || (structured && size > MAX_STRUCTURED)) throw BackupTooLargeException()
                        }
                    }
                    zip.closeEntry()
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: java.util.concurrent.CancellationException) {
            throw e
        } catch (_: Exception) {
            throw BackupException("Could not read the backup file")
        }
        val manifest = try {
            json.decodeFromString<BackupManifest>(String(manifestBytes ?: throw BackupException("Backup has no manifest.json"), Charsets.UTF_8))
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("Backup manifest is not valid")
        }
        if (manifest.formatVersion != BackupManifest.CURRENT_FORMAT_VERSION) {
            throw BackupException(
                "This backup is format version ${manifest.formatVersion}, this build only understands version ${BackupManifest.CURRENT_FORMAT_VERSION}",
            )
        }
        if (manifest.entries.any { it.path == MANIFEST_PATH }) {
            throw BackupException("Backup manifest lists manifest.json as data")
        }
        val seen = mutableSetOf<String>()
        manifest.entries.forEach { info ->
            if (!seen.add(info.path)) throw BackupException("Backup lists ${info.path} twice")
            if (!info.path.startsWith("files/") && !info.path.startsWith("shared_prefs/")) {
                throw BackupException("Backup entry has an unexpected path: ${info.path}")
            }
            val parts = info.path.substringAfter('/').split('/')
            if (parts.any { it.isBlank() || it == "." || it.any(Char::isISOControl) }) {
                throw BackupException("Invalid backup path")
            }
            if (info.path.startsWith("files/")) {
                if (parts.dropLast(1).any { it in excludedDirs } || parts.last().endsWith(".tmp")) {
                    throw BackupException("Excluded backup path")
                }
                if (info.path !in localOnly && localAlias(info.path) == null && (info.encrypted || info.alias != null)) {
                    throw BackupException("Unrecognized encrypted backup entry")
                }
            } else if (parts.size != 1 || !parts.single().endsWith(".xml")) {
                throw BackupException("Invalid preference destination")
            }
        }
        val payloadPaths = payloads.toSet()
        val manifestPaths = manifest.entries.map { it.path }.toSet()
        if (payloadPaths != manifestPaths) {
            val missing = (manifestPaths - payloadPaths).firstOrNull()
            val extra = (payloadPaths - manifestPaths).firstOrNull()
            throw BackupException(
                "Backup file list does not match its manifest" +
                    (missing?.let { ": missing $it" } ?: extra?.let { ": unexpected $it" } ?: ""),
            )
        }
        return Inventory(manifest, payloads)
    }
}
