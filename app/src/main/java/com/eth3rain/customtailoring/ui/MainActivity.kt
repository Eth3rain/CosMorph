package com.eth3rain.customtailoring.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eth3rain.customtailoring.TailoringApp
import com.eth3rain.customtailoring.data.local.AppSettings
import com.eth3rain.customtailoring.ui.navigation.MainScreen
import com.eth3rain.customtailoring.ui.theme.TailoringTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // 系统栏固定是浅色模式下的样子：图标是深色的、底是透明的，不跟系统的深色模式走（应用只有浅色主题）
        val lightBars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { false }
        enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)

        val container = (application as TailoringApp).container
        setContent {
            val settings by container.settings.settings
                .collectAsStateWithLifecycle(initialValue = AppSettings())

            // 应用固定用浅色主题：暗色模式去掉了（2026-12-14 用户说不要了），配色还留在 Theme.kt 里
            TailoringTheme(darkTheme = false, dynamicColor = settings.dynamicColor) {
                MainScreen()
            }
        }
    }
}
