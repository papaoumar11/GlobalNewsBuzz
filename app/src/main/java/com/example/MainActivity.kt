package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ads.AdMobConfig
import com.example.notifications.BreakingNewsNotifier
import com.example.ui.navigation.MainAppNavigation
import com.example.ui.theme.AppTheme
import com.example.viewmodel.MainViewModel
import com.example.worker.NewsWorkScheduler
import com.google.android.gms.ads.MobileAds

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("crash_prefs", Context.MODE_PRIVATE)
        val hadPreviousCrash = prefs.getBoolean("had_crash", false)

        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            prefs.edit(commit = true) {
                putBoolean("had_crash", true)
            }
            previousHandler?.uncaughtException(thread, throwable)
        }

        runCatching {
            if (AdMobConfig.isConfigured()) {
                MobileAds.initialize(this) {}
            }
            BreakingNewsNotifier.ensureChannel(applicationContext)
            NewsWorkScheduler.schedulePeriodicCacheSync(applicationContext)
        }
        handleAlertIntent(intent)

        enableEdgeToEdge()
        setContent {
            val isDarkModeOverrides by viewModel.isDarkMode.collectAsStateWithLifecycle()
            val isSystemDark = isSystemInDarkTheme()
            val useDarkTheme = isDarkModeOverrides ?: isSystemDark
            var showRecoveryScreen by remember { mutableStateOf(hadPreviousCrash) }

            AppTheme(darkTheme = useDarkTheme) {
                if (showRecoveryScreen) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = stringResource(R.string.crash_recovery_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.crash_recovery_message),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = {
                                    prefs.edit { remove("had_crash") }
                                    showRecoveryScreen = false
                                },
                                modifier = Modifier.testTag("crash_recovery_continue_button")
                            ) {
                                Text(stringResource(R.string.crash_recovery_continue))
                            }
                        }
                    }
                } else {
                    MainAppNavigation(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAlertIntent(intent)
    }

    private fun handleAlertIntent(intent: Intent?) {
        val alertTopic = intent?.getStringExtra(BreakingNewsNotifier.EXTRA_ALERT_TOPIC)
        if (!alertTopic.isNullOrBlank()) {
            viewModel.openAlertsForTopic(alertTopic)
            intent.removeExtra(BreakingNewsNotifier.EXTRA_ALERT_TOPIC)
        }
    }
}
