package com.wangzan101.mika.backup

import com.wangzan101.mika.core.memory.TaskMemory
import com.wangzan101.mika.memory.TaskMemoryFile
import com.wangzan101.mika.settings.AesGcmKeyCipher
import com.wangzan101.mika.settings.KeyCipher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.crypto.KeyGenerator

/**
 * Export/import round-trip with two different keys: the export key stands for the old
 * install's KeyStore keys, the import key for the fresh install's. A real restore must
 * survive the keys changing, which is exactly what an uninstall does.
 */
class BackupEngineTest {
    @get:Rule val tmp = TemporaryFolder()

    private val tasks = listOf(TaskMemory("note", "Example", "Done", emptyList(), emptyList(), 1L, emptyList()))
    private val exportKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val importKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val exportCipher: KeyCipher = AesGcmKeyCipher { exportKey }
    private val importCipher: KeyCipher = AesGcmKeyCipher { importKey }

    private fun engine(filesDir: File, prefsDir: File, cipher: KeyCipher) =
        BackupEngine(filesDir, prefsDir, { cipher }, appVersionName = "0.1.43", appVersionCode = 48)

    private fun File.write(rel: String, bytes: ByteArray): File =
        File(this, rel).also { it.parentFile.mkdirs(); it.writeBytes(bytes) }

    private fun File.write(rel: String, text: String): File = write(rel, text.toByteArray(Charsets.UTF_8))

    private fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    /** A realistic source install: plain files, encrypted files, and encrypted prefs values. */
    private fun buildSource(filesDir: File, prefsDir: File) {
        filesDir.write("settings/providers.json", """{"services":[],"providers":[{"id":"c1"}]}""")
        filesDir.write("settings/personas.json", """{"version":1,"personas":[{"id":"p1","name":"Reviewer"}]}""")
        val keysJson = """{"p1":"${b64(exportCipher.encrypt("sk-secret-1".toByteArray()))}"}"""
        filesDir.write("settings/provider-keys.json", keysJson)
        filesDir.write("settings/mcp.json", """{"enabled":false}""")
        filesDir.write("settings/decision-model.bin", exportCipher.encrypt("""{"enabled":true,"apiKey":"jev-key"}""".toByteArray()))
        filesDir.write("conversations/abc.json", """{"messages":[]}""")
        filesDir.write("conversations/abc.title", "Hello")
        filesDir.write("runs/r1/run.json", """{"id":"r1"}""")
        filesDir.write("runs/r1/events.jsonl", """{"e":1}""" + "\n")
        filesDir.write("skills/personal/notes/SKILL.md", "# Notes\nDo things.")
        filesDir.write("skills/personal/notes/meta.json", """{"name":"notes"}""")
        filesDir.write("memory/memory.bin", exportCipher.encrypt("memory-plain".toByteArray()))
        filesDir.write("memory/profile.bin", exportCipher.encrypt("profile-plain".toByteArray()))
        TaskMemoryFile(filesDir, exportCipher) { 1L }.save(tasks)
        filesDir.write("proactive/topics.bin", exportCipher.encrypt("topics-plain".toByteArray()))
        filesDir.write("proactive/contacts.bin", exportCipher.encrypt("contacts-plain".toByteArray()))
        filesDir.write("proactive/digest.bin", exportCipher.encrypt("digest-plain".toByteArray()))
        filesDir.write("proactive/journal.bin", exportCipher.encrypt("journal-plain".toByteArray()))
        filesDir.write("workflows-v1.bin", exportCipher.encrypt("""{"templates":[],"runs":[]}""".toByteArray()))
        filesDir.write("saved-checklists-v1.bin", exportCipher.encrypt("""[]""".toByteArray()))
        filesDir.write("sms-login-consent.txt", exportCipher.encrypt("""{"version":2,"enabled":false}""".toByteArray()))
        prefsDir.write(
            "web_search.xml",
            """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name="enabled" value="true" /><string name="api_key_encrypted_you">${b64(exportCipher.encrypt("you-key".toByteArray()))}</string><string name="api_key_encrypted">${b64(exportCipher.encrypt("legacy-search-key".toByteArray()))}</string><string name="endpoint_you">https://you.example</string></map>""",
        )
        prefsDir.write(
            "web_fetch.xml",
            """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><boolean name="enabled" value="true" /><string name="api_key_encrypted_tinyfish">${b64(exportCipher.encrypt("tf-key".toByteArray()))}</string></map>""",
        )
        prefsDir.write(
            "feature_flags.xml",
            """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="speech_doubao_credentials_encrypted">${b64(exportCipher.encrypt("""{"apiKey":"db-key"}""".toByteArray()))}</string><string name="voice_settings">{"enabled":true}</string><boolean name="personal_start" value="false" /></map>""",
        )
        prefsDir.write(
            "mika_call_history.xml",
            """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="encrypted_calls_v1">${b64(exportCipher.encrypt("""[{"id":"c1"}]""".toByteArray()))}</string></map>""",
        )
        prefsDir.write(
            "device_directory_hints.xml",
            """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="directories_v1">[]</string></map>""",
        )
        prefsDir.write(
            "plain.xml",
            """<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name="nickname">Vagif</string></map>""",
        )
    }

    private fun exportBytes(filesDir: File, prefsDir: File): ByteArray {
        val out = ByteArrayOutputStream()
        engine(filesDir, prefsDir, exportCipher).export(out)
        return out.toByteArray()
    }

