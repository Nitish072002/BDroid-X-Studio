package com.example.bd2modmanager

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.example.bd2modmanager.ui.viewmodel.MainViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class LaunchTest {
    @get:Rule val device = createAndroidComposeRule<MainActivity>()

    @Test fun browseBeforeChoosingFolder() {
        device.onNodeWithText("Choose mods folder").assertIsDisplayed()
        device.onNodeWithText("Browse characters").performClick()
        device.waitUntil(5000) { device.onAllNodesWithTag("gallery").fetchSemanticsNodes().isNotEmpty() }
        device.onNodeWithTag("gallery").assertIsDisplayed()
        device.onNode(hasSetTextAction()).performTextInput("Dimension Witch")
        device.onNodeWithText("Eclipse").assertIsDisplayed()
        device.onNodeWithContentDescription("Clear search").performClick()
        device.onNodeWithText("Tools").performClick()
        device.onNodeWithText("Texture quality").assertExists()
        val vm = device.runOnIdle { ViewModelProvider(device.activity)[MainViewModel::class.java] }
        assertNull(vm.modSourceDirectoryUri.value)
        assertFalse(vm.isUpdatingCharacters.value)
        assertTrue(vm.selectedMods.value.isEmpty())
    }
}
