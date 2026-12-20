package com.karrar.downloadmanager

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.karrar.downloadmanager.core.designsystem.AppTheme
import com.karrar.downloadmanager.core.designsystem.LocaleController
import com.karrar.downloadmanager.core.model.LanguageMode
import com.karrar.downloadmanager.core.network.NetworkMonitor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val downloadPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { /* individual steps re-check permission; denied public-folder access uses app-private fallback */ }

    private fun requestNotifications() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) permissions += Manifest.permission.POST_NOTIFICATIONS
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) permissions += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        if (permissions.isNotEmpty()) downloadPermissions.launch(permissions.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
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

    /**
     * Picture-in-picture: the player marks when floating makes sense (a video
     * or an image is on screen). From Android 12 the system auto-enters on
     * Home/swipe-up via `setAutoEnterEnabled`; older versions are entered here.
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            com.karrar.downloadmanager.feature.player.PipController.autoEnterEnabled
        ) {
            com.karrar.downloadmanager.feature.player.PipController.enter(this)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        com.karrar.downloadmanager.feature.player.PipController.inPip = isInPictureInPictureMode
    }

    private fun handleIncomingIntent(intent: Intent?, container: AppContainer) {
        if (intent?.getBooleanExtra(
                com.karrar.downloadmanager.core.download.DownloadService.EXTRA_OPEN_LIBRARY,
                false,
            ) == true
        ) {
            container.mainViewModel.navigate(Route.LIBRARY)
            return
        }
        if (intent?.getBooleanExtra(
                com.karrar.downloadmanager.core.download.DownloadService.EXTRA_OPEN_DOWNLOADS,
                false,
            ) == true
        ) {
            container.mainViewModel.navigate(Route.DOWNLOADS)
            return
        }

        val action = intent?.action
        val mimeType = intent?.type.orEmpty()
        val dataUri = intent?.data

        // System "open with" for local/public video, audio and image files.
        if (action == Intent.ACTION_VIEW && dataUri != null && isMediaIntent(mimeType, dataUri)) {
            openLocalMedia(container, dataUri, mimeType)
            return
        }
        if (action == Intent.ACTION_SEND && mimeType.startsWith("video/")) {
            streamUri(intent)?.let { openLocalMedia(container, it, mimeType); return }
        }
        if (action == Intent.ACTION_SEND && mimeType.startsWith("audio/")) {
            streamUri(intent)?.let { openLocalMedia(container, it, mimeType); return }
        }
        if (action == Intent.ACTION_SEND && mimeType.startsWith("image/")) {
            streamUri(intent)?.let { openLocalMedia(container, it, mimeType); return }
        }

        // EXTRA_TEXT is a CharSequence; styled shares arrive as SpannableString, not String.
        // ACTION_PROCESS_TEXT (text selected in another app and sent through the
        // system text-selection menu) delivers the text in EXTRA_PROCESS_TEXT.
        val isProcessText = action == Intent.ACTION_PROCESS_TEXT
        val processText = if (isProcessText) {
            intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        } else {
            null
        }
        val shared = processText ?: intent?.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        val candidate = extractHttpUrl(shared) ?: extractHttpUrl(dataUri?.toString())
        if (!candidate.isNullOrBlank()) {
            container.homeViewModel.onInput(candidate)
            container.mainViewModel.navigate(Route.HOME)
            if (action == Intent.ACTION_SEND || isProcessText) {
                requestNotifications()
                if (container.networkMonitor.isOnlineNow()) {
                    container.homeViewModel.analyzeAndDownloadPreferred()
                } else {
                    // Already offline when the share arrives: raise the app's
                    // toast bar instead of silently failing the analysis.
                    com.karrar.downloadmanager.core.network.ConnectionNotices.publish(
                        com.karrar.downloadmanager.core.network.ConnectionNotices.Kind.OFFLINE,
                    )
                }
            }
        }
        // Return the selected text unchanged so the calling editor keeps its state.
        if (isProcessText) {
            setResult(
                RESULT_OK,
                Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, processText.orEmpty()),
            )
            finish()
        }
    }

    private fun openLocalMedia(container: AppContainer, uri: Uri, mimeType: String?) {
        val rawName = uri.lastPathSegment.orEmpty().ifBlank { "media" }
        val cleanMime = mimeType.orEmpty().takeUnless { it.endsWith("/*") }.orEmpty()
        val extension = rawName.substringAfterLast('.', "").lowercase()
        val resolvedMime = when {
            cleanMime.isNotBlank() -> cleanMime
            extension in setOf("mp3", "m4a", "aac", "ogg", "opus", "wav", "flac") -> "audio/mpeg"
            extension in setOf("jpg", "jpeg", "png", "webp", "gif", "avif") -> "image/$extension"
            else -> "video/*"
        }
        val kind = when {
            resolvedMime.startsWith("audio/") -> com.karrar.downloadmanager.core.model.MediaKind.AUDIO
            resolvedMime.startsWith("image/") -> com.karrar.downloadmanager.core.model.MediaKind.IMAGE
            else -> com.karrar.downloadmanager.core.model.MediaKind.VIDEO
        }
        val item = com.karrar.downloadmanager.core.model.LibraryItem(
            title = rawName,
            filePath = uri.toString(),
            mimeType = resolvedMime,
            kind = kind,
            sizeBytes = 0L,
            addedAt = System.currentTimeMillis(),
            sourceUrl = uri.toString(),
        )
        container.mainViewModel.play(item)
    }

    private fun isMediaIntent(mimeType: String, uri: Uri): Boolean {
        if (mimeType.startsWith("video/") || mimeType.startsWith("audio/") ||
            mimeType.startsWith("image/")
        ) return true
        val scheme = uri.scheme.orEmpty()
        if (scheme == "http" || scheme == "https") return false
        val extension = uri.lastPathSegment.orEmpty().substringAfterLast('.', "").lowercase()
        return extension in setOf(
            "mp4", "m4v", "webm", "mkv", "mov", "3gp", "avi", "ts",
            "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac",
            "jpg", "jpeg", "png", "webp", "gif", "avif",
        )
    }

    private fun streamUri(intent: Intent): android.net.Uri? =
        @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? android.net.Uri)

    private fun extractHttpUrl(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val match = HTTP_URL.find(raw) ?: return null
        return match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\"', '\'')
    }

    private companion object {
        val HTTP_URL = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    }
}

private typealias Uri = android.net.Uri
