package com.vessam.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import androidx.core.content.edit
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vessam.music.appearance.contrast
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import com.vessam.music.ui.LibraryScreen

class MainActivity : ComponentActivity() {
    private val model: MusicViewModel by viewModels()
    private val audioPermission get() = if (Build.VERSION.SDK_INT >= 33)
        Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    private var hasAccess by mutableStateOf(false)
    private var needsSettings by mutableStateOf(false)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        updateAccess()
    }

    private fun updateAccess() {
        hasAccess = checkSelfPermission(audioPermission) == PackageManager.PERMISSION_GRANTED
        needsSettings = !hasAccess && getPreferences(MODE_PRIVATE).getBoolean("requested", false) &&
            !shouldShowRequestPermissionRationale(audioPermission)
        model.permission(hasAccess)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val theme by model.appearance.collectAsStateWithLifecycle()
            val lightBackground = contrast(0, theme.active.background) >= contrast(0xFFFFFF, theme.active.background)
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.isAppearanceLightStatusBars = lightBackground
                bars.isAppearanceLightNavigationBars = lightBackground
            }
            LibraryScreen(model, hasAccess, needsSettings) {
                if (needsSettings) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
                } else {
                    getPreferences(MODE_PRIVATE).edit { putBoolean("requested", true) }
                    permission.launch(audioPermission)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateAccess()
        model.connect()
    }
}
