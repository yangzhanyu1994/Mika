package com.wangzan101.mika

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalUriPolicyTest {
    private val own = "org.example.client"

    @Test fun acceptsExternalDocumentsOnly() {
        val documents = "com.android.providers.media.documents"
        assertTrue(ExternalUriPolicy.allows("content", documents, own))
        assertFalse(ExternalUriPolicy.allows("file", documents, own))
        assertFalse(ExternalUriPolicy.allows("content", null, own))
        assertFalse(ExternalUriPolicy.allows("content", own, own))
        assertFalse(ExternalUriPolicy.allows("content", "ORG.EXAMPLE.CLIENT.files", own))
        assertFalse(ExternalUriPolicy.allows("content", "user@$documents", own))
        assertFalse(ExternalUriPolicy.allows("content", "$documents:80", own))
    }
}