    @Test fun oversizedBackupDoesNotOpenDestination() {
        val files = tmp.newFolder("oversize-files")
        val prefs = tmp.newFolder("oversize-prefs")
        files.write("payload", ByteArray(200))
        var opened = false
        try {
            BackupEngine(files, prefs, { exportCipher }, maxBackupBytes = 128).export {
                opened = true
                ByteArrayOutputStream()
            }
            fail("oversized export should fail")
        } catch (_: BackupTooLargeException) {
            assertFalse(opened)
        }
    }

    @Test fun restoresPreferencesOnDiskBeforeReloadAndNotifyingUi() {
        val files = tmp.newFolder("reload-files")
        val prefs = tmp.newFolder("reload-prefs")
        val xml = """<?xml version="1.0" encoding="UTF-8"?><map><string name="mode">NEW</string></map>"""
        prefs.write("plain.xml", xml)
        val zip = exportBytes(files, prefs)
        val dst = tmp.newFolder("reload-destination")
        dst.write("plain.xml", xml.replace("NEW", "OLD"))
        val calls = mutableListOf<String>()
        BackupEngine(tmp.newFolder("reload-dst-files"), dst, { importCipher },
            onRestored = { calls += "notified" },
            reloadPrefs = { names ->
                assertEquals(setOf("plain"), names)
                assertTrue(File(dst, "plain.xml").readText().contains("NEW"))
                calls += "reloaded"
            },
        ).import(ByteArrayInputStream(zip), replace = true)
        assertEquals(listOf("reloaded", "notified"), calls)
    }

    @Test fun roundTripRestoresProvidersChatsSkillsAndMemory() {
        val srcFiles = tmp.newFolder("src-files")
        val srcPrefs = tmp.newFolder("src-prefs")
        buildSource(srcFiles, srcPrefs)
        val zip = exportBytes(srcFiles, srcPrefs)

        val dstFiles = tmp.newFolder("dst-files")
        val dstPrefs = tmp.newFolder("dst-prefs")
        val dst = engine(dstFiles, dstPrefs, importCipher)
        val manifest = dst.import(ByteArrayInputStream(zip), replace = false)

        assertEquals(1, manifest.formatVersion)
        assertEquals("0.1.43", manifest.appVersionName)
        assertEquals(48L, manifest.appVersionCode)
        assertTrue(manifest.entries.any { it.path == "files/settings/providers.json" && !it.encrypted })
        assertTrue(manifest.entries.any { it.path == "files/settings/personas.json" && !it.encrypted })
        assertTrue(manifest.entries.any { it.path == "files/settings/provider-keys.json" && it.encrypted })
        assertTrue(manifest.entries.any { it.path == "files/settings/decision-model.bin" && it.encrypted && it.alias == "mika-decision-key" })
        assertTrue(manifest.entries.any { it.path == "files/memory/memory.bin" && it.encrypted && it.alias == "mika-memory" })
        assertTrue(manifest.entries.any { it.path == "files/proactive/topics.bin" && it.alias == "mika-proactive-topics" })
        assertTrue(manifest.entries.any { it.path == "files/workflows-v1.bin" && it.encrypted && it.alias == "mika-workflows" })
        assertTrue(manifest.entries.any { it.path == "files/saved-checklists-v1.bin" && it.encrypted && it.alias == "mika-saved-checklists" })
        assertTrue(manifest.entries.none { it.path == "files/sms-login-consent.txt" })
        assertTrue("files/sms-login-consent.txt" in manifest.excluded)
        assertTrue(manifest.skippedProviderKeys.isEmpty())
        assertTrue(manifest.skippedPrefs.isEmpty())

        assertEquals("""{"services":[],"providers":[{"id":"c1"}]}""", File(dstFiles, "settings/providers.json").readText())
        assertEquals("""{"version":1,"personas":[{"id":"p1","name":"Reviewer"}]}""", File(dstFiles, "settings/personas.json").readText())
        // Provider keys were decrypted on export and re-encrypted with the new install's key.
        val keysText = File(dstFiles, "settings/provider-keys.json").readText()
        val encoded = keysText.substringAfter("\"p1\":\"").substringBefore("\"")
        assertEquals("sk-secret-1", String(importCipher.decrypt(Base64.getDecoder().decode(encoded))))
        assertNotEquals(exportCipher, importCipher)

        assertEquals("""{"messages":[]}""", File(dstFiles, "conversations/abc.json").readText())
        assertEquals("Hello", File(dstFiles, "conversations/abc.title").readText())
        assertEquals("""{"id":"r1"}""", File(dstFiles, "runs/r1/run.json").readText())
        assertEquals("# Notes\nDo things.", File(dstFiles, "skills/personal/notes/SKILL.md").readText())
        assertEquals("""{"enabled":true,"apiKey":"jev-key"}""", String(importCipher.decrypt(File(dstFiles, "settings/decision-model.bin").readBytes())))
        assertEquals("memory-plain", String(importCipher.decrypt(File(dstFiles, "memory/memory.bin").readBytes())))
        assertEquals("profile-plain", String(importCipher.decrypt(File(dstFiles, "memory/profile.bin").readBytes())))
        assertTrue(manifest.entries.any { it.path == "files/task_memory/task_memory.bin" && it.encrypted && it.alias == "mika-memory" })
        assertEquals(tasks, TaskMemoryFile(dstFiles, importCipher) { 1L }.load())
        assertEquals("topics-plain", String(importCipher.decrypt(File(dstFiles, "proactive/topics.bin").readBytes())))
        assertEquals("contacts-plain", String(importCipher.decrypt(File(dstFiles, "proactive/contacts.bin").readBytes())))
        assertEquals("""{"templates":[],"runs":[]}""", String(importCipher.decrypt(File(dstFiles, "workflows-v1.bin").readBytes())))
        assertEquals("""[]""", String(importCipher.decrypt(File(dstFiles, "saved-checklists-v1.bin").readBytes())))
        assertFalse(File(dstFiles, "sms-login-consent.txt").exists())

        // Prefs: encrypted values were decrypted on export and re-encrypted on import;
        // plain values survive untouched.
        val webSearch = File(dstPrefs, "web_search.xml").readText()
        assertTrue(webSearch.contains("api_key_encrypted_you"))
        val webKey = webSearch.substringAfter("api_key_encrypted_you\">").substringBefore("</string>")
        assertEquals("you-key", String(importCipher.decrypt(Base64.getDecoder().decode(webKey))))
        val legacyWebKey = webSearch.substringAfter("name=\"api_key_encrypted\">").substringBefore("</string>")
        assertEquals("legacy-search-key", String(importCipher.decrypt(Base64.getDecoder().decode(legacyWebKey))))
        assertTrue(webSearch.contains("endpoint_you\">https://you.example</string>"))
        assertTrue(webSearch.contains("name=\"enabled\" value=\"true\""))

        val webFetch = File(dstPrefs, "web_fetch.xml").readText()
        val fetchKey = webFetch.substringAfter("api_key_encrypted_tinyfish\">").substringBefore("</string>")
        assertEquals("tf-key", String(importCipher.decrypt(Base64.getDecoder().decode(fetchKey))))

        val flags = File(dstPrefs, "feature_flags.xml").readText()
        val doubao = flags.substringAfter("speech_doubao_credentials_encrypted\">").substringBefore("</string>")
        assertEquals("""{"apiKey":"db-key"}""", String(importCipher.decrypt(Base64.getDecoder().decode(doubao))))
        assertTrue(flags.contains("""voice_settings">{"enabled":true}</string>"""))

        val callHistoryPrefs = File(dstPrefs, "mika_call_history.xml").readText()
        val callHistoryEnc = callHistoryPrefs.substringAfter("encrypted_calls_v1\">").substringBefore("</string>")
        assertEquals("""[{"id":"c1"}]""", String(importCipher.decrypt(Base64.getDecoder().decode(callHistoryEnc))))

        assertTrue(File(dstPrefs, "device_directory_hints.xml").readText().contains("directories_v1"))
        assertTrue(File(dstPrefs, "plain.xml").readText().contains("nickname\">Vagif</string>"))
    }

