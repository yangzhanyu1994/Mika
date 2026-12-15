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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * A portable backup of Mika: a plain ZIP file, no password.
 *
 * Why this exists: secrets are AES-GCM encrypted with AndroidKeyStore keys, and uninstall
 * invalidates those keys, so raw files cannot be carried to a differently signed install.
 * Export runs while the old install is still installed, decrypts transferable secrets with its
 * KeyStore keys, and packs the plaintext into one ZIP. Import on the fresh install
 * re-encrypts every secret under the new install's fresh KeyStore keys.
 *
 * The ZIP contains transferable secrets in plaintext. It must never be uploaded anywhere;
 * the UI warns the user to keep it private and delete it after importing.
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
        /** Largest backup the import will read into memory. */
        const val MAX_BACKUP_BYTES: Long = 128L * 1024 * 1024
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

        fun create(context: android.content.Context): BackupEngine {
            val app = context.applicationContext
            return BackupEngine(
                filesDir = app.filesDir,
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

    /**
     * Write a backup ZIP to [output] and return its manifest. The ZIP holds the decrypted
     * plaintext of eligible files; callers must not upload or log it. A file that cannot be
     * decrypted fails the whole export, except provider keys (see [BackupManifest.skippedProviderKeys]).
     */
    fun export(output: OutputStream): BackupManifest = export { output }

    /** Do not open the user's document until the entire payload has passed the import size limit. */
    fun export(openOutput: () -> OutputStream): BackupManifest = synchronized(restoreLock) {
        transaction.recover()
        val entries = mutableListOf<BackupEntryInfo>()
        val decryptedPrefs = mutableMapOf<String, Map<String, String>>()
        val skippedProviderKeys = mutableListOf<String>()
        val skippedPrefs = mutableMapOf<String, List<String>>()
        val payloads = mutableListOf<Pair<String, ByteArray>>()
        var total = 0L
        fun addPayload(path: String, bytes: ByteArray) {
            total += bytes.size
            if (total > maxBackupBytes) throw BackupTooLargeException()
            payloads += path to bytes
        }


        collectFiles().forEach { (zipPath, file) ->
            val rel = zipPath.removePrefix("files/")
            if (file.length() > maxBackupBytes) throw BackupTooLargeException()
            val bytes = try {
                file.readBytes()
            } catch (e: Exception) {
                throw BackupException("Could not read ${file.name}: ${e.message}")
            }
            when {
                rel == PROVIDER_KEYS_PATH -> {
                    val (plain, skipped) = decryptProviderKeys(bytes)
                    skippedProviderKeys += skipped
                    addPayload(zipPath, plain)
                    entries += BackupEntryInfo(zipPath, encrypted = true, alias = PROVIDER_KEYS_ALIAS)
                }
                encryptedFiles.containsKey(rel) -> {
                    val alias = encryptedFiles.getValue(rel)
                    val plain = try {
                        cipherFor(alias).decrypt(bytes)
                    } catch (_: Exception) {
                        throw BackupException("Could not decrypt $rel: the backup cannot be completed")
                    }
                    addPayload(zipPath, plain)
                    entries += BackupEntryInfo(zipPath, encrypted = true, alias = alias)
                }
                else -> {
                    addPayload(zipPath, bytes)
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
                val bytes = try {
                    file.readBytes()
                } catch (e: Exception) {
                    throw BackupException("Could not read ${file.name}: ${e.message}")
                }
                val (plain, transformed, skipped) = BackupPrefs.transformForExport(bytes, file.name, cipherFor)
                if (transformed.isNotEmpty()) decryptedPrefs[file.name] = transformed
                if (skipped.isNotEmpty()) skippedPrefs[file.name] = skipped
                addPayload(zipPath, plain)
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
                listOf("noBackupFilesDir/adb/ (wireless-debugging key, must re-pair)") + localOnly,
        )
        val manifestBytes = json.encodeToString(manifest).toByteArray(Charsets.UTF_8)
        if (total + manifestBytes.size > maxBackupBytes) throw BackupTooLargeException()
        ZipOutputStream(openOutput()).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST_PATH))
            zip.write(manifestBytes)
            zip.closeEntry()
            payloads.forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        manifest
    }

    /** Read and validate a backup without writing anything. Throws [BackupException] when invalid. */
    fun inspect(input: InputStream): BackupManifest = readBackup(input).first

    /**
     * Restore a backup. Validates the whole ZIP (manifest, version, entry list, paths) before
     * writing anything. With [replace] false, overwriting local data needs confirmation.
     * Returns the manifest of the restored backup.
     */
    fun import(input: InputStream, replace: Boolean = false): BackupManifest =
        import(input, confirmedFingerprint = null, replace = replace)

    /** The interactive confirmation authorizes the selected archive, not another file at the URI. */
    internal fun importConfirmed(input: InputStream, fingerprint: String): BackupManifest =
        import(input, confirmedFingerprint = fingerprint, replace = false)

    private fun import(input: InputStream, confirmedFingerprint: String?, replace: Boolean): BackupManifest = synchronized(restoreLock) {
        transaction.recover()
        val (manifest, payloads) = readBackup(input)
        val byPath = payloads.toMap(mutableMapOf())
        val skipped = mutableListOf<String>()
        val prefAliases = mutableMapOf<String, Map<String, String>>()
        // Older exports could contain the install-bound ciphertext at the actual task path.
        // Restore it only if still readable. Never double-encrypt it over a working local cache.
        val taskPath = "files/$TASK_MEMORY_PATH"
        byPath[taskPath]?.let { bytes ->
            if (!validTaskMemory(bytes)) {
                val recovered = runCatching {
                    cipherFor(encryptedFiles.getValue(TASK_MEMORY_PATH)).decrypt(bytes)
                }.getOrNull()?.takeIf(::validTaskMemory)
                if (recovered != null) byPath[taskPath] = recovered
                else if (manifest.entries.single { it.path == taskPath }.encrypted)
                    throw BackupException("Invalid task memory backup")
                else skipped += taskPath
            }
        }
        val protectedTargets = localOnly.map(::targetFile).toSet()
        val targets = manifest.entries.associateWith { targetFile(it.path) }
        if (targets.values.toSet().size != targets.size) throw BackupException("Duplicate backup destination")
        // Preserve this device's authorization and review state even when importing a legacy ZIP.
        val restored = manifest.entries.filterNot {
            it.path in localOnly || it.path in skipped || targets.getValue(it) in protectedTargets
        }
        var wouldOverwrite = hasExistingData()
        for (entry in restored) {
            val target = targets.getValue(entry)
            val bytes = byPath.getValue(entry.path)
            if (target.exists() && !target.isFile) throw BackupException("Invalid backup destination")
            if (entry.path.startsWith("shared_prefs/")) {
                val fileName = entry.path.removePrefix("shared_prefs/")
                if ('/' in fileName || !fileName.endsWith(".xml")) throw BackupException("Invalid preference destination")
                val declared = manifest.decryptedPrefs[fileName].orEmpty()
                BackupPrefs.validateAliases(fileName, declared)
                val values = BackupPrefs.values(bytes, declared)
                val aliases = BackupPrefs.importAliases(fileName, values)
                if (aliases.isNotEmpty()) prefAliases[fileName] = aliases
                if (!replace && confirmedFingerprint == null && !wouldOverwrite && target.isFile) {
                    // Damaged/unreadable local XML can be restored only after confirmation.
                    val current = runCatching {
                        if (target.length() > maxBackupBytes) throw BackupTooLargeException()
                        BackupPrefs.values(target.readBytes(), aliases, cipherFor)
                    }.getOrNull()
                    wouldOverwrite = current != values
                }
            } else if (!replace && confirmedFingerprint == null && !wouldOverwrite && target.isFile) {
                wouldOverwrite = localAlias(entry.path) != null || target.length() != bytes.size.toLong() ||
                    runCatching { !target.readBytes().contentEquals(bytes) }.getOrDefault(true)
            }
        }
        if (confirmedFingerprint != null || !replace && wouldOverwrite) {
            val currentFingerprint = fingerprint(manifest, payloads)
            if (confirmedFingerprint != currentFingerprint) throw BackupOverwriteRequired(currentFingerprint)
        }
        val prefs = restored.mapNotNull { entry ->
            entry.path.takeIf { it.startsWith("shared_prefs/") && it.endsWith(".xml") }
                ?.removePrefix("shared_prefs/")?.removeSuffix(".xml")
        }.filter { '/' !in it }.toSet()
        transaction.replace(restored.map { it.path }) { index ->
            val info = restored[index]
            val bytes = byPath.getValue(info.path)
            val alias = localAlias(info.path)
            when {
                info.path == "files/$PROVIDER_KEYS_PATH" -> encryptProviderKeys(bytes)
                // Each encrypted preference key has its own locally registered alias.
                info.path.startsWith("shared_prefs/") -> {
                    val fileName = info.path.removePrefix("shared_prefs/")
                    val aliases = prefAliases[fileName].orEmpty()
                    if (aliases.isEmpty()) bytes
                    else BackupPrefs.transformForImport(bytes, fileName, aliases, cipherFor)
                }
                alias != null -> {
                    try {
                        cipherFor(alias).encrypt(bytes)
                    } catch (e: Exception) {
                        throw BackupException("Could not encrypt ${info.path}: ${e.message}")
                    }
                }
                else -> bytes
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

    private fun fingerprint(manifest: BackupManifest, payloads: List<Pair<String, ByteArray>>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        fun add(bytes: ByteArray) {
            digest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(bytes.size).array())
            digest.update(bytes)
        }
        add(json.encodeToString(manifest).encodeToByteArray())
        payloads.forEach { (path, bytes) ->
            add(path.encodeToByteArray())
            add(bytes)
        }
        return Base64.getEncoder().encodeToString(digest.digest())
    }

    /** Files to include, as (ZIP path, file), in deterministic order. */
    private fun collectFiles(): List<Pair<String, File>> {
        if (!filesDir.isDirectory) return emptyList()
        val protectedTargets = localOnly.map(::targetFile).toSet()
        return filesDir.walkTopDown()
            .onEnter { dir -> dir == filesDir || (dir.name !in excludedDirs && !java.nio.file.Files.isSymbolicLink(dir.toPath())) }
            .filter { it.isFile && !it.name.endsWith(".tmp") && !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            .map { file -> "files/${file.relativeTo(filesDir).invariantSeparatorsPath}" to file }
            .filterNot { (path, file) -> path in localOnly || file.canonicalFile in protectedTargets }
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
            throw BackupException("provider-keys.json is not valid JSON: ${e.message}")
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
            throw BackupException("provider-keys.json in the backup is not valid JSON: ${e.message}")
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

    /** Read a whole backup into memory and validate it. Returns (manifest, payloads). */
    private fun readBackup(input: InputStream): Pair<BackupManifest, List<Pair<String, ByteArray>>> {
        val payloads = mutableListOf<Pair<String, ByteArray>>()
        var total = 0L
        var manifestBytes: ByteArray? = null
        val seenPaths = mutableSetOf<String>()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    if (name.isBlank() || name.contains("..") || name.contains('\\') || name.startsWith("/") || name.endsWith("/")) {
                        throw BackupException("Backup has an unsafe entry name: $name")
                    }
                    if (!seenPaths.add(name)) throw BackupException("Backup contains the same entry twice")
                    val output = ByteArrayOutputStream()
                    while (true) {
                        val count = zip.read(buffer)
                        if (count == -1) break
                        total += count
                        if (total > maxBackupBytes) throw BackupTooLargeException()
                        output.write(buffer, 0, count)
                    }
                    val bytes = output.toByteArray()
                    if (name == MANIFEST_PATH) manifestBytes = bytes else payloads += name to bytes
                    zip.closeEntry()
                }
            }
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("Could not read the backup file: ${e.message}")
        }
        val manifest = try {
            json.decodeFromString<BackupManifest>(String(manifestBytes ?: throw BackupException("Backup has no manifest.json"), Charsets.UTF_8))
        } catch (e: BackupException) {
            throw e
        } catch (e: Exception) {
            throw BackupException("Backup manifest is not valid: ${e.message}")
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
        val payloadPaths = payloads.map { it.first }.toSet()
        val manifestPaths = manifest.entries.map { it.path }.toSet()
        if (payloadPaths != manifestPaths) {
            val missing = (manifestPaths - payloadPaths).firstOrNull()
            val extra = (payloadPaths - manifestPaths).firstOrNull()
            throw BackupException(
                "Backup file list does not match its manifest" +
                    (missing?.let { ": missing $it" } ?: extra?.let { ": unexpected $it" } ?: ""),
            )
        }
        return manifest to payloads
    }
}
