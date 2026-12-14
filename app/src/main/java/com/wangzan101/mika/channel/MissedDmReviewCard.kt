package com.wangzan101.mika.channel

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.ListRow

@Composable
internal fun MissedDmReviewCard(
    review: MissedDmReview,
    binding: String,
    connectionEnabled: Boolean,
    setEnabled: (Boolean) -> Unit,
    refresh: () -> Unit,
) {
    val state by review.state.collectAsState()
    val incomplete by review.incomplete.collectAsState()
    val enabled = state.binding == binding
    val clipboard = LocalClipboardManager.current
    var storageError by remember(binding) { mutableStateOf(false) }
    GroupCard {
        ListRow(
            icon = null,
            title = stringResource(R.string.channel_dm_review_title),
            detail = stringResource(R.string.channel_dm_review_detail),
            first = true,
        )
        Row(Modifier.padding(horizontal = 12.dp)) {
            OutlinedButton(
                enabled = connectionEnabled || enabled,
                onClick = {
                    storageError = runCatching { setEnabled(!enabled) }.isFailure
                },
            ) {
                Text(stringResource(if (enabled) R.string.channel_dm_review_stop else R.string.channel_dm_review_start))
            }
            if (enabled) {
                OutlinedButton(
                    modifier = Modifier.padding(start = 8.dp),
                    enabled = connectionEnabled,
                    onClick = refresh,
                ) { Text(stringResource(R.string.channel_dm_review_check)) }
            }
        }
        if (enabled && incomplete) {
            Text(stringResource(R.string.channel_dm_review_incomplete), Modifier.padding(12.dp))
        }
        if (storageError) {
            Text(stringResource(R.string.channel_dm_review_storage_error), Modifier.padding(12.dp))
        }
        if (enabled) {
            for (message in state.messages) {
                Text(message.text, Modifier.padding(12.dp))
                Row(Modifier.padding(horizontal = 12.dp)) {
                    OutlinedButton(onClick = { clipboard.setText(AnnotatedString(message.text)) }) {
                        Text(stringResource(R.string.channel_dm_review_copy))
                    }
                    OutlinedButton(
                        modifier = Modifier.padding(start = 8.dp),
                        onClick = { storageError = runCatching { review.dismiss(binding, message.id) }.isFailure },
                    ) {
                        Text(stringResource(R.string.channel_dm_review_dismiss))
                    }
                }
            }
        }
    }
}
