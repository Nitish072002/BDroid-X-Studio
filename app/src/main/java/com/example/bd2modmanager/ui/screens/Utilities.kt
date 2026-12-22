package com.example.bd2modmanager.ui.screens

import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import com.example.bd2modmanager.R
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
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
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Tint, Panel)),
                RoundedCornerShape(23.dp)).border(.7.dp, Color.White.copy(.1f), RoundedCornerShape(23.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val portraits = remember(data.mods, data.selected, data.wardrobe) {
                    data.mods.asSequence().filter { it.uri in data.selected }.mapNotNull { data.wardrobe?.identify(it)?.outfit }
                        .distinctBy { it.id }.take(5).toList()
                }
                if (portraits.isEmpty()) Icon(Icons.Rounded.Layers, null, Modifier.size(30.dp), tint = Gold)
                else Row(horizontalArrangement = Arrangement.spacedBy((-7).dp)) {
                    portraits.forEach { Avatar(it, 46.dp) }
                }
                Text("Current selection", style = MaterialTheme.typography.titleLarge)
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
            Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(17.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(profile.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (active) "Selected" else "${resolved.size} of ${profile.mods.size} available",
                        fontSize = 13.sp, color = if (active) Moss else Ash)
                }
                TextButton({ loading = profile.name }, enabled = resolved.isNotEmpty() && !data.busy) { Text("Load") }
                IconButton({ deleting = profile.name }) { Icon(Icons.Rounded.DeleteOutline, "Delete " + profile.name, tint = Rose) }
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
    Text(title, color = Ash, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 9.dp, top = 12.dp))
}

@Composable
internal fun PackingControls(data: StudioData, a: Actions) {
    GroupedPanel {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
            Text("Texture quality", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text("Match your in-game setting.", style = MaterialTheme.typography.bodySmall, color = Ash)
            Spacer(Modifier.height(8.dp))
            Segmented(listOf("SD", "HD", "FHD"), data.quality, !data.busy, a.quality)
        }
        InsetDivider(16.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text("ASTC compression", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text("Smaller files, longer repacks.", style = MaterialTheme.typography.bodySmall, color = Ash)
            }
            SettingSwitch(data.astc, !data.busy, "ASTC compression", a.astc)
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
        item {
            GroupedPanel {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppIcon(Modifier.size(55.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                        Text("Version " + BuildConfig.VERSION_NAME +
                            (if (BuildConfig.APPLICATION_ID.endsWith(".cuts")) " · Cuts" else " · Studio"),
                            color = Ash, style = MaterialTheme.typography.bodySmall)
                    }
                }
                InsetDivider(14.dp)
                OptionRow("Launch game", "BrownDust II", Icons.Rounded.PlayArrow, grouped = true, action = a.play)
            }
        }
        item { Section("Library") }
        item {
            GroupedPanel {
                OptionRow("Mods folder", data.folder.shortPath(), Icons.Rounded.Folder, !data.busy,
                    tone = Color(0xff147be4), grouped = true, action = a.pick)
                InsetDivider()
                OptionRow("Import ZIP", "Add an archive to this folder", Icons.Rounded.Add, !data.busy && data.folder != null,
                    tone = Color(0xff249758), grouped = true, action = a.add)
                InsetDivider()
                OptionRow("Refresh game catalog", "Update metadata and rescan", Icons.Rounded.Sync,
                    !data.busy && data.folder != null, tone = Color(0xff8854cc), grouped = true, action = a.refresh)
            }
        }
        item { Section("Repacking") }
        item { PackingControls(data, a) }
        item { Section("File transfer") }
        item {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            val context = androidx.compose.ui.platform.LocalContext.current
            val connected = data.access == "Connected"
            GroupedPanel {
                OptionRow("Shizuku", data.access, Icons.Rounded.Smartphone, !connected, grouped = true,
                    tone = if (connected) Color(0xff249758) else Color(0xff5264c1), action = a.access)
                InsetDivider()
                OptionRow(if (data.testing) "Checking…" else "Test connection", "Check read access to the game folder",
                    Icons.Rounded.VerifiedUser, !data.busy && connected, tone = Color(0xff157abb),
                    grouped = true, action = a.testTransfer)
                InsetDivider()
                OptionRow("Check installed mods", when {
                    data.folder == null -> "Choose your mods folder first"
                    !connected -> "Connect Shizuku to read game files"
                    else -> data.scan.detail
                }, Icons.AutoMirrored.Rounded.FactCheck, !data.busy && !data.scan.running && data.folder != null,
                    tone = Color(0xff269c79), grouped = true, action = if (connected) a.checkInstalled else a.access)
                if (data.transferReport.isNotBlank()) {
                    InsetDivider(16.dp)
                    Text(data.transferReport, Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        color = Paper, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(data.transferReport))
                        android.widget.Toast.makeText(context, "Transfer details copied", android.widget.Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.fillMaxWidth()) { Text("Copy transfer details") }
                }
            }
        }
        item { Section("Utilities") }
        item {
            GroupedPanel {
                OptionRow("Unpack bundle", "Extract files to Download/outputs", Icons.Rounded.Unarchive, !data.busy,
                    tone = Color(0xffba6612), grouped = true, action = a.unpack)
                InsetDivider()
                OptionRow("Merge Spine", if (merge) selected!!.name else "Select one unzipped mod folder",
                    Icons.Rounded.Merge, merge, tone = Color(0xff7456be), grouped = true) { confirmMerge = true }
            }
        }
        item { Section("About") }
        item {
            Text(stringResource(R.string.app_name) + "  " + BuildConfig.VERSION_NAME + """
Modified Android edition · BDroid X by Ark Repoleved
BD2ModManager by bruhnn · Created by @bruhnn
PC interface and catalog adapted from v4.5.2.
GPL v3 · Original BDroid X code under MIT.""",
                modifier = Modifier.padding(horizontal = 9.dp), color = Ash, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirmMerge && merge) Confirm("Merge Spine in place?",
        "This rewrites atlas and texture files in “" + selected!!.name + "”. Keep a backup of the folder before continuing.",
        "Merge", { confirmMerge = false }) { confirmMerge = false; a.merge() }
}
