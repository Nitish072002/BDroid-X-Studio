package com.example.bd2modmanager

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.screens.*
import com.example.bd2modmanager.ui.theme.BD2ModManagerTheme
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class StudioTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val context: Context get() = compose.activity
    private val wardrobe by lazy { Wardrobe.read(context) }
    private fun row(code: String, label: String, group: String = code, known: Boolean = true) =
        ModInfo(name = label, character = "Unlisted", costume = "Unlisted", type = "idle",
            uri = Uri.parse("content://test/mods/" + Uri.encode(label)), targetHashedName = if (known) group else null,
            isDirectory = true, resolutionState = if (known) ResolutionState.KNOWN else ResolutionState.UNKNOWN,
            resolvedFamilyKey = code)
    private val mods = listOf(
        row("char103701", "Arines · Little Devil by H.Coel"),
        row("cutscene_char061302", "Dalvi · Bright Moon by linr"),
        row("char002401", "Diana · Adventurer by H.Coel"),
        row("cutscene_char002406", "Diana · Anti-dystopia by linr"),
        row("char000701", "Eclipse · Dimension Witch V1"),
        row("char000701", "Eclipse · Dimension Witch V2"),
        row("cutscene_char061002", "Helena · B-Rank Idol by H.Coel"),
        row("char061002", "Helena · Standing by H.Coel"),
        row("char000202", "Justia · White Reaper"),
        row("char067302", "Levia · Night of Jealousy"),
        row("cutscene_char067302", "Levia · Cutscene"),
        row("char003694", "Olivier · Magical Winter"),
        row("cutscene_char003694", "Olivier · Cutscene"),
        row("char000301", "Scheherazade · The Lapis Witch"),
        row("missing", "Unresolved archive", known = false)
    )
    private val folder = Uri.parse("content://test/tree/mods")
    private var selected by mutableStateOf(setOf(mods[1].uri, mods[4].uri, mods[6].uri))
    private var repackCount = 0
    private var picked = false
    private var saved = ""
    private val actions = Actions(
        pick = { picked = true }, add = {}, scan = {}, refresh = {},
        toggle = { selected = if (it in selected) selected - it else selected + it },
        visible = { selected = if (selected.containsAll(it)) selected - it.toSet() else selected + it },
        clear = { selected = emptySet() }, preview = {}, restore = {}, repack = { repackCount++ },
        merge = {}, unpack = {}, quality = {}, astc = {}, access = {}, save = { saved = it }, remove = {}, apply = {}, play = {}
    )

    private fun show(first: Boolean = false) {
        val db = wardrobe
        compose.setContent {
            BD2ModManagerTheme {
                StudioScreen(if (first) StudioData(db, null, emptyList(), emptySet()) else
                    StudioData(db, folder, mods, selected), actions)
            }
        }
        compose.waitForIdle()
    }

    // Render the real Compose hierarchy with local fixtures. No game, network or permission requests.
    private fun capture(name: String) {
        compose.waitForIdle()
        Thread.sleep(350)
        compose.waitForIdle()
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(frame))
            File("build/studio-renders").apply { mkdirs() }.resolve(name + ".png").outputStream().use {
                frame.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun allArtworkAndIdentifiers() {
        assertEquals(215, wardrobe.outfits.size)
        assertEquals(241, wardrobe.outfits.flatMap { it.ids }.distinct().size)
        for (o in wardrobe.outfits) {
            for (p in listOf("portraits/" + o.id + ".webp", "heads/" + o.id + ".png")) {
                context.assets.open("studio/" + p).use { assertTrue(it.read() >= 0) }
            }
            o.ids.forEach { assertEquals(o, wardrobe.identify(row("char" + it, "test")).outfit) }
            o.dating.forEach { assertEquals(o, wardrobe.identify(row("illust_dating" + it, "test")).outfit) }
        }
        assertEquals(Kind.NPC, wardrobe.identify(row("npc300302", "A")).kind)
        assertEquals(Kind.SCENE, wardrobe.identify(row("specialillust130", "A")).kind)
        assertEquals(Kind.GAME, wardrobe.identify(row("RhythmHitAnim", "A")).kind)
        assertEquals(Kind.DATE, wardrobe.identify(row("illust_dating20", "A")).kind)
        assertEquals("Dalvi", wardrobe.identify(row("illust_dating20", "A")).outfit?.name)
    }

    @Test fun filtersAndMissingProfiles() {
        val entries = mods.map(wardrobe::identify)
        val matches = visibleEntries(entries, selected, "author:h.coel type:cutscene", "All", "All", "Name")
        assertEquals("Helena", matches.single().outfit?.name)
        assertFalse(entries.last().mod.ready)
        assertEquals(1, visibleEntries(entries, selected, "", "All", "Needs review", "Name").size)
        val profile = Profile("Trip", listOf(mods.last().uri.toString(), "absent", mods[0].uri.toString()))
        assertEquals(listOf(mods[0].uri), profile.available(mods))
        val racks = wardrobe.outfits.map { outfit -> Rack(outfit, entries.filter { it.outfit == outfit }) }
        assertEquals(1, visibleRacks(racks, "eclipse", "With mods", "All", "All", false, "Standing","Name").size)
        assertTrue(visibleRacks(racks, "Diana", "No mods", "All", "All", false, "Cutscene","Name").isEmpty())
    }

    @Test fun separateBatches() {
        val one = com.example.bd2modmanager.utils.BatchOutput()
        val two = com.example.bd2modmanager.utils.BatchOutput()
        assertNotEquals(one.folder, two.folder)
        assertTrue(one.relative.startsWith("Download/BDroidStudio/"))
        assertTrue(one.command.isEmpty())
        val demo = File(context.cacheDir, "__data").apply { writeText("sample") }
        one.record(context, Uri.fromFile(demo), "sample/1234/__data", demo)
        assertFalse(one.command.contains("cp -R"))
        assertFalse(one.command.contains("/Download/Shared"))
        assertTrue(one.command.contains(one.relative))
        assertFalse(one.command.contains(two.relative))
    }

    @Test @Config(qualifiers = "w823dp-h390dp-land-xhdpi")
    fun landscape() {
        show()
        compose.onNodeWithContentDescription("Characters").performClick()
        compose.onNodeWithTag("gallery").assertExists()
        capture("landscape")
    }

    @Test fun firstRun() {
        show(true)
        capture("first")
        compose.onNodeWithText("Choose mods folder").performClick()
        assertTrue(picked)
        compose.onNodeWithText("Browse characters").performClick()
        compose.onNodeWithTag("gallery").assertExists()
        compose.onNodeWithContentDescription("List view").performClick()
        compose.onNodeWithContentDescription("Grid view").assertExists()
    }

    @Test fun phoneBrowser() {
        show()
        capture("mods")
        compose.onNodeWithText("Characters").performClick()
        capture("characters")
        compose.onNodeWithText("Dimension Witch").performClick()
        compose.onNodeWithText("Mods for this costume").assertExists()
        compose.onNodeWithText("Eclipse · Dimension Witch V2").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithText("Review (4)").performClick()
        compose.onNodeWithText("Shared target · 2 mods").assertExists()
        assertEquals(0, repackCount)
        compose.onNodeWithText("Repack selected").performClick()
        assertEquals(1, repackCount)
    }

    @Test fun filterAndSelectionScope() {
        show()
        compose.onNode(hasSetTextAction()).performTextInput("Diana")
        compose.onNodeWithText("Select shown").performClick()
        assertEquals(5, selected.size)
        compose.onNodeWithText("Deselect shown").performClick()
        assertEquals(3, selected.size)
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithContentDescription("Filters and sorting").performClick()
        compose.onNodeWithText("Needs review").performClick()
        compose.onNodeWithText("Apply filters").performScrollTo().performClick()
        compose.onNodeWithText("Unresolved archive").assertExists()
        compose.onNodeWithText("Select shown").assertIsNotEnabled()
    }

    @Test fun toolsAndProfiles() {
        show()
        compose.onNodeWithText("Tools").performClick()
        capture("tools")
        compose.onNodeWithText("Profiles").performClick()
        compose.onNodeWithText("Save selection").performClick()
        compose.onNodeWithText("New profile").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("Party")
        compose.onNodeWithText("Save").performScrollTo().performClick()
        assertEquals("Party", saved)
    }

    @Test @Config(qualifiers = "w1152dp-h800dp-land-hdpi")
    fun tablet() {
        show()
        compose.onNodeWithText("Author").assertExists()
        capture("wide-mods")
        compose.onNodeWithText("Characters").performClick()
        compose.onNodeWithText("Filters").assertExists()
        compose.onNodeWithText("Launch game").assertExists()
        capture("tablet")
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun smallWindow() {
        show()
        compose.onNodeWithText("Characters").performClick()
        compose.onNodeWithTag("gallery").assertExists()
        capture("small")
    }
}
