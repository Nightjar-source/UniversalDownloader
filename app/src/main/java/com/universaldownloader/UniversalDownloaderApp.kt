package com.universaldownloader

import android.app.Application
import android.util.Log
import java.io.File

class UniversalDownloaderApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // The device is the only place a native engine failure can be observed.
        // Record the real stack trace before the default handler closes the app
        // so the reason can be read instead of guessed.
        installCrashRecorder()
        container = AppContainer(this)
    }

    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                File(filesDir, CRASH_FILE).writeText(
                    "version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                        Log.getStackTraceString(throwable)
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        const val CRASH_FILE = "last-crash.txt"
    }
}
