package com.wangzan101.mika

/** External intents may only name a plain third-party provider, never a user-qualified authority. */
internal object ExternalUriPolicy {
    private val provider = Regex("[A-Za-z0-9_.-]+")

    fun allows(scheme: String?, authority: String?, ownPackage: String): Boolean =
        scheme.equals("content", ignoreCase = true) && !authority.isNullOrEmpty() &&
            provider.matches(authority) && ownPackage.isNotBlank() &&
            !authority.equals(ownPackage, ignoreCase = true) &&
            !authority.startsWith("$ownPackage.", ignoreCase = true)
}
