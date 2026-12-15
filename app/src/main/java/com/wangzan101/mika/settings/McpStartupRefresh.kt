package com.wangzan101.mika.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** One process-wide listener; a complete quit cancels even an in-flight discovery.
 * Reopening after quit emits false and performs the same refresh as cold launch. */
class McpStartupRefresh(private val store: McpServerStore) {
    fun launch(scope: CoroutineScope, quitChanges: Flow<Boolean>) = scope.launch(Dispatchers.IO) {
        refreshWhileRunning(quitChanges) {
            if (store.refreshOnStart()) store.probeEnabled()
        }
    }
}

internal suspend fun refreshWhileRunning(quitChanges: Flow<Boolean>, probe: suspend () -> Unit) {
    quitChanges.distinctUntilChanged().collectLatest { quit ->
        if (!quit) {
            try {
                probe()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Per-server errors are recorded by the store; keep listening for later resumes.
            }
        }
    }
}
