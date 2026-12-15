package com.wangzan101.mika.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamModelErrorTest {
    private fun classify(body: String) = streamModelError(Json.parseToJsonElement(body))

    @Test fun retryableStreamErrorsKeepTheirMeaning() {
        assertEquals(529, (classify("""{"type":"overloaded_error"}""") as ModelError.Server).status)
        assertEquals(503, (classify("""{"status":503}""") as ModelError.Server).status)
        assertTrue(classify("""{"code":429}""") is ModelError.RateLimited)
        assertTrue(classify("""{"code":"rate_limit_exceeded"}""") is ModelError.RateLimited)
    }

    @Test fun knownTerminalAndUnknownStreamErrorsDoNotBecomeRetryable() {
        assertTrue(classify("""{"type":"rate_limit_error","code":"insufficient_quota"}""") is ModelError.QuotaExceeded)
        assertTrue(classify("""{"code":"context_length_exceeded"}""") is ModelError.ContextTooLong)
        assertTrue(classify("""{"code":"unsupported","message":"unknown"}""") is ModelError.BadResponse)
    }
}
