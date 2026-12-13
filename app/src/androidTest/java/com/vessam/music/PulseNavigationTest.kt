package com.vessam.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.vessam.music.appearance.Appearance
import com.vessam.music.library.LibraryOrder
import com.vessam.music.ui.LibraryCategories
import com.vessam.music.ui.PulseNavigation
import com.vessam.music.ui.PulseSlider
import com.vessam.music.ui.PulseToggleRow
import com.vessam.music.ui.VessamTheme
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import androidx.compose.ui.platform.testTag

class PulseNavigationTest {
    @get:Rule val ui = createComposeRule()

    @Test fun tabsKeepTheirActionsAndNamesWithLargeTextAndNarrowWidth() {
        val width = mutableIntStateOf(480)
        val fontScale = mutableFloatStateOf(1f)
        val page = mutableIntStateOf(R.string.home)
        val settings = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.nav_settings)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale.floatValue)) {
                VessamTheme(Appearance()) {
                    PulseNavigation(page.intValue, { page.intValue = it }, Modifier.requiredWidth(width.intValue.dp))
                }
            }
        }

        val settingsTab = ui.onNodeWithTag("nav-${R.string.settings}")
        settingsTab.assertTextEquals(settings).assertHeightIsAtLeast(48.dp)
        ui.runOnIdle {
            width.intValue = 320
            fontScale.floatValue = 2f
        }
        for (destination in listOf(R.string.home, R.string.library, R.string.playlists, R.string.settings)) {
            ui.onNodeWithTag("nav-$destination").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).assertHasClickAction()
        }
        settingsTab.assertContentDescriptionEquals(settings)
        settingsTab.performSemanticsAction(SemanticsActions.OnClick) { it() }
        settingsTab.assertIsSelected()
    }

    @Test fun libraryCategoriesFitAndRemainSelectableAt320DpWithLargeText() {
        val selected = mutableStateOf(LibraryOrder.TITLE)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                VessamTheme(Appearance()) {
                    Box(Modifier.requiredWidth(320.dp)) {
                        LibraryCategories(selected.value) { selected.value = it }
                    }
                }
            }
        }
        LibraryOrder.entries.forEach { order ->
            ui.onNodeWithTag("library-category-${order.name}")
                .assertIsDisplayed()
            ui.onNodeWithTag("library-category-${order.name}").assertHeightIsAtLeast(48.dp).assertHasClickAction()
        }
        val genre = ui.onNodeWithTag("library-category-GENRE")
        genre.performSemanticsAction(SemanticsActions.OnClick) { it() }
        genre.assertIsSelected()
    }

    @Test fun pulseSettingsKeepTheirTouchTargetsAndSliderRangeOnCompactScreens() {
        val enabled = mutableStateOf(false)
        val gain = mutableFloatStateOf(1f)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                VessamTheme(Appearance()) {
                    Column(Modifier.requiredWidth(288.dp)) {
                        PulseToggleRow("Playback haptic feedback", enabled.value, { enabled.value = it },
                            Modifier.testTag("pulse-toggle"))
                        PulseSlider(gain.floatValue, { gain.floatValue = it },
                            Modifier.testTag("pulse-slider"), valueRange = .5f..3f)
                    }
                }
            }
        }
        val toggle = ui.onNodeWithTag("pulse-toggle")
        toggle.performSemanticsAction(SemanticsActions.OnClick) { it() }
        toggle.assertIsOn()
        val slider = ui.onNodeWithTag("pulse-slider").assertHeightIsAtLeast(48.dp)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(2.5f) }
        ui.runOnIdle { assertEquals(2.5f, gain.floatValue, .001f) }
    }
}
