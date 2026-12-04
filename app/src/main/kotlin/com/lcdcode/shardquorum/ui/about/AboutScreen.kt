package com.lcdcode.shardquorum.ui.about

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.lcdcode.shardquorum.BuildConfig
import com.lcdcode.shardquorum.R

private const val RELEASES_URL = "https://github.com/lcdcode/shard-quorum/releases/latest"
private const val ISSUES_URL = "https://github.com/lcdcode/shard-quorum/issues"
private const val AUTHOR = "lcdcode"

/**
 * App identity, update and contact links, and the entry to the licenses page. Links are
 * handed to an external browser; the app itself holds no network permission.
 */
@Composable
fun AboutScreen(onExit: () -> Unit, onLicenses: () -> Unit) {
    BackHandler(onBack = onExit)
    val context = LocalContext.current
    var showNoBrowser by remember { mutableStateOf(false) }

    fun openInBrowser(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            showNoBrowser = true
        }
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
                text = stringResource(R.string.about_title),
                style = MaterialTheme.typography.headlineMedium,
            )
            Identity()
            HorizontalDivider()
            Updates(showNoBrowser = showNoBrowser, onGetLatest = { openInBrowser(RELEASES_URL) })
            HorizontalDivider()
            Contact(onOpenLink = ::openInBrowser)

            OutlinedButton(onClick = onLicenses, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.licenses_title))
            }
            OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.about_back))
            }
        }
    }
}

@Composable
private fun Identity() {
    Text(
        text = stringResource(R.string.app_name),
        style = MaterialTheme.typography.titleLarge,
    )
    Text(
        text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Heading(R.string.about_why_title)
    Text(
        text = stringResource(R.string.about_why_body),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = stringResource(R.string.about_made_by, AUTHOR),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Updates(showNoBrowser: Boolean, onGetLatest: () -> Unit) {
    Heading(R.string.about_updates_title)
    Text(
        text = AnnotatedString.fromHtml(stringResource(R.string.about_updates_body)),
        style = MaterialTheme.typography.bodyMedium,
    )
    OutlinedButton(onClick = onGetLatest, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.about_get_latest))
    }
    Text(
        text = stringResource(R.string.about_get_latest_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (showNoBrowser) {
        Text(
            text = stringResource(R.string.about_no_browser),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun Contact(onOpenLink: (String) -> Unit) {
    Heading(R.string.about_contact_title)
    Text(
        text = AnnotatedString.fromHtml(
            stringResource(R.string.about_contact_body, ISSUES_URL),
            linkStyles = TextLinkStyles(
                style = SpanStyle(
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                ),
            ),
            linkInteractionListener = { link ->
                (link as? LinkAnnotation.Url)?.let { onOpenLink(it.url) }
            },
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun Heading(textRes: Int) {
    Text(
        text = stringResource(textRes),
        style = MaterialTheme.typography.titleMedium,
    )
}
