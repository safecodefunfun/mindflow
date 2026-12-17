package com.mindflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import com.mindflow.app.ui.MindFlowApp
import com.mindflow.app.ui.adaptive.toFoldState
import com.mindflow.app.ui.theme.MindFlowTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            // 监听折叠屏 / 铰链姿态：Activity 生命周期内持续收集
            val tracker = remember { WindowInfoTracker.getOrCreate(this@MainActivity) }
            val layoutInfo by tracker.windowLayoutInfo(this@MainActivity)
                .collectAsStateWithLifecycle(initialValue = WindowLayoutInfo(emptyList()))
            val density = LocalDensity.current.density
            val foldState = remember(layoutInfo, density) { layoutInfo.toFoldState(density) }

            MindFlowTheme {
                MindFlowApp(foldState = foldState)
            }
        }
    }
}
