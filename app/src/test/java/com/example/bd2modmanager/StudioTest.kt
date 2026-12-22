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
import com.example.bd2modmanager.ui.dialogs.SelectionRestoreDialog
import com.example.bd2modmanager.service.*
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
    private fun capture(name: String, popup: Boolean = false) {
        compose.waitForIdle()
        Thread.sleep(350)
        compose.waitForIdle()
        compose.runOnIdle {
            val view = if (popup) android.view.inspector.WindowInspector.getGlobalWindowViews()
                .lastOrNull { it.width > 0 && it.height > 0 } ?: compose.activity.window.decorView
                else compose.activity.window.decorView
            val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(frame))
            File("build/studio-renders").apply { mkdirs() }.resolve(name + ".png").outputStream().use {
                frame.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test fun galleryTicksOnlyVerifiedKindsAndSurvivesSwitchingViews() {
        val db = wardrobe
        val standing = row("char001206", "Liatris Neon Stalker [Idle]")
        val cut = row("cutscene_char001206", "Liatris Neon Stalker [Cut]")
        var active by mutableStateOf(emptyMap<Uri, String>())
        compose.setContent {
            BD2ModManagerTheme {
                StudioScreen(StudioData(db,folder,listOf(standing,cut),setOf(standing.uri,cut.uri),installed=active),actions)
            }
        }
        compose.onNodeWithContentDescription("Installed " + standing.name).assertDoesNotExist()
        compose.onNodeWithText("Characters").performClick()
        compose.onNodeWithText("With mods").performClick()
        compose.onNodeWithContentDescription("Standing not verified").assertExists()
        compose.onNodeWithContentDescription("Cutscene installed").assertDoesNotExist()
        compose.runOnIdle { active = mapOf(standing.uri to "idle") }
        compose.onNodeWithContentDescription("Standing installed").assertExists()
        compose.onNodeWithContentDescription("Cutscene not verified").assertExists()
        capture("verified-standing")
        compose.onNodeWithText("Liatris").performClick()
        compose.onNodeWithContentDescription("Installed " + standing.name).assertExists()
        compose.onNodeWithContentDescription("Installed " + cut.name).assertDoesNotExist()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("List view").performClick()
        compose.onNodeWithContentDescription("Standing installed").assertExists()
        compose.runOnIdle { active = emptyMap() }
        compose.onNodeWithContentDescription("Standing installed").assertDoesNotExist()
    }

    @Test fun modDetailsAndReviewDisplayTheSavedCutWithoutClaimingInstallation() {
        val m = row("cutscene_char068002", "Example cutscene")
        val db = wardrobe
        val e = db.identify(m)
        val data = StudioData(db, folder, listOf(m), setOf(m.uri))
        var reviewing by mutableStateOf(false)
        compose.setContent {
            BD2ModManagerTheme {
                if (reviewing) Review(data, listOf(e), actions) {}
                else Details(e, listOf(e), data, actions, {}, {})
            }
        }
        compose.onNodeWithText("Reset animation choices").assertDoesNotExist()
        compose.runOnIdle {
            AnimationChoices(context).select(m.uri.toString(), "cutscene_char068002.skel",
                "7".repeat(64), "A_cut", "A_cut_v2")
        }
        compose.onNodeWithText("Next repack · A_cut_v2").assertExists()
        compose.onNodeWithText("Installed and verified").assertDoesNotExist()
        compose.runOnIdle { reviewing = true }
        compose.onNodeWithText("Next repack · A_cut_v2").assertExists()
        compose.runOnIdle { reviewing = false }
        compose.onNodeWithText("Reset animation choices").performScrollTo().performClick()
        compose.onNodeWithText("Next repack · A_cut_v2").assertDoesNotExist()
        assertEquals(0, repackCount)
    }

    @Test fun newAndInstalledAreIndependentAndDetailsAcknowledgeTheBadge() {
        val db = wardrobe
        var arrivals by mutableStateOf(setOf(mods[0].sourceUri,mods[2].sourceUri))
        var checks = 0
        val callbacks = actions.copy(seen = { arrivals = arrivals - it.sourceUri }, checkInstalled = { checks++ })
        val verified = mapOf(mods[1].uri to "cut",mods[2].uri to "idle")
        compose.setContent {
            BD2ModManagerTheme {
                StudioScreen(StudioData(db,folder,mods,selected,access = "Connected",installed = verified,
                    newSources = arrivals,scan = InstallScan(checked = 12,total = 12,found = verified)), callbacks)
            }
        }
        compose.onNodeWithText("New · 2").assertIsDisplayed()
        compose.onAllNodesWithText("NEW").assertCountEquals(2)
        compose.onNodeWithContentDescription("Installed " + mods[1].name).assertIsDisplayed()
        compose.onNodeWithContentDescription("Installed " + mods[0].name).assertDoesNotExist()
        capture("new-mods")
        compose.onNodeWithText("New · 2").performClick()
        compose.onNodeWithText("2 shown").assertIsDisplayed()
        compose.onNodeWithContentDescription("Select " + mods[0].name).performClick()
        compose.onAllNodesWithText("NEW").assertCountEquals(2)
        compose.onNodeWithContentDescription("Details for " + mods[0].name).performClick()
        compose.onNodeWithText("Back").performScrollTo().performClick()
        compose.onNodeWithText("New · 1").assertIsDisplayed()
        compose.onNodeWithText("1 shown").assertIsDisplayed()
        compose.onNodeWithContentDescription("Filters and sorting").performClick()
        compose.onNodeWithText("Installed").performScrollTo().performClick()
        compose.onNodeWithText("Apply filters").performScrollTo().performClick()
        compose.onNodeWithText("2 shown").assertIsDisplayed()
        compose.onNodeWithText("Tools").performClick()
        compose.onNodeWithText("Check installed mods").performScrollTo().performClick()
        assertEquals(1,checks)
    }

    @Test fun brandAndSettingsStayConnected() {
        assertEquals("Brown Lust II", context.getString(R.string.app_name))
        val db = wardrobe
        var quality by mutableStateOf("FHD")
        var astc by mutableStateOf(false)
        var launches = 0
        val profiles = listOf(Profile("Favourites", selected.map { it.toString() }),
            Profile("Evening", listOf(mods[2].uri.toString(), mods[5].uri.toString())))
        val callbacks = actions.copy(play = { launches++ }, quality = { quality = it }, astc = { astc = it })
        compose.setContent {
            BD2ModManagerTheme {
                StudioScreen(StudioData(db, folder, mods, selected, quality = quality,
                    astc = astc, profiles = profiles), callbacks)
            }
        }
        compose.onNodeWithText("Tools").performClick()
        compose.onNodeWithText("Brown Lust II").assertIsDisplayed()
        compose.onNodeWithText("Launch game").performClick()
        assertEquals(1, launches)
        compose.onNodeWithText("FHD").assertIsSelected()
        compose.onNodeWithText("SD").performScrollTo().performClick()
        compose.onNodeWithText("SD").assertIsSelected()
        assertEquals("SD", quality)
        compose.onNodeWithContentDescription("ASTC compression").performScrollTo().assertIsOff().performClick()
        compose.onNodeWithContentDescription("ASTC compression").assertIsOn()
        assertTrue(astc)
        compose.onNodeWithText("Profiles").performClick()
        compose.onNodeWithText("Favourites").assertIsDisplayed()
        compose.onNodeWithText("Evening").assertIsDisplayed()
        capture("profiles")
        compose.onNodeWithText("Mods").performClick()
        compose.onNodeWithText("SD").assertIsDisplayed()
        compose.onNodeWithContentDescription("Select " + mods[0].name).assertIsOff().performClick()
        compose.onNodeWithContentDescription("Select " + mods[0].name).assertIsOn()
        compose.onNodeWithContentDescription("Installed " + mods[0].name).assertDoesNotExist()
        compose.onNodeWithText("Review (4)").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear selection").performClick()
        compose.onNodeWithText("Review (4)").assertDoesNotExist()
        assertTrue(selected.isEmpty())
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun compactBulkReviewWithRealisticCounts() {
        val db = wardrobe
        val many = List(558) { i -> row("char000701",
            "Eclipse · Dimension Witch · Alternative standing costume " + (i + 1),
            "slot" + i, known = i < 541) }
        var chosen by mutableStateOf(setOf<Uri>())
        val callbacks = actions.copy(visible = { chosen = it.toSet() })
        compose.setContent {
            BD2ModManagerTheme {
                StudioScreen(StudioData(db, folder, many, chosen, quality = "FHD"), callbacks)
            }
        }
        compose.onNodeWithText("Select shown").performClick()
        compose.onNodeWithText("541 of 558 selected").assertIsDisplayed()
        compose.onNodeWithText("FHD").assertIsDisplayed()
        compose.onNodeWithText("Review (541)").assertIsDisplayed()
        capture("bulk-phone")
        compose.onNodeWithText("Review (541)").performClick()
        compose.onNodeWithText("Restore selected").assertIsDisplayed()
        compose.onNodeWithText("Repack selected").assertIsDisplayed()
        assertEquals(0, repackCount)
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
        compose.onNodeWithText("Brown Lust II").assertIsDisplayed()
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

    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi")
    fun restoreSelectedStaysVisibleFor386AndCancelDoesNotRepack() {
        val large = List(398) { i ->
            if (i < 386) row("char000701","Eclipse · Test mod " + (i + 1),"group" + i % 300)
            else row("bad","Unknown $i", known = false)
        }
        var chosen by mutableStateOf(setOf<Uri>())
        var dialog by mutableStateOf<SelectionRestoreState>(SelectionRestoreState.Idle)
        var restores = 0
        val callbacks = actions.copy(visible = { chosen = it.toSet() }, restoreSelected = {
            dialog = SelectionRestoreState.Confirm(RestoreSelection.from(large, chosen, "FHD")!!)
        })
        val index = wardrobe
        compose.setContent {
            BD2ModManagerTheme {
                StudioScreen(StudioData(index, folder, large, chosen, quality = "FHD"), callbacks)
                SelectionRestoreDialog(dialog, true, false, {}, { restores++ }, {},
                    { dialog = SelectionRestoreState.Idle })
            }
        }
        compose.onNodeWithText("Select shown").performClick()
        compose.onNodeWithText("Review (386)").performClick()
        compose.onNodeWithText("Restore selected").assertIsDisplayed()
        compose.onNodeWithText("Repack selected").assertIsDisplayed()
        capture("restore-review", true)
        compose.onNodeWithText("Restore selected").performClick()
        compose.onNodeWithText("Restore selected?").assertIsDisplayed()
        compose.onNodeWithText("386").assertExists()
        compose.onNodeWithText("300").assertExists()
        compose.onNodeWithText("Restore originals").assertIsDisplayed()
        capture("restore-confirm", true)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Restore originals").assertDoesNotExist()
        assertEquals(386,chosen.size)
        assertEquals(0, restores)
        assertEquals(0, repackCount)
    }

    @Test @Config(qualifiers = "w320dp-h568dp-xhdpi")
    fun confirmBeforeRestoringSharedFileAndStopSafely() {
        val plan = RestoreSelection.from(mods, setOf(mods[4].uri),"FHD")!!
        var ui by mutableStateOf<SelectionRestoreState>(SelectionRestoreState.Confirm(plan))
        var connected by mutableStateOf(false)
        var stopping by mutableStateOf(false)
        var starts = 0
        compose.setContent {
            BD2ModManagerTheme {
                SelectionRestoreDialog(ui, connected, stopping, { connected = true },
                    { starts++; ui = SelectionRestoreState.Active(plan) }, { stopping = true },
                    { ui = SelectionRestoreState.Idle })
            }
        }
        compose.onNodeWithText("One unselected mod shares a file",substring=true).performScrollTo().assertExists()
        compose.onNodeWithText("Check Shizuku access").performClick()
        assertEquals(0, starts)
        compose.onNodeWithText("Restore originals").performClick()
        compose.onNodeWithText("Restoring originals").assertExists()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("Stop safely").performClick()
        compose.onNodeWithText("Stopping…").assertIsNotEnabled()
        compose.runOnIdle { ui = SelectionRestoreState.Done(plan, RestoreCounts(), stopped = true) }
        compose.onNodeWithText("Restore stopped").assertExists()
        compose.onNodeWithText("Unverified").assertExists()
        compose.onNodeWithText("Done").performClick()
        assertEquals(1, starts)
        compose.onNodeWithText("Done").assertDoesNotExist()
    }

    @Test fun restoreFromCharactersShowsVerifiedOrPartialResult() {
        var ui by mutableStateOf<SelectionRestoreState>(SelectionRestoreState.Idle)
        val callbacks = actions.copy(restoreSelected = {
            ui = SelectionRestoreState.Confirm(RestoreSelection.from(mods, selected, "HD")!!)
        })
        val index = wardrobe
        compose.setContent {
            BD2ModManagerTheme {
                StudioScreen(StudioData(index, folder, mods, selected), callbacks)
                SelectionRestoreDialog(ui, true, false, {}, {
                    val plan = (ui as SelectionRestoreState.Confirm).plan
                    ui = SelectionRestoreState.Active(plan, RestoreCounts(restored = 1), "Verifying restored file","Mod 2")
                }, {}, { ui = SelectionRestoreState.Idle })
            }
        }
        compose.onNodeWithText("Characters").performClick()
        compose.onNodeWithText("Review (3)").performClick()
        compose.onNodeWithText("Restore selected").performClick()
        compose.onNodeWithText("Restore originals").performClick()
        compose.onNodeWithText("1 of 3 files checked").assertExists()
        compose.runOnIdle {
            val plan = (ui as SelectionRestoreState.Active).plan
            ui = SelectionRestoreState.Done(plan, RestoreCounts(restored = 1,missing = 1,failures = listOf("Offline")))
        }
        compose.onNodeWithText("Restore summary").assertExists()
        compose.onNodeWithText("Not cached").assertExists()
        compose.onNodeWithText("Copy restore details").performScrollTo().performClick()
        compose.runOnIdle {
            val clipboard = compose.activity.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val report = clipboard.primaryClip?.getItemAt(0)?.text.toString()
            assertTrue(report.contains("Offline"))
            assertTrue(report.contains("1 failed"))
        }
        compose.onNodeWithText("Originals verified").assertDoesNotExist()
        compose.runOnIdle {
            val plan = (ui as SelectionRestoreState.Done).plan
            ui = SelectionRestoreState.Done(plan, RestoreCounts(restored=2,original=1,verified=selected))
        }
        compose.onNodeWithText("Originals verified").assertExists()
        compose.onNodeWithText("Copy restore details").assertDoesNotExist()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("gallery").assertExists()
    }
}