    @Test fun localRulesRestoreSecretsEvenWhenOptionalEncryptionMetadataIsMissing() {
        val source = tmp.newFolder()
        val prefs = tmp.newFolder()
        TaskMemoryFile(source, exportCipher) { 1L }.save(tasks)
        source.write("settings/provider-keys.json", """{"demo":"${b64(exportCipher.encrypt("example".encodeToByteArray()))}"}""")
        prefs.write("web_search.xml", """<map><string name="api_key_encrypted">${b64(exportCipher.encrypt("sample".encodeToByteArray()))}</string></map>""")
        val archive = exportBytes(source, prefs)
        val entries = readZip(archive).toMutableMap()
        val dst = tmp.newFolder()
        val targetPrefs = tmp.newFolder()
        val aliases = mutableSetOf<String>()
        val restore = BackupEngine(dst, targetPrefs, { aliases += it; importCipher })
        val manifest = restore.inspect(ByteArrayInputStream(archive))
        val minimal = manifest.copy(
            entries = manifest.entries.map { it.copy(encrypted = false, alias = null) },
            decryptedPrefs = emptyMap(),
        )
        entries["manifest.json"] = kotlinx.serialization.json.Json
            .encodeToString(BackupManifest.serializer(), minimal).encodeToByteArray()
        restore.import(ByteArrayInputStream(writeZip(entries)))
        assertEquals(setOf("mika-memory", "mika-provider-keys", "mika-web-search-key"), aliases)
        assertEquals(tasks, TaskMemoryFile(dst, importCipher) { 1L }.load())
        val xml = File(targetPrefs, "web_search.xml").readText()
        val stored = xml.substringAfter("api_key_encrypted\">").substringBefore("</string>")
        assertEquals("sample", importCipher.decrypt(Base64.getDecoder().decode(stored)).decodeToString())
    }

