package studio.bw.camera

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.Rule
import org.junit.Test

class ControlsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(matcher: SemanticsMatcher) {
        ui.waitUntil(10_000) { ui.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun chooseLanguage(show: String, camera: String, language: String, option: String) {
        waitFor(hasContentDescription(show))
        ui.onNodeWithText(camera).assertDoesNotExist()
        ui.onNodeWithContentDescription(show).performClick()
        ui.onNodeWithText(camera).performClick()
        ui.onNodeWithText(language).performScrollTo().performClick()
        ui.onNodeWithText(option).performClick()
    }

    @Test fun controlsStartClosedAndLanguageSurvivesRecreation() {
        val original = ui.runOnIdle { AppCompatDelegate.getApplicationLocales() }
        try {
            ui.runOnIdle { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) }
            chooseLanguage("Show controls", "Camera", "Language", "繁體中文")
            waitFor(hasContentDescription("展開控制面板"))
            ui.activityRule.scenario.recreate()
            chooseLanguage("展開控制面板", "相機", "語言", "English")
            waitFor(hasContentDescription("Show controls"))
            ui.onNodeWithText("Filters").assertDoesNotExist()
            ui.onNodeWithContentDescription("Import photo").assertIsDisplayed()
        } finally {
            ui.runOnIdle { AppCompatDelegate.setApplicationLocales(original) }
        }
    }
}
