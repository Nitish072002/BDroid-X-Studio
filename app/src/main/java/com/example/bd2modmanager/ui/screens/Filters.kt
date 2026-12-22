package com.example.bd2modmanager.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.bd2modmanager.data.model.Kind
import com.example.bd2modmanager.ui.components.*
import com.example.bd2modmanager.ui.theme.*
import java.io.Serializable

internal data class Filters(
    val kind: String = "All", val status: String = "All", val sort: String = "Name",
    val gender: String = "All", val collab: Boolean = false, val element: String = "All"
) : Serializable

internal val defaultGallery = Filters(sort = "Most mods")
private val types = listOf("All") + Kind.values().map { it.label }
private val ownership = listOf("All", "With mods", "No mods")

@Composable
internal fun QuickFilters(chars: Boolean, filters: Filters, set: (Filters) -> Unit, arrivals: Int = 0) {
    if (chars) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 7.dp)) {
            Segmented(ownership, filters.status) { set(filters.copy(status = it)) }
        }
        return
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (arrivals > 0 || filters.status == "New") {
            val active = filters.status == "New"
            Pill("New · $arrivals", active, { set(filters.copy(status = if (active) "All" else "New", kind = "All")) })
        }
        types.forEach { s ->
            val active = filters.kind == s && filters.status != "New"
            Pill(s, active, { set(filters.copy(kind = if (active) "All" else s,
                status = if (filters.status == "New") "All" else filters.status)) },
                Kind.values().find { it.label == s }?.symbol)
        }
    }
}

@Composable
internal fun FilterPanel(chars: Boolean, initial: Filters, apply: (Filters) -> Unit) {
    var f by remember(initial) { mutableStateOf(initial) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Filters & sorting", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton({ f = if (chars) defaultGallery else Filters() }) { Text("Reset") }
        }
        val options = if (chars) listOf("Most mods","Name","Newest","Oldest")
                      else listOf("Name","Character","Author","Target","Modified")
        ChoiceGroup("Sort by", options, f.sort) { f = f.copy(sort = it) }
        ChoiceGroup("Status", if (chars) ownership else listOf("All","New","Installed","Selected","Unselected","Ready","Needs review"),
            f.status) { f = f.copy(status = it) }
        ChoiceGroup("Mod type", types, f.kind) { f = f.copy(kind = it) }
        if (chars) {
            ChoiceGroup("Element", listOf("All","Fire","Water","Wind","Light","Dark"), f.element) { f = f.copy(element = it) }
            ChoiceGroup("Character", listOf("All","Female","Male"), f.gender) { f = f.copy(gender = it) }
            Row(Modifier.fillMaxWidth().clickable { f = f.copy(collab = !f.collab) },
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(f.collab, { f = f.copy(collab = it) })
                Text("Collaborations only")
            }
        } else {
            Text("Search supports author:, character:, costume:, type: and mod: followed by a word.",
                style = MaterialTheme.typography.bodySmall, color = Ash, modifier = Modifier.padding(top = 10.dp))
        }
        Primary("Apply filters", Icons.Outlined.Check, Modifier.fillMaxWidth().padding(vertical = 18.dp)) { apply(f) }
    }
}

@Composable
internal fun CharacterSidebar(f: Filters, set: (Filters) -> Unit) {
    VerticalDivider(color = Edge)
    Column(Modifier.width(245.dp).fillMaxHeight().background(Panel).verticalScroll(rememberScrollState())
        .padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Filters", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton({ set(defaultGallery) }) { Text("Reset") }
        }
        SidebarChoice("Sort by", listOf("Most mods","Name","Newest","Oldest"), f.sort) { set(f.copy(sort = it)) }
        SidebarChoice("Mod status", ownership, f.status) { set(f.copy(status = it)) }
        SidebarChoice("Mod type", types, f.kind) { set(f.copy(kind = it)) }
        SidebarChoice("Element", listOf("All","Fire","Water","Wind","Light","Dark"), f.element) { set(f.copy(element = it)) }
        SidebarChoice("Character", listOf("All","Female","Male"), f.gender) { set(f.copy(gender = it)) }
        Row(Modifier.fillMaxWidth().clickable { set(f.copy(collab = !f.collab)) }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(f.collab, null)
            Text("Collaborations only", modifier = Modifier.padding(10.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SidebarChoice(label: String, choices: List<String>, value: String, onPick: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Text(label, style = MaterialTheme.typography.labelLarge, color = Ash, modifier = Modifier.padding(top = 10.dp))
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth().heightIn(min = 44.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = Well, contentColor = Paper),
            border = BorderStroke(1.dp, Edge)) {
            Text(value, modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.UnfoldMore, null, Modifier.size(18.dp), tint = Ash)
        }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { option ->
                DropdownMenuItem({ Text(option, color = if (option == value) Hot else Paper) },
                    onClick = { expanded = false; onPick(option) })
            }
        }
    }
}