    @Test fun legacyInstallBoundTaskCacheDoesNotReplaceUsableLocalMemory() {
        val source = tmp.newFolder()
        TaskMemoryFile(source, exportCipher) { 1L }.save(tasks)
        val path = "task_memory/task_memory.bin"
        val archive = exportBytes(source, tmp.newFolder())
        val entries = readZip(archive).toMutableMap()
        val dst = tmp.newFolder()
        val existing = tasks.map { it.copy(id = "local") }
        TaskMemoryFile(dst, importCipher) { 1L }.save(existing)
        val restore = engine(dst, tmp.newFolder(), importCipher)
        val manifest = restore.inspect(ByteArrayInputStream(archive))
        val legacy = manifest.copy(entries = listOf(BackupEntryInfo("files/$path", encrypted = false)))
        entries["manifest.json"] = kotlinx.serialization.json.Json
            .encodeToString(BackupManifest.serializer(), legacy).encodeToByteArray()
        entries["files/$path"] = File(source, path).readBytes()
        val result = restore.import(ByteArrayInputStream(writeZip(entries)), replace = true)
        assertTrue("files/$path" in result.excluded)
        assertEquals(existing, TaskMemoryFile(dst, importCipher) { 1L }.load())
    }

    @Test fun memoryExclusionsAreReencryptedForTheRestoredDevice() {
        val src = tmp.newFolder("memory-source")
        val dst = tmp.newFolder("memory-target")
        val exclusionPath = "memory/capture-exclusions.bin"
        val exclusions = """["content-fingerprint"]"""
        src.write(exclusionPath, exportCipher.encrypt(exclusions.encodeToByteArray()))

        val archive = exportBytes(src, tmp.newFolder("source-prefs"))
        val manifest = engine(dst, tmp.newFolder("target-prefs"), importCipher)
            .import(ByteArrayInputStream(archive), replace = false)

        assertTrue(manifest.entries.any { it.path == "files/$exclusionPath" && it.alias == "mika-memory" })
        assertEquals(exclusions, importCipher.decrypt(File(dst, exclusionPath).readBytes()).decodeToString())
    }

    @Test fun inspectDoesNotWriteAnything() {
        val srcFiles = tmp.newFolder("src-files")
        val srcPrefs = tmp.newFolder("src-prefs")
        buildSource(srcFiles, srcPrefs)
        val zip = exportBytes(srcFiles, srcPrefs)

        val dstFiles = tmp.newFolder("dst-files")
        val dstPrefs = tmp.newFolder("dst-prefs")
        val manifest = engine(dstFiles, dstPrefs, importCipher).inspect(ByteArrayInputStream(zip))
        assertEquals(1, manifest.formatVersion)
        assertFalse(dstFiles.exists() && dstFiles.listFiles()?.isNotEmpty() == true)
        assertTrue(dstPrefs.listFiles().isNullOrEmpty())
    }

    @Test fun corruptZipFailsAndChangesNothing() {
        val srcFiles = tmp.newFolder("src-files")
        val srcPrefs = tmp.newFolder("src-prefs")
        buildSource(srcFiles, srcPrefs)
        val zip = exportBytes(srcFiles, srcPrefs)
        val truncated = zip.copyOf(zip.size / 2)

        val dstFiles = tmp.newFolder("dst-files")
        val dstPrefs = tmp.newFolder("dst-prefs")
        try {
            engine(dstFiles, dstPrefs, importCipher).import(ByteArrayInputStream(truncated), replace = true)
            fail("truncated backup must be refused")
        } catch (_: BackupException) {
            // expected
        }
        assertTrue(dstFiles.listFiles().isNullOrEmpty())
        assertTrue(dstPrefs.listFiles().isNullOrEmpty())
    }

