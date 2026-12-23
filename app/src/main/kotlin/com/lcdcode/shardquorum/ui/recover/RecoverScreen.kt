package com.lcdcode.shardquorum.ui.recover

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lcdcode.shardquorum.R
import com.lcdcode.shardquorum.qr.ZxingQrDecoder
import com.lcdcode.shardquorum.ui.components.ClearOnLeave
import com.lcdcode.shardquorum.ui.components.InputNoticeText
import com.lcdcode.shardquorum.ui.components.ShardInputPanel
import kotlinx.coroutines.delay

private const val ADD_BANNER_MILLIS = 2000L
private val FEEDBACK_MIN_HEIGHT = 48.dp

@Composable
fun RecoverScreen(onExit: () -> Unit, viewModel: RecoverViewModel = viewModel()) {
    ClearOnLeave(viewModel::reset)
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val result = viewModel.result
        if (result != null) {
            // Back from the result returns to collection (e.g. to add an
            // envelope), keeping the shards already gathered.
            BackHandler(onBack = viewModel::dismissResult)
            RecoveredView(
                result = result,
                onDone = {
                    viewModel.reset()
                    onExit()
                },
                onAddEnvelope = viewModel::dismissResult,
            )
        } else {
            BackHandler {
                viewModel.reset()
                onExit()
            }
            CollectionScreen(viewModel)
        }
    }
}

@Composable
private fun CollectionScreen(viewModel: RecoverViewModel) {
    val decoder = remember { ZxingQrDecoder() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.recover_title),
            style = MaterialTheme.typography.headlineMedium,
        )

        val threshold = viewModel.threshold
        Text(
            text = if (threshold == null) {
                stringResource(R.string.recover_progress_empty)
            } else {
                stringResource(R.string.recover_progress, viewModel.shares.size, threshold)
            },
            style = MaterialTheme.typography.bodyLarge,
        )

        viewModel.collected.forEach { shard ->
            val number = shard.memberIndex + 1
            CollectedItemRow(
                label = stringResource(R.string.recover_shard_row, number),
                removeDescription = stringResource(R.string.recover_remove_shard_a11y, number),
                onRemove = { viewModel.removeShardAt(shard.memberIndex) },
            )
        }
        if (viewModel.hasEnvelope) {
            CollectedItemRow(
                label = stringResource(R.string.recover_envelope_added),
                removeDescription = stringResource(R.string.recover_remove_envelope_a11y),
                onRemove = viewModel::clearEnvelope,
            )
        }

        HorizontalDivider()

        ShardInputPanel(
            onText = { viewModel.addBundle(it) },
            onImageBytes = { viewModel.addFromImage(it, decoder) },
            onFileRejected = viewModel::rejectFile,
            busy = viewModel.isDecoding,
        )

        // Feedback sits right under the input (and camera) so it is seen while scanning.
        Text(
            text = viewModel.status.describe(),
            style = MaterialTheme.typography.titleSmall,
        )
        AddFeedback(viewModel)

        viewModel.error?.let {
            Text(
                text = stringResource(it.messageRes()),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        HorizontalDivider()

        Button(
            onClick = viewModel::recover,
            enabled = viewModel.canRecover,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.recover_button))
        }
    }
}

@Composable
private fun CollectedItemRow(label: String, removeDescription: String, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onRemove,
            modifier = Modifier.semantics { contentDescription = removeDescription },
        ) {
            Text(stringResource(R.string.recover_remove))
        }
    }
}

/**
 * Briefly announces what the last add accepted; otherwise shows a neutral
 * notice (e.g. a shard already added). The banner wins so a just-scanned QR,
 * still in front of the camera, does not read as "already added" at once.
 */
@Composable
private fun AddFeedback(viewModel: RecoverViewModel) {
    val event = viewModel.lastAdded
    var showBanner by remember { mutableStateOf(false) }
    // Saveable so rotation does not replay an announcement already shown.
    var announcedSequence by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(event) {
        if (event == null || event.sequence <= announcedSequence) return@LaunchedEffect
        announcedSequence = event.sequence
        showBanner = true
        delay(ADD_BANNER_MILLIS)
        showBanner = false
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = FEEDBACK_MIN_HEIGHT),
    ) {
        val notice = viewModel.notice
        if (!showBanner && notice != null) InputNoticeText(notice)
        AnimatedVisibility(
            visible = showBanner,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = event?.describe().orEmpty(),
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun AddEvent.describe(): String {
    val parts = items.map { item ->
        when (item) {
            is AddedItem.Shard -> stringResource(R.string.recover_added_shard, item.memberIndex + 1)
            AddedItem.Envelope -> stringResource(R.string.recover_added_envelope)
        }
    }
    return stringResource(R.string.recover_added, parts.joinToString(", "))
}

@Composable
private fun RecoverStatus.describe(): String {
    val needed = shardsNeeded
    return when {
        needed == null && envelopeNeeded ->
            stringResource(R.string.recover_status_need_shards_and_envelope_unknown)
        needed == null -> stringResource(R.string.recover_status_need_shards_unknown)
        needed > 0 && envelopeNeeded -> pluralStringResource(
            R.plurals.recover_status_need_shards_and_envelope, needed, needed,
        )
        needed > 0 -> pluralStringResource(R.plurals.recover_status_need_shards, needed, needed)
        envelopeNeeded -> stringResource(R.string.recover_status_need_envelope)
        else -> stringResource(R.string.recover_status_ready)
    }
}

@Composable
private fun RecoveredView(
    result: RecoveredSecret,
    onDone: () -> Unit,
    onAddEnvelope: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.recovered_title),
            style = MaterialTheme.typography.headlineMedium,
        )
        if (result.maybeEncrypted) {
            Text(
                text = stringResource(R.string.recovered_maybe_encrypted),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Text(
            text = stringResource(R.string.recovered_warning),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = result.display,
            style = MaterialTheme.typography.bodyLarge,
            fontFamily = if (result.isHex) FontFamily.Monospace else FontFamily.Default,
        )
        if (result.maybeEncrypted) {
            OutlinedButton(onClick = onAddEnvelope, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.recovered_add_envelope))
            }
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.recovered_done))
        }
    }
}

private fun RecoverError.messageRes(): Int = when (this) {
    RecoverError.UNRECOGNIZED_INPUT -> R.string.recover_error_unrecognized
    RecoverError.DIFFERENT_SPLIT -> R.string.recover_error_different_split
    RecoverError.THRESHOLD_MISMATCH -> R.string.recover_error_threshold_mismatch
    RecoverError.NOT_ENOUGH_SHARDS -> R.string.recover_error_not_enough
    RecoverError.RECOVERY_FAILED -> R.string.recover_error_failed
    RecoverError.ENVELOPE_INVALID -> R.string.recover_error_envelope
    RecoverError.IMAGE_DECODE_FAILED -> R.string.recover_error_image_decode
    RecoverError.RECOVERY_KIT_ZIP -> R.string.recover_error_recovery_kit_zip
}
