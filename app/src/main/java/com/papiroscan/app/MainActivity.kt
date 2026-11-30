package com.papiroscan.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import com.papiroscan.app.core.settings.SettingsRepository
import com.papiroscan.app.features.camera.ScanMode
import com.papiroscan.app.widget.PapiroScanShortcuts
import com.papiroscan.app.widget.PapiroScanWidgetProvider

data class AppLaunchRequest(
    val nonce: Long,
    val scanMode: ScanMode? = null,
    val openVault: Boolean = false,
    /** Imágenes o PDF que otra app compartió con PapiroScan ("Compartir" / "Abrir con"). */
    val sharedUris: List<android.net.Uri> = emptyList()
)

class MainActivity : FragmentActivity() {

    private lateinit var settingsRepository: SettingsRepository
    private var launchRequest by mutableStateOf<AppLaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        settingsRepository = SettingsRepository(applicationContext)
        PapiroScanShortcuts.registerDynamicShortcuts(applicationContext)
        launchRequest = parseLaunchRequest(intent)

        enableEdgeToEdge()

        setContent {
            PapiroScanApp(
                settingsRepository = settingsRepository,
                launchRequest = launchRequest,
                onConsumeLaunchRequest = { launchRequest = null },
                onDarkThemeChanged = { isDark ->
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        },
                        navigationBarStyle = if (isDark) {
                            SystemBarStyle.dark(Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        }
                    )
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchRequest = parseLaunchRequest(intent)
    }

    override fun onStop() {
        super.onStop()
        PapiroScanWidgetProvider.refreshAllWidgets(applicationContext)
    }

    private fun parseLaunchRequest(intent: Intent?): AppLaunchRequest? {
        if (intent == null) return null
        return when (intent.action) {
            PapiroScanShortcuts.ACTION_QUICK_SCAN -> {
                val rawMode = intent.getStringExtra(PapiroScanShortcuts.EXTRA_SCAN_MODE)
                val mode = rawMode?.let { runCatching { ScanMode.valueOf(it) }.getOrNull() }
                    ?: ScanMode.DOCUMENT
                AppLaunchRequest(
                    nonce = System.currentTimeMillis(),
                    scanMode = mode
                )
            }
            PapiroScanShortcuts.ACTION_OPEN_VAULT -> {
                AppLaunchRequest(
                    nonce = System.currentTimeMillis(),
                    openVault = true
                )
            }
            Intent.ACTION_SEND -> {
                val uri = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java)
                uri?.let { AppLaunchRequest(nonce = System.currentTimeMillis(), sharedUris = listOf(it)) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = androidx.core.content.IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, android.net.Uri::class.java)
                uris?.takeIf { it.isNotEmpty() }?.let { AppLaunchRequest(nonce = System.currentTimeMillis(), sharedUris = it.toList()) }
            }
            Intent.ACTION_VIEW -> {
                intent.data?.let { AppLaunchRequest(nonce = System.currentTimeMillis(), sharedUris = listOf(it)) }
            }
            else -> null
        }
    }
}
