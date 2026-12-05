package com.lcdcode.shardquorum.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lcdcode.shardquorum.R
import com.lcdcode.shardquorum.qr.QrFrameAnalyzer
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class InputMethod { WORDS, SCAN, FILE }

// Picked shard files are tiny (a few hundred bytes of words); QR images are at
// most a few MB. These caps bound how much of a hostile or mistaken pick we read
// into memory, since a content URI may report no size up front.
private const val MAX_TEXT_BYTES = 1 shl 20 // 1 MiB
private const val MAX_IMAGE_BYTES = 16 shl 20 // 16 MiB

/**
 * Shared shard-input UI used by both the recover flow and the create-flow
 * verify step. It is ViewModel-agnostic: every method funnels to two callbacks.
 *
 * @param onText typed words, a camera-decoded QR, or the contents of a text
 *   file. Returns true if accepted (the word field clears on success).
 * @param onImageBytes raw bytes of a picked image file; the host decodes it
 *   (it owns the [com.lcdcode.shardquorum.qr.QrDecoder]).
 * @param onFileRejected a picked file was refused before parsing (e.g. a
 *   recovery-kit ZIP); the host reports it like any other input error.
 * @param busy true while the host is still decoding a previously delivered
 *   image; the file picker is disabled and a spinner shown until it clears.
 */
@Composable
fun ShardInputPanel(
    onText: (String) -> Boolean,
    onImageBytes: (ByteArray) -> Unit,
    onFileRejected: (FileRejection) -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    var method by rememberSaveable { mutableStateOf(InputMethod.WORDS) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MethodSelector(method, onSelect = { method = it })
        when (method) {
            InputMethod.WORDS -> WordEntryPanel(onText)
            InputMethod.SCAN -> CameraScannerPanel(onText)
            InputMethod.FILE -> FileImportPanel(onText, onImageBytes, onFileRejected, busy)
        }
    }
}

@Composable
private fun MethodSelector(selected: InputMethod, onSelect: (InputMethod) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == InputMethod.WORDS,
            onClick = { onSelect(InputMethod.WORDS) },
            label = { Text(stringResource(R.string.recover_method_words)) },
        )
        FilterChip(
            selected = selected == InputMethod.SCAN,
            onClick = { onSelect(InputMethod.SCAN) },
            label = { Text(stringResource(R.string.recover_method_scan)) },
        )
        FilterChip(
            selected = selected == InputMethod.FILE,
            onClick = { onSelect(InputMethod.FILE) },
            label = { Text(stringResource(R.string.recover_method_file)) },
        )
    }
}

@Composable
private fun WordEntryPanel(onSubmit: (String) -> Boolean) {
    var text by remember { mutableStateOf("") }
    val problems = remember(text) { spellcheckBytewords(text).filterNot { it.recognized } }
    val ready = text.isNotBlank() && problems.isEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.recover_word_help),
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(stringResource(R.string.recover_word_label)) },
            modifier = Modifier.fillMaxWidth(),
        )
        problems.forEach { problem ->
            Text(
                text = if (problem.suggestions.isEmpty()) {
                    stringResource(R.string.recover_word_unknown, problem.token)
                } else {
                    stringResource(
                        R.string.recover_word_suggest,
                        problem.token,
                        problem.suggestions.joinToString(", "),
                    )
                },
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Button(
            onClick = { if (onSubmit(text)) text = "" },
            enabled = ready,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.recover_add_shard))
        }
    }
}

@Composable
private fun CameraScannerPanel(onText: (String) -> Boolean) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    // Plain remember (not saveable): leaving the Scan tab closes the camera, and
    // returning starts from the Start button rather than silently re-opening it.
    var scanning by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasPermission = granted
        scanning = granted
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            !hasPermission -> {
                Text(
                    text = stringResource(R.string.recover_camera_rationale),
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedButton(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.recover_camera_grant))
                }
            }
            scanning -> {
                Text(
                    text = stringResource(R.string.recover_scan_help),
                    style = MaterialTheme.typography.bodyMedium,
                )
                CameraPreview(onDecoded = { onText(it) })
                OutlinedButton(
                    onClick = { scanning = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.recover_scan_close))
                }
            }
            else -> {
                OutlinedButton(
                    onClick = { scanning = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.recover_scan_start))
                }
            }
        }
    }
}

@Composable
private fun CameraPreview(onDecoded: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val providerFuture = remember { ProcessCameraProvider.getInstance(context) }

    DisposableEffect(lifecycleOwner) {
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().apply {
                setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .apply {
                    setAnalyzer(executor, QrFrameAnalyzer { text ->
                        // Analyzer runs off the main thread; hop back before
                        // touching ViewModel/Compose state.
                        previewView.post { onDecoded(text) }
                    })
                }
            provider.unbindAll()
            provider.bindToLifecycle(
                lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis,
            )
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { providerFuture.get().unbindAll() }
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(RoundedCornerShape(12.dp)),
    )
}

@Composable
private fun FileImportPanel(
    onText: (String) -> Boolean,
    onImageBytes: (ByteArray) -> Unit,
    onFileRejected: (FileRejection) -> Unit,
    busy: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Covers the content read; the host's busy flag covers the QR decode that
    // follows, so the spinner runs continuously across both.
    var reading by remember { mutableStateOf(false) }
    val working = busy || reading
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            reading = true
            scope.launch {
                try {
                    // Content providers may be network-backed (cloud SAF
                    // documents), so even the read stays off the main thread.
                    val isImage =
                        context.contentResolver.getType(uri)?.startsWith("image/") == true
                    val cap = if (isImage) MAX_IMAGE_BYTES else MAX_TEXT_BYTES
                    val picked = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { readPicked(it, cap) }
                    }
                    when (picked) {
                        is PickedFile.Content -> if (isImage) {
                            onImageBytes(picked.bytes)
                        } else {
                            onText(picked.bytes.toString(Charsets.UTF_8))
                        }
                        PickedFile.Zip -> onFileRejected(FileRejection.RECOVERY_KIT_ZIP)
                        // Over-cap and unreadable picks are ignored rather than processed.
                        PickedFile.TooLarge, null -> Unit
                    }
                } finally {
                    reading = false
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.recover_file_help),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(
            onClick = { launcher.launch("*/*") },
            enabled = !working,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.recover_pick_file))
        }
        if (working) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(R.string.recover_file_decoding),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
