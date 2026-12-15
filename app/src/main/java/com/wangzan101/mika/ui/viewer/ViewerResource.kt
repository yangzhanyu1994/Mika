package com.wangzan101.mika.ui.viewer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Capture ownership before returning from IO: cancellation can discard a dispatcher result. */
internal suspend fun <T : Any> withViewerResource(
    open: suspend () -> T,
    close: suspend (T) -> Unit,
    use: suspend (T) -> Unit,
) {
    var resource: T? = null
    try {
        withContext(Dispatchers.IO) { resource = open() }
        use(checkNotNull(resource))
    } finally {
        resource?.let { withContext(NonCancellable + Dispatchers.IO) { close(it) } }
    }
}
