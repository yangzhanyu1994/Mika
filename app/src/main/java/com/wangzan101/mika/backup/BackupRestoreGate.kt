package com.wangzan101.mika.backup

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Successfully restored files must not be used with this process's pre-import state. */
internal object BackupRestoreGate {
    private val completed = MutableStateFlow<BackupManifest?>(null)
    val restored = completed.asStateFlow()

    fun markRestored(manifest: BackupManifest) {
        completed.value = manifest
    }
}
