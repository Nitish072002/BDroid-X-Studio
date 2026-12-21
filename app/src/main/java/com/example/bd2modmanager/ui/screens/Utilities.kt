package com.example.bd2modmanager.ui.screens

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.bd2modmanager.BuildConfig
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.components.*
import com.example.bd2modmanager.ui.theme.*

@Composable
internal fun ProfileScreen(data: StudioData, a: Actions, goBack: () -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf("") }
    var loading by rememberSaveable { mutableStateOf("") }
    val same = data.profiles.firstOrNull { it.name.equals(input.trim(), true) }
    val old = data.profiles.firstOrNull { it.name == deleting }
    val chosen = data.profiles.firstOrNull { it.name == loading }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Tile, RoundedCornerShape(17.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.Layers, null, Modifier.size(28.dp), tint = Hot)
                Text("Current selection", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                Text(if (data.selected.isEmpty()) "Select mods, then come back here to save a set for this folder."
                    else "${data.selected.size} selected. Save this combination to load it again later.",
                    color = Ash, style = MaterialTheme.typography.bodyMedium)
                if (data.selected.isEmpty()) Primary("Browse mods", Icons.Outlined.Widgets, Modifier.fillMaxWidth(), action = goBack)
                else if (!naming) Primary("Save selection", Icons.Outlined.Add, Modifier.fillMaxWidth(), enabled = !data.busy) {
                    input = ""
                    naming = true
                } else {
                    Text(if (same == null) "New profile" else "Update profile", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = input, onValueChange = { input = it.take(36) },
                        modifier = Modifier.fillMaxWidth(), label = { Text("Profile name") }, singleLine = true)
                    if (same != null) Text("This replaces the saved selection for " + same.name + ".", color = Hot)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton({ naming = false }) { Text("Cancel") }
                        Button({ a.save(input); naming = false }, enabled = input.isNotBlank() && !data.busy) {
                            Text(if (same == null) "Save" else "Replace")
                        }
                    }
                }
            }
        }
        if (data.profiles.isNotEmpty()) item { Section("Saved in this folder") }
        items(data.profiles, key = { it.name }) { profile ->
            val resolved = profile.available(data.mods)
            val active = resolved.size == profile.mods.size && resolved == data.selected.toList()
            Row(Modifier.fillMaxWidth().background(Tile, RoundedCornerShape(14.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(profile.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (active) "Selected" else "${resolved.size} of ${profile.mods.size} available",
                        fontSize = 13.sp, color = if (active) Moss else Ash)
                }
                TextButton({ loading = profile.name }, enabled = resolved.isNotEmpty() && !data.busy) { Text("Load") }
                IconButton({ deleting = profile.name }) { Icon(Icons.Outlined.DeleteOutline, "Delete " + profile.name, tint = Ash) }
            }
        }
    }
    if (old != null) Confirm("Delete profile?", "Remove “" + old.name + "” from this folder’s profiles? Your mod files will stay in place.",
        "Delete", { deleting = "" }) { a.remove(old); deleting = "" }
    if (chosen != null) {
        val count = chosen.available(data.mods).size
        Confirm("Load “" + chosen.name + "”?", "Replace your selection with $count available mods. " +
            (if (count < chosen.mods.size) "Unavailable entries will be skipped. " else "") +
            "You can review them before repacking.", "Load", { loading = "" }) {
            a.apply(chosen); loading = ""; goBack()
        }
    }
}

@Composable
internal fun Confirm(title: String, body: String, ok: String, cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = cancel, title = { Text(title) }, text = { Text(body) },
        confirmButton = { TextButton(confirm) { Text(ok) } },
        dismissButton = { TextButton(cancel) { Text("Cancel") } })
}

@Composable
internal fun Section(title: String) {
    Text(title, color = Hot, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
}

@Composable
internal fun PackingControls(data: StudioData, a: Actions) {
    Column(Modifier.fillMaxWidth().background(Tile, RoundedCornerShape(15.dp)).padding(14.dp)) {
        Text("Texture quality", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text("Match the quality selected in your game.", fontSize = 13.sp, color = Ash)
        Row(Modifier.padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("SD", "HD", "FHD").forEach { quality ->
                Pill(quality, data.quality == quality, { if (!data.busy) a.quality(quality) })
            }
        }
        HorizontalDivider(color = Edge)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ASTC compression", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Smaller textures, longer repacks.", fontSize = 12.sp, color = Ash)
            }
            Switch(data.astc, { a.astc(it) }, enabled = !data.busy)
        }
    }
}

internal fun Uri?.shortPath() = this?.lastPathSegment?.substringAfter(':')?.ifEmpty { "Storage" } ?: "No folder selected"

@Composable
internal fun ToolsScreen(data: StudioData, a: Actions) {
    var confirmMerge by rememberSaveable { mutableStateOf(false) }
    val selected = data.mods.singleOrNull { it.uri in data.selected }
    val merge = selected?.isDirectory == true && !data.busy
    LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.fillMaxSize()) {
        item { Banner(Modifier.fillMaxWidth().height(138.dp)) }
        item { Primary("Launch game", Icons.Outlined.PlayArrow, Modifier.fillMaxWidth(), action = a.play) }
        item { Section("Library") }
        item { OptionRow("Mods folder", data.folder.shortPath(), Icons.Outlined.FolderOpen, !data.busy, a.pick) }
        item { OptionRow("Import ZIP", "Copy one archive into this folder", Icons.Outlined.PostAdd, !data.busy && data.folder != null, a.add) }
        item { OptionRow("Refresh game catalog", "Update metadata and rescan the folder", Icons.Outlined.Sync,
            !data.busy && data.folder != null, a.refresh) }
        item { Section("Repacking") }
        item { PackingControls(data, a) }
        item { OptionRow("Shizuku", data.access + " · Optional file transfer", Icons.Outlined.Smartphone,
            data.access != "Connected", a.access) }
        item {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            val context = androidx.compose.ui.platform.LocalContext.current
            Column(Modifier.fillMaxWidth().background(Tile, RoundedCornerShape(15.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Transfer check", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Test read access to the game folder. Check individual files in the copy dialog.",
                    color = Ash, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = a.testTransfer, modifier = Modifier.fillMaxWidth(),
                    enabled = !data.busy && data.access == "Connected") {
                    Text(if (data.testing) "Checking…" else "Test connection")
                }
                if (data.transferReport.isNotBlank()) {
                    Text(data.transferReport, color = Paper, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(data.transferReport))
                        android.widget.Toast.makeText(context, "Transfer details copied", android.widget.Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.fillMaxWidth()) { Text("Copy transfer details") }
                }
            }
        }
        item { Section("Utilities") }
        item { OptionRow("Unpack bundle", "Extract files to Download/outputs", Icons.Outlined.Unarchive, !data.busy, a.unpack) }
        item { OptionRow("Merge Spine", if (merge) selected!!.name else "Select one unzipped mod folder to merge",
            Icons.Outlined.Merge, merge) { confirmMerge = true } }
        item { Section("About") }
        item {
            Text("BDroid X Studio  " + BuildConfig.VERSION_NAME + "\nModified Android edition · BDroid X by Ark Repoleved\nBD2ModManager by bruhnn · Created by @bruhnn\nPC interface and catalog adapted from v4.5.2.\nGPL v3 · Original BDroid X code under MIT.",
                color = Ash, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmMerge && merge) Confirm("Merge Spine in place?",
        "This rewrites atlas and texture files in “" + selected!!.name + "”. Keep a backup of the folder before continuing.",
        "Merge", { confirmMerge = false }) { confirmMerge = false; a.merge() }
}
