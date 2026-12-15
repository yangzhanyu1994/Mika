package com.wangzan101.mika.channel

import com.wangzan101.mika.settings.KeyCipher
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** New socket credentials never carry the mutable switch. A pre-migration account may carry it. */
internal fun <A> Json.encryptAccount(serializer: KSerializer<A>, value: A, cipher: KeyCipher): ByteArray {
    val fields = encodeToJsonElement(serializer, value).jsonObject
    return cipher.encrypt(JsonObject(fields - "enabled").toString().encodeToByteArray())
}

internal fun <A> Json.decryptAccount(
    serializer: KSerializer<A>,
    encrypted: ByteArray,
    cipher: KeyCipher,
    enabled: Boolean?,
    merge: (A, Boolean?) -> A,
): A {
    val fields = parseToJsonElement(cipher.decrypt(encrypted).decodeToString()).jsonObject
    val account = decodeFromJsonElement(serializer, fields)
    // Fall back only to an explicit legacy setting, never a constructor's enabled=true default.
    return merge(account, enabled ?: if ("enabled" in fields) null else false)
}
