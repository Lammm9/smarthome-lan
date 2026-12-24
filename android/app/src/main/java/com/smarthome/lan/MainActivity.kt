package com.smarthome.lan

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import com.smarthome.lan.ui.SmartHomeDashboard
import com.smarthome.lan.ui.theme.SmartHomeTheme
import com.smarthome.lan.ui.theme.ThemeMode
import com.smarthome.lan.viewmodel.DashboardViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: DashboardViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
                val app = application as SmartHomeApp
                return DashboardViewModel(app.client) { app.acquireMulticastLock() } as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getSharedPreferences("smarthome_prefs", Context.MODE_PRIVATE)
        setContent {
            var themeMode by remember {
                mutableStateOf(ThemeMode.fromPref(prefs.getString("theme_mode", ThemeMode.SYSTEM.prefValue)))
            }
            SmartHomeTheme(themeMode = themeMode) {
                SmartHomeDashboard(
                    viewModel = viewModel,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        themeMode = mode
                        prefs.edit().putString("theme_mode", mode.prefValue).apply()
                    },
                )
            }
        }
    }
}
