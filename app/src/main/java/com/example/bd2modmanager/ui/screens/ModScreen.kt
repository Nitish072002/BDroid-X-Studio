@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.bd2modmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.bd2modmanager.R
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.components.*
import com.example.bd2modmanager.ui.theme.*

private enum class Overlay { FILTER, DETAIL, COSTUME, REVIEW, QUALITY }

@Composable
internal fun StudioScreen(data: StudioData, actions: Actions) {
    val entries = remember(data.wardrobe, data.mods) {
        val index = data.wardrobe ?: Wardrobe(emptyList())
        data.mods.map(index::identify)
    }
    val racks = remember(entries, data.wardrobe) {
        val links = entries.groupBy { it.outfit?.id }
        data.wardrobe?.outfits.orEmpty().map { Rack(it, links[it.id].orEmpty()) }
    }
    var page by rememberSaveable { mutableStateOf(Page.MODS) }
    var modSearch by rememberSaveable { mutableStateOf("") }
    var charSearch by rememberSaveable { mutableStateOf("") }
    var modFilters by rememberSaveable { mutableStateOf(Filters()) }
    var charFilters by rememberSaveable { mutableStateOf(defaultGallery) }
    var sidebar by rememberSaveable { mutableStateOf(true) }
    var list by rememberSaveable { mutableStateOf(false) }
    var overlay by rememberSaveable { mutableStateOf<Overlay?>(null) }
    var outfitId by rememberSaveable { mutableStateOf("") }
    var modId by rememberSaveable { mutableStateOf("") }
    val modState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val focus = LocalFocusManager.current
    val chars = page == Page.CHARACTERS
    val library = page == Page.MODS || chars
    val filters = if (chars) charFilters else modFilters
    val query = if (chars) charSearch else modSearch
    val verifiedFilter = if (modFilters.status == "Installed") data.installed.keys else emptySet()
    val shownMods = remember(entries, data.selected, modSearch, modFilters, data.newSources, verifiedFilter) {
        visibleEntries(entries, data.selected, modSearch, modFilters.kind, modFilters.status, modFilters.sort,
            data.newSources, verifiedFilter)
    }
    val shownChars = remember(racks, charSearch, charFilters) {
        with(charFilters) { visibleRacks(racks, charSearch, status, element, gender, collab, kind, sort) }
    }
    val scope = rememberCoroutineScope()
    fun setPage(p: Page) {
        if (p == page) {
            if (chars && shownChars.isNotEmpty()) scope.launch { gridState.animateScrollToItem(0) }
            if (p == Page.MODS && data.folder != null && shownMods.isNotEmpty()) {
                scope.launch { modState.animateScrollToItem(0) }
            }
        }
        focus.clearFocus()
        overlay = null
        page = p
    }
    fun changeFilters(f: Filters) { if (chars) charFilters = f else modFilters = f }
    fun reset() {
        focus.clearFocus()
        if (chars) { charFilters = defaultGallery; charSearch = "" }
        else { modFilters = Filters(); modSearch = "" }
    }
    fun details(e: Entry) {
        actions.seen(e.mod)
        modId = e.uri.toString()
        overlay = Overlay.DETAIL
    }
    val refresh = rememberPullToRefreshState()
    LaunchedEffect(refresh.isRefreshing) {
        if (refresh.isRefreshing) {
            if (!data.busy && data.folder != null) actions.refresh()
            refresh.endRefresh()
        }
    }
    // Reset scroll only on an explicit search/filter change, not while switching tabs.
    var lastModFilter by rememberSaveable { mutableStateOf(modFilters.toString() + modSearch) }
    var lastCharFilter by rememberSaveable { mutableStateOf(charFilters.toString() + charSearch) }
    LaunchedEffect(modSearch, modFilters) {
        val signature = modFilters.toString() + modSearch
        if (signature != lastModFilter) {
            lastModFilter = signature
            modState.scrollToItem(0)
        }
    }
    LaunchedEffect(charSearch, charFilters) {
        val signature = charFilters.toString() + charSearch
        if (signature != lastCharFilter) {
            lastCharFilter = signature
            gridState.scrollToItem(0)
        }
    }
    BackHandler(enabled = overlay == null && (page != Page.MODS || query.isNotEmpty())) {
        if (library && query.isNotEmpty()) {
            if (chars) charSearch = "" else modSearch = ""
            focus.clearFocus()
        } else setPage(Page.MODS)
    }
    val subtitle = if (library && data.scan.running) {
        if (data.scan.total == 0) "Checking game files…" else
            "Checking " + data.scan.checked + "/" + data.scan.total + " · " + data.installed.size + " found"
    } else if (chars && data.scan.issue != null) {
        if (data.access != "Connected") "Connect Shizuku in Tools" else "Check game files in Tools"
    } else when (page) {
        Page.MODS -> if (data.folder == null) stringResource(R.string.app_name) else "${data.selected.size} of ${entries.size} selected"
        Page.CHARACTERS -> "${shownChars.size} " + (if (shownChars.size == 1) "costume" else "costumes") +
            " · ${shownChars.count { row -> row.items.any { it.uri in data.installed } }} installed"
        Page.PROFILES -> "${data.profiles.size} saved · ${data.selected.size} selected"
        Page.TOOLS -> "Settings & utilities"
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val welcome = page == Page.MODS && data.folder == null
        if (!welcome) Box(Modifier.fillMaxWidth().height(222.dp).background(
            Brush.verticalGradient(listOf(Color(0xFF211119), Ink))))
        val wide = maxWidth >= 620.dp
        val small = maxHeight < 490.dp
        val desktop = maxWidth >= 1030.dp && !small
        val table = maxWidth >= 1000.dp && !small
        val compact = maxWidth < 900.dp || small
        val density = LocalDensity.current
        val typing = WindowInsets.ime.getBottom(density) > 0
        val shortHint = maxWidth < 128.dp + 234.dp * density.fontScale
        Row(Modifier.fillMaxSize()) {
            if (wide) SideTabs(page, ::setPage, compact, actions.play)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if ((!typing || !library) && !welcome) Header(page, subtitle, small) {
                    if (page == Page.MODS) {
                        RoundAction(Icons.Rounded.Refresh, "Rescan folder", enabled = !data.busy, action = actions.scan)
                        RoundAction(Icons.Rounded.Add, "Import ZIP", enabled = !data.busy, emphasized = true, action = actions.add)
                    }
                    if (chars) RoundAction(if (list) Icons.Outlined.GridView else Icons.AutoMirrored.Rounded.ViewList,
                        if (list) "Grid view" else "List view") { list = !list }
                    if (!wide && library) RoundAction(Icons.Rounded.PlayArrow, "Launch game", action = actions.play)
                }
                if (data.busy && (data.folder != null || page == Page.TOOLS)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                } else if (library && data.scan.running && data.scan.total > 0) {
                    LinearProgressIndicator(progress = { data.scan.checked.toFloat() / data.scan.total },
                        modifier = Modifier.fillMaxWidth().height(2.dp), color = Hot, trackColor = Tile)
                }
                if (chars || (page == Page.MODS && data.folder != null)) {
                    val hint = when {
                        chars && shortHint -> "Search characters"
                        chars -> "Search characters or costumes"
                        shortHint -> "Search mods"
                        else -> "Search mods, characters, authors"
                    }
                    SearchLine(query, hint,
                        filters != (if (chars) defaultGallery else Filters()),
                        { if (chars) charSearch = it else modSearch = it },
                        { if (desktop && chars) sidebar = !sidebar else overlay = Overlay.FILTER })
                    if (!small && !typing) key(chars) { QuickFilters(chars, filters, ::changeFilters, data.newSources.size) }
                    else Spacer(Modifier.height(5.dp))
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (page) {
                        Page.MODS -> if (data.folder == null) {
                            Welcome(data, actions) { setPage(Page.CHARACTERS) }
                        } else Box(Modifier.fillMaxSize().nestedScroll(refresh.nestedScrollConnection)) {
                            ModRows(shownMods, data, actions, modState, ::details, ::reset, table)
                            if (refresh.progress > 0f || refresh.isRefreshing) {
                                PullToRefreshContainer(refresh, Modifier.align(Alignment.TopCenter))
                            }
                        }
                        Page.CHARACTERS -> when {
                            data.wardrobe == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                            racks.isEmpty() -> Empty("Catalog unavailable", "The bundled character data could not be opened.", Icons.Outlined.ErrorOutline)
                            shownChars.isEmpty() -> Column(Modifier.verticalScroll(rememberScrollState())) {
                                Empty("No matches", "Try a different costume or remove filters.", Icons.Outlined.SearchOff, "Clear filters", ::reset)
                            }
                            else -> Gallery(shownChars, list, data.selected, data.installed.keys, gridState) {
                                outfitId = it.outfit.id
                                overlay = Overlay.COSTUME
                            }
                        }
                        Page.PROFILES -> key(data.folder) { ProfileScreen(data, actions) { setPage(Page.MODS); modFilters = Filters(); modSearch = "" } }
                        Page.TOOLS -> ToolsScreen(data, actions)
                    }
                }
                AnimatedVisibility(library && !typing && data.selected.isNotEmpty()) {
                    ReviewBar(data, { overlay = Overlay.QUALITY }, { overlay = Overlay.REVIEW }, actions.clear)
                }
                if (!wide && !typing) BottomTabs(page, ::setPage)
            }
            if (chars && desktop && sidebar) CharacterSidebar(charFilters, ::changeFilters)
        }
    }

    val current = overlay
    if (current != null) {
        fun close() { overlay = null }
        fun back() { overlay = if (current == Overlay.DETAIL && chars) Overlay.COSTUME else null }
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = ::close, sheetState = sheet, containerColor = Well, contentColor = Paper,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Muted) }) {
            key(current) {
                when (current) {
                    Overlay.FILTER -> FilterPanel(chars, filters) { changeFilters(it); close() }
                    Overlay.QUALITY -> Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        PackingControls(data, actions)
                        TextButton(::close, Modifier.fillMaxWidth()) { Text("Done") }
                    }
                    Overlay.REVIEW -> Review(data, entries, actions, ::close)
                    Overlay.COSTUME -> {
                        val rack = racks.find { it.outfit.id == outfitId }
                        if (rack != null) CostumePanel(rack, data, actions, ::details, ::close)
                        else if (data.wardrobe == null) CircularProgressIndicator()
                        else LaunchedEffect(Unit) { close() }
                    }
                    Overlay.DETAIL -> {
                        val entry = entries.find { it.uri.toString() == modId }
                        if (entry != null) Details(entry, entries, data, actions, ::back, ::close)
                        else LaunchedEffect(Unit) { close() }
                    }
                }
            }
        }
    }
}
