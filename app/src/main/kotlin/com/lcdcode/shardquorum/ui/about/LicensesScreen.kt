package com.lcdcode.shardquorum.ui.about

import android.content.res.AssetManager
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.lcdcode.shardquorum.BuildConfig
import com.lcdcode.shardquorum.R
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val TAG = "LicensesScreen"
private const val TOP_LEVEL_HEADING = 1
private const val SECTION_HEADING = 2

private sealed interface NoticesState {
    data object Loading : NoticesState
    data class Loaded(val blocks: List<NoticeBlock>) : NoticesState
    data object Failed : NoticesState
}

/** Shows THIRD_PARTY_NOTICES.md, which the build copies into the APK assets. */
@Composable
fun LicensesScreen(onExit: () -> Unit) {
    BackHandler(onBack = onExit)
    val assets = LocalContext.current.assets
    var notices by remember(assets) { mutableStateOf<NoticesState>(NoticesState.Loading) }
    LaunchedEffect(assets) {
        notices = withContext(Dispatchers.IO) { loadNotices(assets) }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.licenses_title),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(
                text = stringResource(R.string.licenses_original_language),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when (val state = notices) {
                NoticesState.Loading -> CircularProgressIndicator()
                is NoticesState.Loaded -> SelectionContainer { NoticeBlocks(state.blocks) }
                NoticesState.Failed -> Text(
                    text = stringResource(R.string.licenses_load_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.licenses_back))
            }
        }
    }
}

@Composable
private fun NoticeBlocks(blocks: List<NoticeBlock>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is NoticeBlock.Heading -> Text(
                    text = block.text,
                    style = headingStyle(block.level),
                    modifier = Modifier.padding(top = 8.dp),
                )
                is NoticeBlock.Bullet -> Text(
                    text = "• ${block.text}",
                    style = MaterialTheme.typography.bodySmall,
                )
                is NoticeBlock.Paragraph -> Text(
                    text = block.text,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun headingStyle(level: Int): TextStyle = when (level) {
    TOP_LEVEL_HEADING -> MaterialTheme.typography.titleLarge
    SECTION_HEADING -> MaterialTheme.typography.titleMedium
    else -> MaterialTheme.typography.titleSmall
}

private fun loadNotices(assets: AssetManager): NoticesState = try {
    val text = assets.open(BuildConfig.THIRD_PARTY_NOTICES_ASSET)
        .bufferedReader()
        .use { it.readText() }
    NoticesState.Loaded(NoticesParser.parse(text))
} catch (e: IOException) {
    Log.e(TAG, "Could not read asset ${BuildConfig.THIRD_PARTY_NOTICES_ASSET}", e)
    NoticesState.Failed
}
