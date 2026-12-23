package com.lcdcode.shardquorum.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.lcdcode.shardquorum.R

/**
 * Neutral feedback for input that was recognized but changed nothing. Not an
 * error: the camera re-reads the same QR every frame, so this must stay calm.
 */
sealed interface InputNotice {
    /** [memberIndex] is the 0-based SSKR member index. */
    data class ShardAlreadyAdded(val memberIndex: Int) : InputNotice

    data object EnvelopeAlreadyAdded : InputNotice
}

@Composable
fun InputNoticeText(notice: InputNotice) {
    val text = when (notice) {
        is InputNotice.ShardAlreadyAdded ->
            stringResource(R.string.notice_shard_already_added, notice.memberIndex + 1)
        InputNotice.EnvelopeAlreadyAdded -> stringResource(R.string.notice_envelope_already_added)
    }
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
    )
}
