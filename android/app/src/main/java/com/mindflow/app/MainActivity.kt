package com.mindflow.app

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.mindflow.app.settings.SettingsStore
import com.mindflow.app.settings.ThemeMode
import com.mindflow.app.settings.UserSettings
import com.mindflow.app.shell.MindFlowApp
import com.mindflow.app.shell.MindFlowViewModel
import com.mindflow.designsystem.theme.MindFlowTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MindFlowViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val settingsStore = SettingsStore(applicationContext)

        setContent {
            var settings by remember { mutableStateOf(settingsStore.load()) }
            val darkTheme = when (settings.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }

            MindFlowTheme(
                darkTheme = darkTheme,
                fontScale = settings.fontScale,
            ) {
                MindFlowApp(
                    viewModel = viewModel,
                    settings = settings,
                    onSettingsChange = { next: UserSettings ->
                        settings = next
                        settingsStore.save(next)
                    },
                )
                SystemBarsAppearance(darkTheme = darkTheme)
            }
        }
    }

    /** 进入后台时把防抖窗口内的最后一笔编辑立即落盘。 */
    override fun onStop() {
        viewModel.flush()
        super.onStop()
    }

    /**
     * 回到前台时补一次自动同步。
     *
     * 对齐 PC 端 `visibilitychange → schedule(800)`：锁屏后回来 / 切去别的 App
     * 再回来时，不用等下一次编辑才拉取远端的改动。
     * `scheduleAutoSync` 自己会看 auto 开关和是否配置了服务器，无条件调用即可。
     */
    override fun onStart() {
        super.onStart()
        viewModel.syncOnForeground()
    }
}

/** 系统栏图标明暗跟随主题；透明系统栏由 enableEdgeToEdge 处理。 */
@Composable
private fun SystemBarsAppearance(darkTheme: Boolean) {
    val view = LocalView.current
    val context = LocalContext.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}
