package com.karrar.downloadmanager

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.karrar.downloadmanager.core.designsystem.AppTheme
import com.karrar.downloadmanager.core.designsystem.LocaleController
import com.karrar.downloadmanager.core.model.LanguageMode
import com.karrar.downloadmanager.core.network.NetworkMonitor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* downloads continue regardless; UI explains why notifications matter */ }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as KarrarDownloadApp).container

        container.scope.launch {
            container.settingsRepository.settings
                .map { it.language }
                .distinctUntilChanged()
                .collect { language ->
                    val applied = LocaleController.apply(
                        this@MainActivity,
                        language
                    )
                    if (applied) recreate()
                }
        }

        handleIncomingIntent(intent, container)
        com.karrar.downloadmanager.core.download.DownloadService.ensureChannel(this)

        // Edge-to-edge: content draws behind system bars; Scaffold + safe insets keep
        // critical UI tappable. adjustResize is set in the manifest. System bar icon
        // colours are handled automatically by ComponentActivity.enableEdgeToEdge().
        enableEdgeToEdge()

        setContent {
            AppTheme(settings = container.settingsRepository.settings) {
                AppRoot(
                    container = container,
                    modifier = Modifier.fillMaxSize(),
                    onRequestNotifications = { requestNotifications() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent, (application as KarrarDownloadApp).container)
    }

    private fun handleIncomingIntent(intent: Intent?, container: AppContainer) {
        if (intent?.getBooleanExtra(
                com.karrar.downloadmanager.core.download.DownloadService.EXTRA_OPEN_DOWNLOADS,
                false,
            ) == true
        ) {
            container.mainViewModel.navigate(Route.DOWNLOADS)
            return
        }
        val shared = intent?.getStringExtra(Intent.EXTRA_TEXT)
        val data = intent?.data?.toString()
        val candidate = shared?.trim()?.takeIf { it.contains("http", ignoreCase = true) }
            ?: data?.takeIf { it.startsWith("http", ignoreCase = true) }
        if (!candidate.isNullOrBlank()) {
            container.homeViewModel.onInput(candidate)
            container.mainViewModel.navigate(Route.HOME)
        }
    }
}
