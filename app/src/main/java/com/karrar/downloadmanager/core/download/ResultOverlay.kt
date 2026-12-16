package com.karrar.downloadmanager.core.download

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.karrar.downloadmanager.MainActivity
import com.karrar.downloadmanager.R

/**
 * SnapTube-style completion card drawn over whatever app the user is in.
 *
 * Android only allows this when the user granted "Display over other apps"
 * (`Settings.canDrawOverlays`). Without that grant the persistent system
 * notification is still the source of truth, so nothing is silently lost and
 * no permission prompt is forced while a download finishes.
 */
object ResultOverlay {
    private const val AUTO_DISMISS_MS = 6_500L

    private val main = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var currentToken: Long = 0L

    fun show(
        context: Context,
        title: String,
        message: String,
        success: Boolean,
        openLibrary: Boolean,
    ) {
        val app = context.applicationContext
        main.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                !Settings.canDrawOverlays(app)
            ) return@post
            val wm = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                ?: return@post
            runCatching {
                dismissInternal(app, wm)
                val view = buildView(app, wm, title, message, success, openLibrary)
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION")
                        WindowManager.LayoutParams.TYPE_PHONE
                    },
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = dp(app, 10)
                }
                wm.addView(view, params)
                currentView = view
                val token = ++currentToken
                main.postDelayed({
                    if (token == currentToken) dismissInternal(app, wm)
                }, AUTO_DISMISS_MS)
            }
        }
    }

    fun dismiss(context: Context) {
        val app = context.applicationContext
        main.post {
            val wm = app.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return@post
            dismissInternal(app, wm)
        }
    }

    private fun dismissInternal(app: Context, wm: WindowManager) {
        currentToken++
        val view = currentView ?: return
        currentView = null
        runCatching { wm.removeViewImmediate(view) }
    }

    private fun buildView(
        app: Context,
        wm: WindowManager,
        title: String,
        message: String,
        success: Boolean,
        openLibrary: Boolean,
    ): View {
        val accent = if (success) Color.parseColor("#9CF7D9") else Color.parseColor("#FFB4AB")
        val root = FrameLayout(app)
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(app, 18), dp(app, 14), dp(app, 18), dp(app, 14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F21B1B1F"))
                cornerRadius = dp(app, 26).toFloat()
                setStroke(dp(app, 1), accent)
            }
        }
        card.addView(TextView(app).apply {
            text = title
            setTextColor(accent)
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
        })
        card.addView(TextView(app).apply {
            text = message
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(app, 4), 0, dp(app, 10))
        })
        val row = LinearLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        row.addView(TextView(app).apply {
            text = app.getString(R.string.overlay_dismiss)
            setTextColor(Color.parseColor("#D6FFFFFF"))
            textSize = 14f
            setPadding(dp(app, 14), dp(app, 8), dp(app, 14), dp(app, 8))
            setOnClickListener { dismiss(app) }
        })
        row.addView(TextView(app).apply {
            text = app.getString(
                if (openLibrary) R.string.overlay_open_library else R.string.overlay_open_downloads
            )
            setTextColor(Color.parseColor("#15131A"))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(app, 16), dp(app, 8), dp(app, 16), dp(app, 8))
            background = GradientDrawable().apply {
                setColor(accent)
                cornerRadius = dp(app, 20).toFloat()
            }
            setOnClickListener {
                runCatching {
                    val intent = Intent(app, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                        putExtra(
                            if (openLibrary) DownloadService.EXTRA_OPEN_LIBRARY
                            else DownloadService.EXTRA_OPEN_DOWNLOADS,
                            true,
                        )
                    }
                    app.startActivity(intent)
                }
                dismiss(app)
            }
        })
        card.addView(row)
        val layout = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            setMargins(dp(app, 12), 0, dp(app, 12), 0)
        }
        root.addView(card, layout)
        return root
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()
}
