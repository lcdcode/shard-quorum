package com.lcdcode.shardquorum.ui.components

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/**
 * Runs [onLeave] when the calling screen leaves composition for good, so
 * secret material never outlives the screen that shows it. Skipped while the
 * Activity is only being recreated (rotation, theme, locale): the
 * Activity-scoped ViewModels survive that and the same screen comes back.
 */
@Composable
fun ClearOnLeave(onLeave: () -> Unit) {
    val activity = LocalActivity.current
    val currentOnLeave by rememberUpdatedState(onLeave)
    DisposableEffect(Unit) {
        onDispose {
            if (activity?.isChangingConfigurations != true) currentOnLeave()
        }
    }
}
