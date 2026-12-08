package com.marvarid.advisors.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.marvarid.advisors.data.AppRepository
import com.marvarid.advisors.data.AuthService
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoginScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private fun auth(): AuthService {
        val dir = ApplicationProvider.getApplicationContext<android.app.Application>().cacheDir
        return AuthService(AppRepository(File(dir, "login-test-${System.nanoTime()}.json")))
    }

    @Test
    fun loginFormShowsSingleUnifiedFormWithoutRoleTabs() {
        rule.setContent {
            MarvaridTheme { LoginScreen(auth()) }
        }
        rule.onNodeWithText("ورود").assertIsDisplayed()
        rule.onNodeWithText("ورود به سامانه داخلی آژانس").assertIsDisplayed()
        // The unified form must not expose a separate admin/advisor switch.
        assertTrue(rule.onAllNodesWithText("ورود مدیر").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("ورود مشاور").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun emptySubmitShowsValidationMessage() {
        rule.setContent {
            MarvaridTheme { LoginScreen(auth()) }
        }
        rule.onNodeWithText("ورود").performClick()
        rule.onNodeWithText("نام کاربری و رمز را وارد کنید").assertIsDisplayed()
    }
}
