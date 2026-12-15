package com.wangzan101.mika.memory

import com.wangzan101.mika.core.memory.ProfileBackend
import com.wangzan101.mika.core.memory.ProfileEntry
import com.wangzan101.mika.settings.KeyCipher
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 与普通记忆分开的用户画像文件；全量原子替换，保留被替代条目。 */
class FileProfileBackend(private val file: File, private val cipher: KeyCipher) : ProfileBackend {
    private val codec = ListSerializer(ProfileEntry.serializer())

    @Synchronized override fun read(): List<ProfileEntry> {
        if (!file.exists()) return emptyList()
        val bytes = file.readBytes()
        return try {
            Json.decodeFromString(codec, cipher.decrypt(bytes).toString(Charsets.UTF_8))
        } catch (e: Exception) {
            // Only archive positive evidence of invalid ciphertext / invalid JSON. Never discard
            // valid data when the key service or storage is temporarily unavailable.
            if (e !is javax.crypto.BadPaddingException && e !is javax.crypto.IllegalBlockSizeException &&
                e !is IllegalArgumentException) throw e
            val backup = File(file.parentFile, "${file.name}.broken-${System.currentTimeMillis()}")
            Files.move(file.toPath(), backup.toPath())
            emptyList()
        }
    }

    @Synchronized override fun write(entries: List<ProfileEntry>) {
        file.parentFile.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(cipher.encrypt(Json.encodeToString(codec, entries).toByteArray(Charsets.UTF_8)))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
}
