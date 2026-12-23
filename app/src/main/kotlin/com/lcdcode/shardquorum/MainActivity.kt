package com.lcdcode.shardquorum

import android.content.Context
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.lcdcode.shardquorum.ui.HomeScreen
import com.lcdcode.shardquorum.ui.HowItWorksScreen
import com.lcdcode.shardquorum.ui.OnboardingScreen
import com.lcdcode.shardquorum.ui.about.AboutScreen
import com.lcdcode.shardquorum.ui.about.LicensesScreen
import com.lcdcode.shardquorum.ui.create.CreateSecretScreen
import com.lcdcode.shardquorum.ui.recover.RecoverScreen
import com.lcdcode.shardquorum.ui.theme.ShardQuorumTheme

private enum class Screen { HOME, CREATE, RECOVER, HOW_IT_WORKS, ABOUT, LICENSES, ONBOARDING }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Same layout behavior on every API level (enforced from targetSdk 35 on Android 15+).
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Key material will be rendered on screen; block screenshots, the
        // recents thumbnail, and non-secure displays for the whole activity.
        // Debug builds allow capture for docs/store screenshots; release never does.
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        }

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false)

        setContent {
            ShardQuorumTheme {
                // Saveable so rotation keeps the open screen. Only the enum is saved, never
                // secret or shard data.
                var screen by rememberSaveable { mutableStateOf(
                    if (onboardingDone) Screen.HOME else Screen.ONBOARDING
                ) }
                InsetSafeRoot {
                    when (screen) {
                        Screen.ONBOARDING -> OnboardingScreen(
                            onDone = {
                                prefs.edit().putBoolean(KEY_ONBOARDING_DONE, true).apply()
                                screen = Screen.HOME
                            },
                        )
                        Screen.HOME -> HomeScreen(
                            onCreate = { screen = Screen.CREATE },
                            onRecover = { screen = Screen.RECOVER },
                            onHowItWorks = { screen = Screen.HOW_IT_WORKS },
                            onAbout = { screen = Screen.ABOUT },
                        )
                        Screen.CREATE -> CreateSecretScreen(onExit = { screen = Screen.HOME })
                        Screen.RECOVER -> RecoverScreen(onExit = { screen = Screen.HOME })
                        Screen.HOW_IT_WORKS -> HowItWorksScreen(onExit = { screen = Screen.HOME })
                        Screen.ABOUT -> AboutScreen(
                            onExit = { screen = Screen.HOME },
                            onLicenses = { screen = Screen.LICENSES },
                        )
                        Screen.LICENSES -> LicensesScreen(onExit = { screen = Screen.ABOUT })
                    }
                }
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "shardquorum_prefs"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"
    }
}

// Paints the theme background behind the (transparent) system bars first, so bar icons always
// contrast with it (the window background is black), then keeps content clear of the system
// bars, display cutout and on-screen keyboard.
@Composable
private fun InsetSafeRoot(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        content()
    }
}
