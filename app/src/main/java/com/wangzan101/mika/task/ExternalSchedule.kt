package com.wangzan101.mika.task

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import com.wangzan101.mika.chat.ConversationStore
import com.wangzan101.mika.core.trigger.TriggerDefinition
import com.wangzan101.mika.core.trigger.TriggerSource
import com.wangzan101.mika.settings.FeatureFlags
import com.wangzan101.mika.settings.KeyCipher
import com.wangzan101.mika.settings.KeystoreKeyCipher
import com.wangzan101.mika.task.ExternalSchedule.Outcome
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Only the settings UI can provision or rotate a key; broadcasts never create one. */
internal class ScheduleAdmission(
    private val prefs: SharedPreferences,
    private val cipher: KeyCipher,
    private val elapsed: () -> Long,
    private val wall: () -> Long,
) {
    private fun read(): String? {
        val encrypted = prefs.getString(TOKEN, null) ?: return null
        val raw = cipher.decrypt(Base64.getDecoder().decode(encrypted))
        check(raw.size == 32)
        return encode(raw)
    }

    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun tokenForSettings(reset: Boolean): String {
        // Never silently replace an unreadable credential. Require explicit rotation.
        if (!reset) read()?.let { return it }
        val raw = ByteArray(32).also(SecureRandom()::nextBytes)
        val encrypted = Base64.getEncoder().encodeToString(cipher.encrypt(raw))
        check(prefs.edit().putString(TOKEN, encrypted).commit())
        return encode(raw)
    }

    fun accept(token: String?, prompt: String?, at: String?, enqueue: (String, Long) -> Unit): Outcome {
        if (token == null || token.length != 43) return Outcome.Unauthorized
        val expected = runCatching { read() }.getOrNull() ?: return Outcome.Unauthorized
        if (!MessageDigest.isEqual(expected.toByteArray(), token.toByteArray())) return Outcome.Unauthorized
        val goal = prompt?.trim().orEmpty()
        if (goal.isEmpty()) return Outcome.MissingPrompt
        if (goal.length > 4000) return Outcome.PromptTooLong
        val atMs = if (at == null) wall() else {
            val parsed = runCatching { Instant.parse(at.trim()).toEpochMilli() }.getOrNull()
                ?: return Outcome.InvalidTime
            if (parsed <= wall()) return Outcome.TimeNotFuture
            parsed
        }
        val now = elapsed()
        // Elapsed timestamps from a previous boot may be ahead. Never use old wall-time samples.
        val recent = prefs.getString(RECENT, "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
            .filter { it in 0L..now && now - it < 60_000L }
        if (recent.size >= 5) return Outcome.RateLimited
        check(prefs.edit().putString(RECENT, (recent + now).joinToString(",")).commit())
        enqueue(goal, atMs)
        return Outcome.Scheduled
    }

    private companion object {
        const val TOKEN = "token_aes_gcm"
        const val RECENT = "recent_elapsed_ms"
    }
}

object ExternalSchedule {
    const val ACTION = "com.wangzan101.mika.SCHEDULE"
    // Trigger IDs survive legacy backups even when the source sidecar is unavailable.
    internal const val EXTERNAL_ID_PREFIX = "external-"

    enum class Outcome { Disabled, Unauthorized, RateLimited, MissingPrompt, PromptTooLong, InvalidTime, TimeNotFuture, Scheduled }

    private fun admission(app: Context) = ScheduleAdmission(
        app.getSharedPreferences("external_schedule", Context.MODE_PRIVATE),
        KeystoreKeyCipher("mika-external-schedule-v1"), SystemClock::elapsedRealtime, System::currentTimeMillis,
    )

    @Synchronized
    internal fun tokenForSettings(context: Context, reset: Boolean): String {
        val app = context.applicationContext
        check(FeatureFlags.get(app).externalSchedule())
        return admission(app).tokenForSettings(reset)
    }

    @Synchronized
    fun accept(context: Context, prompt: String?, at: String?, token: String? = null): Outcome {
        val app = context.applicationContext
        if (!FeatureFlags.get(app).externalSchedule()) return Outcome.Disabled
        return admission(app).accept(token, prompt, at) { goal, atMs ->
            val threadId = ConversationStore.shared(app).newConversation()
            val plan = TriggerDefinition(EXTERNAL_ID_PREFIX + UUID.randomUUID(), threadId, goal, atMs, source = TriggerSource.External)
            TriggerRuntime.schedule(app, plan)
        }
    }
}

class ExternalScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ExternalSchedule.ACTION || !FeatureFlags.get(context.applicationContext).externalSchedule()) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val result = ExternalSchedule.accept(context, intent.getStringExtra("prompt"), intent.getStringExtra("at"),
                    intent.getStringExtra("token"))
                if (result != Outcome.Scheduled) Log.w("MikaExternal", "external schedule rejected: $result")
            } catch (_: Exception) {
                // Exceptions from an untrusted parcel can contain caller-supplied data.
                Log.e("MikaExternal", "external schedule failed")
            } finally {
                pending.finish()
            }
        }
    }
}
