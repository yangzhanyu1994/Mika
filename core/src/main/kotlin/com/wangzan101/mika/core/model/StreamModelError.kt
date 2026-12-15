package com.wangzan101.mika.core.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Some providers report failures inside a successful HTTP response. Preserve retry semantics. */
internal fun streamModelError(frame: JsonElement): ModelError {
    val error = frame as? JsonObject
    fun field(name: String) = (error?.get(name) as? JsonPrimitive)?.contentOrNull
    val labels = listOfNotNull(field("type"), field("code"), field("status")).map { it.lowercase() }
    val message = field("message") ?: (frame as? JsonPrimitive)?.contentOrNull.orEmpty()
    if ("insufficient_quota" in labels || "billing_hard_limit_reached" in labels) return ModelError.QuotaExceeded()
    if ("context_length_exceeded" in labels || ModelHttp.saysContextTooLong(message)) return ModelError.ContextTooLong()
    if (labels.any { it in setOf("429", "rate_limit_error", "rate_limit_exceeded", "too_many_requests") }) {
        return ModelError.RateLimited(null)
    }
    if (labels.any { it in setOf("overloaded_error", "server_overloaded", "529") }) return ModelError.Server(529)
    val status = labels.mapNotNull { it.toIntOrNull() }.firstOrNull { it in 500..599 }
    if (status != null) return ModelError.Server(status)
    if (labels.any { it in setOf("api_error", "server_error", "internal_server_error") }) return ModelError.Server(500)
    return ModelError.BadResponse(message.take(200))
}