    @Test fun unknownFutureFormatVersionIsRefused() {
        val srcFiles = tmp.newFolder("src-files")
        val srcPrefs = tmp.newFolder("src-prefs")
        buildSource(srcFiles, srcPrefs)
        val zip = exportBytes(srcFiles, srcPrefs)

        // Rebuild the ZIP with the manifest's formatVersion bumped to 99.
        val entries = readZip(zip).toMutableMap()
        val manifest = entries.getValue("manifest.json").toString(Charsets.UTF_8)
            .replace("\"formatVersion\":1", "\"formatVersion\":99")
        entries["manifest.json"] = manifest.toByteArray(Charsets.UTF_8)
        val future = writeZip(entries)

        val dstFiles = tmp.newFolder("dst-files")
        val dstPrefs = tmp.newFolder("dst-prefs")
        try {
            engine(dstFiles, dstPrefs, importCipher).import(ByteArrayInputStream(future), replace = true)
            fail("future backup format must be refused")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("99"))
        }
        assertTrue(dstFiles.listFiles().isNullOrEmpty())
    }

    @Test fun existingDataIsRefusedWithoutReplace() {
        val srcFiles = tmp.newFolder("src-files")
        val srcPrefs = tmp.newFolder("src-prefs")
        buildSource(srcFiles, srcPrefs)
        val zip = exportBytes(srcFiles, srcPrefs)

        val dstFiles = tmp.newFolder("dst-files")
        val dstPrefs = tmp.newFolder("dst-prefs")
        dstFiles.write("conversations/old.json", "{}")
        try {
            engine(dstFiles, dstPrefs, importCipher).import(ByteArrayInputStream(zip), replace = false)
            fail("import over existing data must be refused without replace")
        } catch (_: BackupException) {
            // expected
        }
        assertEquals("{}", File(dstFiles, "conversations/old.json").readText())

        val manifest = engine(dstFiles, dstPrefs, importCipher).import(ByteArrayInputStream(zip), replace = true)
        assertEquals(1, manifest.formatVersion)
        assertEquals("""{"messages":[]}""", File(dstFiles, "conversations/abc.json").readText())
    }

    @Test fun equivalentPreferencesNeedNoConfirmation() {
        val source = tmp.newFolder("equivalent-source")
        source.write("plain.xml", """<map><int name="count" value="1"/><set name="items"><string>a</string><string>b</string></set></map>""")
        val archive = exportBytes(tmp.newFolder("equivalent-files"), source)
        val prefs = tmp.newFolder("equivalent-target")
        prefs.write("plain.xml", """<map>
            <set name="items"><string>b</string><string>a</string></set>
            <int name="count" value="1"/>
            </map>""".trimIndent())
        val result = engine(tmp.newFolder("equivalent-dest"), prefs, importCipher)
            .import(ByteArrayInputStream(archive))
        assertEquals(1, result.entries.size)
    }

    @Test fun equivalentEncryptedPreferencesComparePlaintext() {
        val source = tmp.newFolder("encrypted-match-source")
        val prefs = tmp.newFolder("encrypted-match-target")
        val fileName = "web_search.xml"
        fun preference(cipher: KeyCipher) = """<map><string name="api_key_encrypted">${b64(cipher.encrypt("test-value".encodeToByteArray()))}</string></map>"""
        source.write(fileName, preference(exportCipher))
        prefs.write(fileName, preference(importCipher))
        val archive = exportBytes(tmp.newFolder("encrypted-match-files"), source)
        val result = engine(tmp.newFolder("encrypted-match-dest"), prefs, importCipher)
            .import(ByteArrayInputStream(archive))
        assertEquals(1, result.entries.size)
    }

    @Test fun conflictingPreferencesStopBeforeWritingAndRequireExplicitConfirmation() {
        val source = tmp.newFolder("conflict-source")
        source.write("plain.xml", """<map><string name="label">new</string></map>""")
        val files = tmp.newFolder("conflict-source-files")
        files.write("settings/aux.txt", "new file")
        val archive = exportBytes(files, source)
        val prefs = tmp.newFolder("conflict-target")
        val original = """<map><string name="label">existing</string><string name="other">preserve until confirmed</string></map>"""
        val existing = prefs.write("plain.xml", original)
        val unrelated = prefs.write("unrelated.xml", """<map/>""")
        val dest = tmp.newFolder("conflict-dst")
        val completed = mutableListOf<BackupManifest>()
        val restore = BackupEngine(dest, prefs, { importCipher }, onRestored = { completed += it })

        val pending = runCatching { restore.import(ByteArrayInputStream(archive)) }.exceptionOrNull()
        assertTrue(pending is BackupOverwriteRequired)
        assertEquals(original, existing.readText()) // cancellation performs no import
        assertTrue(dest.listFiles().isNullOrEmpty())
        assertTrue(completed.isEmpty())

        val changedArchive = writeZip(readZip(archive).toMutableMap().apply {
            put("shared_prefs/plain.xml", """<map><string name="label">different archive</string></map>""".encodeToByteArray())
        })
        val mismatched = runCatching {
            restore.importConfirmed(ByteArrayInputStream(changedArchive), (pending as BackupOverwriteRequired).fingerprint)
        }.exceptionOrNull()
        assertTrue(mismatched is BackupOverwriteRequired)
        assertEquals(original, existing.readText())
        assertTrue(completed.isEmpty())

        val result = restore.importConfirmed(ByteArrayInputStream(archive), (pending as BackupOverwriteRequired).fingerprint)
        assertEquals(listOf(result), completed)
        assertTrue(existing.readText().contains(">new<"))
        assertFalse(existing.readText().contains("other"))
        assertEquals("<map/>", unrelated.readText())
        assertEquals("new file", File(dest, "settings/aux.txt").readText())
    }

    @Test fun validBackupCanRecoverCorruptLocalPreferenceAfterConfirmation() {
        val source = tmp.newFolder("recovery-source")
        source.write("plain.xml", """<map><boolean name="enabled" value="true"/></map>""")
        val archive = exportBytes(tmp.newFolder("recovery-files"), source)
        val prefs = tmp.newFolder("recovery-dst-prefs")
        val corrupted = prefs.write("plain.xml", "<map><string")
        val restore = engine(tmp.newFolder("recovery-dst-files"), prefs, importCipher)
        val pending = runCatching { restore.import(ByteArrayInputStream(archive)) }.exceptionOrNull()
        assertTrue(pending is BackupOverwriteRequired)
        assertEquals("<map><string", corrupted.readText())
        restore.importConfirmed(ByteArrayInputStream(archive), (pending as BackupOverwriteRequired).fingerprint)
        assertEquals(mapOf("enabled" to true), BackupPrefs.values(corrupted.readBytes()))
    }

    @Test fun corruptIncomingPreferencesNeverWriteAnyEntriesEvenWithReplace() {
        val files = tmp.newFolder("invalid-xml-source")
        files.write("settings/early.txt", "no partial writes")
        val prefs = tmp.newFolder("invalid-xml-source-prefs")
        prefs.write("plain.xml", "<map/>")
        val original = exportBytes(files, prefs)
        val cases = listOf(
            "<map><string",
            """<map><int name="count" value="not-an-int"/></map>""",
            """<!DOCTYPE map SYSTEM "file:///nonexistent"><map/>""",
            """<map><string name="name">a</string><string name="name">b</string></map>""",
        )
        val dest = tmp.newFolder("invalid-xml-dst")
        val target = tmp.newFolder("invalid-xml-dst-prefs")
        val existing = target.write("plain.xml", "<map/>")
        for (invalid in cases) {
            val archive = writeZip(readZip(original).toMutableMap().apply {
                put("shared_prefs/plain.xml", invalid.encodeToByteArray())
            })
            val failure = runCatching {
                engine(dest, target, importCipher).import(ByteArrayInputStream(archive), replace = true)
            }.exceptionOrNull()
            assertTrue(failure is BackupException && failure !is BackupOverwriteRequired)
            assertTrue(dest.listFiles().isNullOrEmpty())
            assertEquals("<map/>", existing.readText())
        }
    }

    @Test fun undecryptableFileFailsExportLoudly() {
        val srcFiles = tmp.newFolder("src-files")
        val srcPrefs = tmp.newFolder("src-prefs")
        buildSource(srcFiles, srcPrefs)
        // memory.bin encrypted with a key the export cipher does not have: GCM auth must fail.
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val otherCipher: KeyCipher = AesGcmKeyCipher { otherKey }
        srcFiles.write("memory/memory.bin", otherCipher.encrypt("memory-plain".toByteArray()))
        try {
            exportBytes(srcFiles, srcPrefs)
            fail("export with an undecryptable file must fail")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("memory.bin"))
        }
    }

    @Test fun undecryptableProviderKeyIsSkippedNotFatal() {
        val srcFiles = tmp.newFolder("src-files")
        val srcPrefs = tmp.newFolder("src-prefs")
        buildSource(srcFiles, srcPrefs)
        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val otherCipher: KeyCipher = AesGcmKeyCipher { otherKey }
        val keysJson = """{"p1":"${b64(otherCipher.encrypt("sk-secret-1".toByteArray()))}"}"""
        srcFiles.write("settings/provider-keys.json", keysJson)

        val out = ByteArrayOutputStream()
        val manifest = engine(srcFiles, srcPrefs, exportCipher).export(out)
        assertEquals(listOf("p1"), manifest.skippedProviderKeys)
        assertTrue(manifest.entries.any { it.path == "files/settings/provider-keys.json" })
    }

    @Test fun importReportsCompletionOnlyAfterRestoredFilesAreOnDisk() {
        val source = tmp.newFolder("report-src")
        source.write("settings/plain.json", "restored")
        val destination = tmp.newFolder("report-dst")
        val reports = mutableListOf<BackupManifest>()
        val e = BackupEngine(destination, tmp.newFolder("report-dst-prefs"), { importCipher },
            onRestored = { manifest ->
                assertEquals("restored", File(destination, "settings/plain.json").readText())
                reports += manifest
            },
        )
        val zip = exportBytes(source, tmp.newFolder("report-src-prefs"))
        e.inspect(ByteArrayInputStream(zip))
        e.export(ByteArrayOutputStream())
        assertTrue(reports.isEmpty())
        try {
            e.import(ByteArrayInputStream("not a ZIP".toByteArray()), replace = true)
            fail("invalid ZIP must be rejected")
        } catch (_: BackupException) {
            assertTrue(reports.isEmpty())
        }
        val restored = e.import(ByteArrayInputStream(zip), replace = true)
        assertEquals(listOf(restored), reports)
    }

    @Test fun localOnlyStateNeverLeavesTheDeviceOrGetsRestoredFromLegacyArchives() {
        val source = tmp.newFolder("private-source")
        val files = listOf("settings/device-access.bin", "discord/missed-dm.enc", "slack/missed-dm.enc", "sms-login-consent.txt")
        files.forEach { source.write(it, exportCipher.encrypt("synthetic-only".encodeToByteArray())) }
        source.write("other.txt", "portable")
        val zip = exportBytes(source, tmp.newFolder("private-prefs"))
        val entries = readZip(zip).toMutableMap()
        assertEquals(setOf("manifest.json", "files/other.txt"), entries.keys)
        val destination = tmp.newFolder("private-destination")
        val prefs = tmp.newFolder("private-destination-prefs")
        val restore = engine(destination, prefs, importCipher)
        val manifest = restore.inspect(ByteArrayInputStream(zip))
        assertTrue(files.all { "files/$it" in manifest.excluded })
        val legacy = files.map { path ->
            val name = "files/$path"
            entries[name] = "synthetic-only".encodeToByteArray()
            val alias = if (path == "settings/device-access.bin") "mika-device-access" else null
            BackupEntryInfo(name, alias != null, alias)
        }
        val legacyManifest = manifest.copy(entries = manifest.entries + legacy, excluded = emptyList())
        entries["manifest.json"] = kotlinx.serialization.json.Json
            .encodeToString(BackupManifest.serializer(), legacyManifest).encodeToByteArray()
        val archive = writeZip(entries)
        val result = restore.import(ByteArrayInputStream(archive), replace = true)
        assertEquals(listOf("files/other.txt"), result.entries.map { it.path })
        files.forEach { assertFalse(File(destination, it).exists()) }
        files.forEach { destination.write(it, "existing-install") }
        restore.import(ByteArrayInputStream(archive), replace = true)
        files.forEach { assertEquals("existing-install", File(destination, it).readText()) }
    }

    @Test fun lateEncryptionFailureLeavesFilesAndPreferencesAlone() {
        val src = tmp.newFolder("staging-source")
        src.write("a.txt", "new value")
        src.write("settings/decision-model.bin", exportCipher.encrypt("test".encodeToByteArray()))
        val prefs = tmp.newFolder("staging-prefs")
        prefs.write("sample.xml", "<map/>")
        val archive = exportBytes(src, prefs)
        val dst = tmp.newFolder("staging-target")
        val existing = dst.write("a.txt", "old value")
        val targetPrefs = tmp.newFolder("staging-target-prefs")
        val calls = mutableListOf<String>()
        val backup = BackupEngine(dst, targetPrefs, { error("synthetic encryption failure") },
            reloadPrefs = { calls += "reload" }, onRestored = { calls += "notify" })
        val failure = runCatching { backup.import(ByteArrayInputStream(archive), replace = true) }.exceptionOrNull()
        assertTrue(failure is BackupException)
        assertEquals("old value", existing.readText())
        assertTrue(targetPrefs.listFiles().isNullOrEmpty())
        assertTrue(calls.isEmpty())
    }

    @Test fun failureAfterMultipleReplacementsRollsBackExistingAndNewTargets() {
        val root = tmp.newFolder("commit-root")
        val stage = File(root, "stage")
        val old = root.write("files/previous", "original")
        val paths = listOf("files/previous", "files/added", "prefs/last")
        val transaction = RestoreTransaction(stage, { File(root, it) }) { index ->
            if (index == 2) throw java.io.IOException("synthetic storage failure")
        }
        val failure = runCatching { transaction.replace(paths) { "new".encodeToByteArray() } }.exceptionOrNull()
        assertTrue(failure is BackupException)
        assertEquals("original", old.readText())
        assertFalse(File(root, "files/added").exists())
        assertFalse(File(root, "prefs/last").exists())
        assertFalse(stage.exists())
    }

    @Test fun nextStartRecoversInterruptedCommitExactlyOnce() {
        val root = tmp.newFolder("crash-root")
        val stage = File(root, "stage")
        val old = root.write("files/previous", "original")
        val paths = listOf("files/previous", "prefs/added", "files/last")
        val interrupted = RestoreTransaction(stage, { File(root, it) }) { index ->
            if (index == 2) throw AssertionError("simulate process death without cleanup")
        }
        val failure = runCatching { interrupted.replace(paths) { "new".encodeToByteArray() } }.exceptionOrNull()
        assertTrue(failure is AssertionError)
        assertEquals("new", old.readText())
        assertTrue(File(root, "prefs/added").isFile)
        val fresh = RestoreTransaction(stage, { File(root, it) })
        fresh.recover()
        assertEquals("original", old.readText())
        assertFalse(File(root, "prefs/added").exists())
        assertFalse(File(root, "files/last").exists())
        assertFalse(stage.exists())
        old.writeText("after recovery")
        fresh.recover()
        assertEquals("after recovery", old.readText())
    }

    private fun syntheticPassword() = "test-only-口令".toCharArray()

    private fun protectedBackup(files: File, prefs: File): ByteArray {
        val output = ByteArrayOutputStream()
        engine(files, prefs, exportCipher).export(output, syntheticPassword())
        return output.toByteArray()
    }

    @Test fun protectedRoundTripKeepsLocalKeysAndBindsOverwriteToExactSnapshot() {
        val files = tmp.newFolder()
        val prefs = tmp.newFolder()
        buildSource(files, prefs)
        val archive = protectedBackup(files, prefs)
        val second = protectedBackup(files, prefs)
        assertFalse(archive.contentEquals(second))
        val destination = tmp.newFolder()
        val existing = destination.write("settings/providers.json", "preserve me")
        val restore = engine(destination, tmp.newFolder(), importCipher)
        assertTrue(restore.isEncrypted(archive.inputStream()))
        assertFalse(restore.isEncrypted(exportBytes(files, prefs).inputStream()))
        assertFalse(archive.decodeToString().contains("manifest.json"))
        assertTrue(restore.inspect(archive.inputStream(), syntheticPassword()).entries.isNotEmpty())
        val pending = runCatching {
            restore.import(archive.inputStream(), password = syntheticPassword())
        }.exceptionOrNull() as BackupOverwriteRequired
        assertTrue(runCatching {
            restore.importConfirmed(second.inputStream(), pending.fingerprint, syntheticPassword())
        }.exceptionOrNull() is BackupOverwriteRequired)
        assertEquals("preserve me", existing.readText())
        restore.importConfirmed(archive.inputStream(), pending.fingerprint, syntheticPassword())
        assertEquals(tasks, TaskMemoryFile(destination, importCipher) { 1L }.load())
        assertEquals("memory-plain", importCipher.decrypt(File(destination, "memory/memory.bin").readBytes()).decodeToString())
    }

    @Test fun noWritesOnMissingWrongPasswordTruncationTrailingBytesOrTamperedTag() {
        val files = tmp.newFolder()
        val prefs = tmp.newFolder()
        buildSource(files, prefs)
        files.write("large.dat", kotlin.random.Random(3).nextBytes(180_000))
        val archive = protectedBackup(files, prefs)
        val dst = tmp.newFolder()
        val targetPrefs = tmp.newFolder()
        val old = dst.write("settings/providers.json", "old")
        var accessed = false
        val restore = BackupEngine(dst, targetPrefs, { accessed = true; importCipher }, onRestored = { accessed = true })
        val changed = archive.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        val reordered = archive.copyOf().also {
            val first = 32
            val frame = 4 + 65536 + 16
            archive.copyInto(it, first, first + frame, first + 2 * frame)
            archive.copyInto(it, first + frame, first, first + frame)
        }
        for ((data, secret) in listOf(
            archive to null,
            archive to charArrayOf(),
            archive to "wrong-test".toCharArray(),
            changed to syntheticPassword(),
            reordered to syntheticPassword(),
            archive.copyOf(archive.size - 20) to syntheticPassword(),
            (archive + 0.toByte()) to syntheticPassword(),
            exportBytes(files, prefs) to syntheticPassword(),
        )) {
            val failure = runCatching { restore.import(data.inputStream(), true, secret) }.exceptionOrNull()
            assertTrue(failure is BackupAuthenticationFailed)
            assertFalse(failure?.message.orEmpty().contains("wrong-test"))
            assertFalse(accessed)
            assertEquals("old", old.readText())
            assertFalse(File(dst, "large.dat").exists())
            assertTrue(targetPrefs.listFiles().isNullOrEmpty())
            assertFalse(File(dst.parentFile, ".mika-backup-${dst.name}.tmp").exists())
        }
    }

    @Test fun cancelAndOversizeNeverPublishOrCommit() {
        val files = tmp.newFolder()
        val prefs = tmp.newFolder()
        files.write("a.dat", ByteArray(16384))
        val archive = protectedBackup(files, prefs)
        val dst = tmp.newFolder()
        val old = dst.write("a.dat", "unchanged")
        var opened = false
        val limited = BackupEngine(files, prefs, { exportCipher }, maxBackupBytes = 1024)
        assertTrue(runCatching {
            limited.export(syntheticPassword()) { opened = true; ByteArrayOutputStream() }
        }.exceptionOrNull() is BackupTooLargeException)
        assertTrue(runCatching {
            limited.export(charArrayOf()) { opened = true; ByteArrayOutputStream() }
        }.exceptionOrNull() is BackupAuthenticationFailed)
        assertFalse(opened)
        val small = BackupEngine(dst, tmp.newFolder(), { importCipher }, maxBackupBytes = 1024)
        assertTrue(runCatching {
            small.import(archive.inputStream(), true, syntheticPassword())
        }.exceptionOrNull() is BackupTooLargeException)
        val stage = File(dst.parentFile, ".mika-restore-${dst.name}")
        val interrupted = BackupEngine(dst, tmp.newFolder(), { importCipher }, checkActive = {
            if (stage.exists()) throw java.util.concurrent.CancellationException()
        })
        assertTrue(runCatching {
            interrupted.import(archive.inputStream(), true, syntheticPassword())
        }.exceptionOrNull() is java.util.concurrent.CancellationException)
        assertFalse(stage.exists())
        assertEquals("unchanged", old.readText())
    }

    @Test fun nearLimitSingleEntryStreamsInBothDirections() {
        val files = tmp.newFolder()
        val source = File(files, "archive.dat")
        val size = BackupEngine.MAX_BACKUP_BYTES - 65536
        java.io.RandomAccessFile(source, "rw").use { it.setLength(size); it.seek(size - 1); it.write(73) }
        val archive = tmp.newFile()
        engine(files, tmp.newFolder(), exportCipher).export(archive.outputStream(), syntheticPassword())
        val dst = tmp.newFolder()
        archive.inputStream().use { engine(dst, tmp.newFolder(), importCipher).import(it, password = syntheticPassword()) }
        java.io.RandomAccessFile(File(dst, "archive.dat"), "r").use {
            assertEquals(size, it.length())
            it.seek(size - 1)
            assertEquals(73, it.read())
        }
    }

    @Test fun pluginPackagesAndConsentStayLocalEvenForLegacyRestores() {
        val files = tmp.newFolder()
        files.write("plugins/registry.json", "fixture")
        files.write("other", "portable")
        val legacy = exportBytes(files, tmp.newFolder())
        val entries = readZip(legacy).toMutableMap()
        assertFalse(entries.containsKey("files/plugins/registry.json"))
        val destination = tmp.newFolder()
        val local = destination.write("plugins/registry.json", "local")
        val restore = engine(destination, tmp.newFolder(), importCipher)
        val manifest = restore.inspect(legacy.inputStream())
        val extra = listOf("files/plugins/registry.json", "files/plugins/example/metadata.json")
        extra.forEach { entries[it] = "fixture".encodeToByteArray() }
        val changed = manifest.copy(entries = manifest.entries + extra.map { BackupEntryInfo(it, false) })
        entries["manifest.json"] = kotlinx.serialization.json.Json
            .encodeToString(BackupManifest.serializer(), changed).encodeToByteArray()
        restore.import(writeZip(entries).inputStream(), replace = true)
        assertEquals("local", local.readText())
        assertFalse(File(destination, "plugins/example/metadata.json").exists())
        assertEquals("portable", File(destination, "other").readText())
    }

    private fun readZip(zip: ByteArray): Map<String, ByteArray> {
        val entries = mutableMapOf<String, ByteArray>()
        java.util.zip.ZipInputStream(ByteArrayInputStream(zip)).use { input ->
            while (true) {
                val entry = input.nextEntry ?: break
                entries[entry.name] = input.readBytes()
                input.closeEntry()
            }
        }
        return entries
    }

    private fun writeZip(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(out).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
