package com.example.bd2modmanager.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.components.*
import com.example.bd2modmanager.ui.theme.*
import java.text.DateFormat
import java.util.Date

@Composable
internal fun Welcome(data: StudioData, a: Actions, browse: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp, 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(21.dp)).background(Panel)) {
            Banner(Modifier.fillMaxWidth().height(196.dp))
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your mod library", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text("Choose the folder that holds your ZIP files or unzipped mods. You can add more ZIPs after setup.",
                    color = Ash, style = MaterialTheme.typography.bodyMedium)
                if (data.error != null) Text(data.error, color = Rose)
                Primary("Choose mods folder", Icons.Outlined.FolderOpen, Modifier.fillMaxWidth(), action = a.pick)
                OutlinedButton(browse, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Outlined.PeopleAlt, null, Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Browse characters")
                }
            }
        }
        Text("Modified Android edition  ·  PC design by @bruhnn", color = Ash, fontSize = 11.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(14.dp))
    }
}

@Composable
internal fun ModRows(rows: List<Entry>, data: StudioData, a: Actions, state: LazyListState,
                     details: (Entry) -> Unit, reset: () -> Unit, table: Boolean) {
    val active = remember(rows) { rows.filter { it.mod.ready }.map { it.uri } }
    val all = active.isNotEmpty() && data.selected.containsAll(active)
    LazyColumn(Modifier.fillMaxSize().testTag("mods"), state = state, contentPadding = PaddingValues(14.dp, 0.dp, 14.dp, 12.dp)) {
        if (data.error != null) item {
            OptionRow("Check folder", data.error, Icons.Outlined.WarningAmber, action = a.pick)
        }
        if (rows.isEmpty()) item {
            when {
                data.busy -> Empty("Reading library", data.status, Icons.Outlined.HourglassTop)
                data.mods.isNotEmpty() -> Empty("No results", "Try another search or remove the filters.", Icons.Outlined.SearchOff, "Clear filters", reset)
                data.error == null -> {
                    Empty("No mods yet", "Add a mod ZIP or place one folder per mod in " + data.folder.shortPath() + ".",
                        Icons.Outlined.FolderOpen, "Import ZIP", a.add)
                    OptionRow("Choose another folder", data.folder.shortPath(), Icons.Outlined.DriveFileMove, action = a.pick)
                }
            }
        } else {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${rows.size} shown", color = Ash, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    TextButton({ a.visible(active) }, enabled = active.isNotEmpty(), contentPadding = PaddingValues(6.dp, 0.dp)) {
                        Icon(if (all) Icons.Outlined.Deselect else Icons.Outlined.SelectAll, null, Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (all) "Deselect shown" else "Select shown", fontSize = 13.sp)
                    }
                }
            }
            if (table) item { TableHeading() }
            itemsIndexed(rows, key = { _, e -> e.uri.toString() }) { i, e ->
                val first = if (i == 0) 15.dp else 0.dp
                val last = if (i == rows.lastIndex) 15.dp else 0.dp
                Column(Modifier.clip(RoundedCornerShape(first, first, last, last))) {
                    if (table) TableLine(e, data, a, details)
                    else ModLine(e, e.uri in data.selected, { a.toggle(e.uri) }, { details(e) }, { a.preview(e.mod) })
                    if (i < rows.lastIndex) HorizontalDivider(color = Edge.copy(.76f))
                }
            }
        }
    }
}

@Composable
internal fun CostumePanel(rack: Rack, data: StudioData, a: Actions, open: (Entry) -> Unit, close: () -> Unit) {
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 20.dp)) {
        item {
            OutfitHeader(rack)
            Section("Mods for this costume")
        }
        items(rack.items, key = { it.uri.toString() }) { e ->
            ModLine(e, e.uri in data.selected, { a.toggle(e.uri) }, { open(e) }, { a.preview(e.mod) })
            HorizontalDivider(color = Edge)
        }
        if (rack.items.isEmpty()) item {
            Text("No matching mods found in your library.", color = Ash, modifier = Modifier.padding(vertical = 12.dp))
            if (data.folder == null) OptionRow("Choose mods folder", "Scan local ZIPs and folders", Icons.Outlined.FolderOpen) {
                close(); a.pick()
            } else OptionRow("Import ZIP", "Add to your current folder", Icons.Outlined.PostAdd, !data.busy) {
                close(); a.add()
            }
        }
        item { TextButton(close, Modifier.fillMaxWidth()) { Text("Done") } }
    }
}

