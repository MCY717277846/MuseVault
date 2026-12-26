package com.musevault.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import com.musevault.app.data.prefs.ThemePrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class MainActivity : ComponentActivity() {

    private val viewModel: MuseVaultViewModel by viewModels()
    private var incomingSharedUris by mutableStateOf<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialDark = runBlocking { ThemePrefs(applicationContext).isDarkTheme.first() }
        applySystemBars(isDark = initialDark)
        handleIncomingIntent(intent)

        setContent {
            MuseVaultApp(
                viewModel = viewModel,
                incomingSharedUris = incomingSharedUris,
                onConsumedSharedUris = { incomingSharedUris = emptyList() },
                onThemeChanged = { isDark -> applySystemBars(isDark) }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null || intent.type?.startsWith("image/") != true) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (uri != null) {
                    incomingSharedUris = listOf(uri)
                }
                intent.action = null
                intent.removeExtra(Intent.EXTRA_STREAM)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (!uris.isNullOrEmpty()) {
                    incomingSharedUris = uris
                }
                intent.action = null
                intent.removeExtra(Intent.EXTRA_STREAM)
            }
        }
    }

    private fun applySystemBars(isDark: Boolean) {
        val bgColor = if (isDark) 0xFF0A0A0A.toInt() else 0xFFF7F7F5.toInt()
        window.setBackgroundDrawable(ColorDrawable(bgColor))
        val barStyle = if (isDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle
        )
    }
}
