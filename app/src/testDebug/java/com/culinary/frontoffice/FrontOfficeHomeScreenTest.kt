package com.culinary.frontoffice

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.culinary.core.designsystem.theme.CulinaryTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h840dp")
class FrontOfficeHomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun homeShowsFrontOfficeWorkspaceAndSwitchesBackToKitchen() {
        var switchedToKitchen = false

        compose.setContent {
            CulinaryTheme {
                FrontOfficeHomeRoute(
                    onSwitchToKitchen = { switchedToKitchen = true },
                )
            }
        }

        compose.onNodeWithText("营业状态").assertIsDisplayed()
        compose.onNodeWithText("桌台").assertIsDisplayed()
        compose.onNodeWithText("服务提醒").assertIsDisplayed()
        compose.onNodeWithText("今日经营").assertIsDisplayed()
        compose.onNodeWithContentDescription("当前工作区：前厅").assertIsDisplayed()
        compose.onNodeWithContentDescription("切换到后厨").performClick()

        assertThat(switchedToKitchen).isTrue()
    }
}
