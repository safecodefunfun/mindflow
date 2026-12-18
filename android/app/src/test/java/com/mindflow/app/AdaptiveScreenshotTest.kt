package com.mindflow.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.mindflow.app.ui.MindFlowApp
import com.mindflow.app.ui.adaptive.FoldState
import com.mindflow.app.ui.theme.MindFlowTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 用 Robolectric 原生图形渲染各断点截图，顺带回归导航与导图交互。
 * 截图输出到 android/screenshots/。
 *
 * 说明：Robolectric 下无法使用 Compose 的 captureToImage（依赖真实帧回调），
 * 这里直接把 decorView 画进软件 Bitmap。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class AdaptiveScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        rule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        val view: View = rule.activity.window.decorView
        if (view.width == 0 || view.height == 0) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val dir = File("../screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun compact_phone() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        // 底部导航三入口都在
        rule.onNodeWithText("Ray").assertExists()
        rule.onNodeWithText("知识库").assertExists()
        rule.onNodeWithText("页面").assertExists()
        capture("compact-phone")

        // 抽屉承载页面列表
        rule.onNodeWithContentDescription("页面列表").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("MindFlow 库").assertExists()
        capture("compact-drawer")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun compact_long_press_menu() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("Q1 目标").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithText("添加子块").assertExists()
        rule.onNodeWithText("添加子块").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("已执行：添加子块（占位）").assertExists()
        capture("compact-node-action")
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun compact_pinch_zoom() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("适应画布").assertExists()
        val before = zoomLabel()

        // 双指外扩：真实走 detectTransformGestures
        rule.onRoot().performTouchInput {
            val c = center
            down(0, c + Offset(-40f, 0f))
            down(1, c + Offset(40f, 0f))
            advanceEventTime(16)
            moveTo(0, c + Offset(-160f, 0f))
            moveTo(1, c + Offset(160f, 0f))
            advanceEventTime(16)
            up(0)
            up(1)
        }
        rule.waitForIdle()
        capture("compact-pinched")
        assertNotEquals("双指缩放后缩放比例应变化", before, zoomLabel())

        // 缩放按钮同样可用
        rule.onNodeWithContentDescription("放大").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("适应画布").assertExists()
    }

    private fun zoomLabel(): String =
        rule.onNodeWithTag("zoom-percent")
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString { it.text }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-xhdpi")
    fun medium_tablet() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("MindFlow 库").assertExists()
        rule.onNodeWithText("移动端适配方案").assertExists()
        capture("medium-tablet")
    }

    @Test
    @Config(qualifiers = "w840dp-h900dp-xhdpi")
    fun expanded_840_two_panes_inspector_collapsed() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("MindFlow 库").assertExists()
        rule.onNodeWithText("块详情").assertDoesNotExist()
        rule.onNodeWithContentDescription("属性面板").assertExists()
        capture("expanded-840-collapsed")
    }

    @Test
    @Config(qualifiers = "w900dp-h900dp-xhdpi")
    fun expanded_900_inspector_expand() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("块详情").assertDoesNotExist()
        rule.onNodeWithContentDescription("属性面板").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("块详情").assertExists()
        capture("expanded-900-inspector-open")
    }

    @Test
    @Config(qualifiers = "w999dp-h900dp-xhdpi")
    fun expanded_999_two_panes_inspector_collapsed() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("块详情").assertDoesNotExist()
        rule.onNodeWithContentDescription("属性面板").assertExists()
        capture("expanded-999-collapsed")
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp-xhdpi")
    fun expanded_1000_three_panes() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("块详情").assertExists()
        rule.onNodeWithContentDescription("属性面板").assertDoesNotExist()
        capture("expanded-1000-three-panes")
    }

    @Test
    @Config(qualifiers = "w1280dp-h860dp-xhdpi")
    fun large_desktop() {
        rule.setContent { MindFlowTheme { MindFlowApp() } }
        rule.waitForIdle()
        rule.onNodeWithText("Large 断点 · 导图 + 文档并排").assertExists()
        capture("large-desktop")
    }

    @Test
    @Config(qualifiers = "w900dp-h1000dp-xhdpi")
    fun fold_vertical_split() {
        rule.setContent {
            MindFlowTheme {
                MindFlowApp(
                    foldState = FoldState(
                        isSeparating = true,
                        isVertical = true,
                        hingeWidthDp = 28,
                        hingeStartDp = 430,
                    ),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("铰链").assertExists()
        capture("fold-vertical")
    }
}