@Composable
internal fun Details(e: Entry, all: List<Entry>, data: StudioData, a: Actions, goBack: () -> Unit, close: () -> Unit) {
    val m = e.mod
    val same = all.filter { it.mod.ready && it.mod.targetHash == m.targetHash }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp, 0.dp, 18.dp, 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(e.outfit, 56.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(e.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Text(e.kind.label + (if (m.isDirectory) "  ·  Folder" else "  ·  ZIP"), color = e.kind.tone, fontSize = 13.sp)
            }
        }
        Text(m.name, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        if (e.author.isNotEmpty()) Text("Author tag  ·  " + e.author, color = Ash)
        if (m.modifiedAt > 0L) Text("Modified  ·  " + DateFormat.getDateInstance().format(Date(m.modifiedAt)), color = Ash)
        if (!m.ready) Text(m.errorReason.orEmpty().ifBlank {
            if (m.resolutionState == ResolutionState.INVALID) "This mod needs to be split into separate targets."
            else "No target found. Check the asset names or refresh the game catalog."
        }, color = Rose)
        if (m.unresolvedFiles.isNotEmpty()) Text("Unmatched files\n" + m.unresolvedFiles.take(8).joinToString("\n"), color = Hot)
        Primary("Preview animation", Icons.Outlined.PlayArrow, Modifier.fillMaxWidth()) { a.preview(m) }
        if (m.ready) {
            OptionRow(if (e.uri in data.selected) "Deselect mod" else "Select mod", "Use Review to repack and install", Icons.Outlined.CheckBox) { a.toggle(e.uri) }
            Section("Target group")
            Text(m.targetHash.orEmpty(), color = Ash, style = MaterialTheme.typography.bodySmall)
            if (same.size > 1) {
                Text(same.joinToString("\n") { it.mod.name }, color = Paper, fontSize = 13.sp)
                val picked = same.map { it.uri }
                OptionRow(if (data.selected.containsAll(picked)) "Deselect group" else "Select group",
                    "${same.size} mods share this target", Icons.Outlined.SelectAll) { a.visible(picked) }
            }
            OptionRow("Restore original", "Remove mods from this group", Icons.Outlined.Restore, !data.busy) {
                close(); a.restore(requireNotNull(m.targetHash))
            }
        }
        TextButton(goBack, Modifier.fillMaxWidth()) { Text("Back") }
    }
}

@Composable
internal fun Review(data: StudioData, rows: List<Entry>, a: Actions, close: () -> Unit) {
    val byUri = rows.associateBy { it.uri }
    val chosen = data.selected.mapNotNull { byUri[it] }.filter { it.mod.ready }
    val groups = chosen.groupBy { it.mod.targetHash }
    val shared = groups.values.count { it.size > 1 }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            item {
                Text("Review selection", fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Text("${chosen.size} selected  ·  ${groups.size} targets  ·  ${data.quality}" + if (data.astc) " + ASTC" else "",
                    modifier = Modifier.padding(vertical = 8.dp), color = Ash)
                if (shared > 0) Text("Some mods share a target. If two files have the same name, the later selection can replace the earlier one.",
                    color = Hot, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 10.dp))
            }
            groups.values.forEach { group ->
                if (group.size > 1) item { Text("Shared target · ${group.size} mods", color = Hot, fontWeight = FontWeight.Bold) }
                items(group, key = { it.uri.toString() }) { e ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(e.outfit, 35.dp)
                        Text(e.mod.name, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(start = 12.dp))
                        IconButton({ a.toggle(e.uri); if (chosen.size == 1) close() }) {
                            Icon(Icons.Outlined.RemoveCircleOutline, "Remove " + e.mod.name, tint = Ash)
                        }
                    }
                    HorizontalDivider(color = Edge)
                }
            }
            item { Text("Each export gets its own BDroidStudio folder. Copying to the game is a separate step.", color = Ash,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 10.dp)) }
        }
        Primary("Repack selected", Icons.Outlined.Inventory2, Modifier.fillMaxWidth().padding(vertical = 12.dp),
            enabled = chosen.isNotEmpty() && !data.busy && data.selected.size == chosen.size) { close(); a.repack() }
    }
}

@Composable
internal fun TableHeading() {
    Row(Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf("Mod name" to 3.1f, "Type" to 1.3f, "Character" to 2.5f, "Author" to 1.3f, "Modified" to 1.25f)
            .forEach { (heading, width) ->
                Text(heading, modifier = Modifier.weight(width), color = Ash, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TableLine(e: Entry, data: StudioData, a: Actions, details: (Entry) -> Unit) {
    val picked = e.uri in data.selected
    val date = remember(e.mod.modifiedAt) {
        if (e.mod.modifiedAt > 0) DateFormat.getDateInstance(DateFormat.SHORT).format(Date(e.mod.modifiedAt)) else "—"
    }
    val tone = if (e.mod.ready) e.kind.tone else Rose
    Row(Modifier.fillMaxWidth().background(if (picked) androidx.compose.ui.graphics.Color(0xff302720) else Panel)
        .combinedClickable(onClick = { if (e.mod.ready) a.toggle(e.uri) else details(e) },
            onLongClickLabel = "Preview", onLongClick = { a.preview(e.mod) }).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(picked, { a.toggle(e.uri) }, enabled = e.mod.ready)
        TableCell(e.mod.name, 3.1f)
        Row(Modifier.weight(1.3f), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (e.mod.ready) e.kind.symbol else Icons.Outlined.ErrorOutline, null, Modifier.size(17.dp), tint = tone)
            Text(if (e.mod.ready) e.kind.label else "Check", fontSize = 13.sp, color = tone, modifier = Modifier.padding(start = 4.dp))
        }
        Row(Modifier.weight(2.5f), verticalAlignment = Alignment.CenterVertically) {
            Avatar(e.outfit, 32.dp)
            Spacer(Modifier.width(7.dp))
            TableCell(e.title, 1f)
        }
        TableCell(e.author.ifEmpty { "—" }, 1.3f)
        TableCell(date, 1.25f)
        IconButton({ details(e) }) { Icon(Icons.Outlined.MoreVert, "Details for " + e.mod.name, tint = Ash) }
    }
}

@Composable
private fun RowScope.TableCell(value: String, weight: Float) {
    Text(value, Modifier.weight(weight).padding(end = 8.dp), fontSize = 13.sp, lineHeight = 18.sp,
        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}
