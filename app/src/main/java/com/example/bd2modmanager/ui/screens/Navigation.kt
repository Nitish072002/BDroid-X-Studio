package com.example.bd2modmanager.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.bd2modmanager.ui.components.*
import com.example.bd2modmanager.ui.theme.*

internal enum class Page(val title: String, val icon: ImageVector) {
    MODS("Mods", Icons.Outlined.Widgets), CHARACTERS("Characters", Icons.Outlined.PeopleAlt),
    PROFILES("Profiles", Icons.Outlined.Layers), TOOLS("Tools", Icons.Outlined.Tune)
}

@Composable
internal fun BottomTabs(page: Page, set: (Page) -> Unit) {
    HorizontalDivider(color = Edge)
    Row(Modifier.fillMaxWidth().background(Panel).navigationBarsPadding()) {
        Page.values().forEach { p ->
            val active = p == page
            Column(Modifier.weight(if (p == Page.CHARACTERS) 1.2f else 1f)
                .semantics { selected = active }.clickable(role = Role.Tab) { set(p) }
                .padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(55.dp, 30.dp).background(if (active) Tint else Color.Transparent, CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(p.icon, null, Modifier.size(22.dp), tint = if (active) Hot else Ash)
                }
                Text(p.title, color = if (active) Hot else Ash, fontSize = 12.sp, maxLines = 1,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

@Composable
internal fun SideTabs(page: Page, set: (Page) -> Unit, compact: Boolean, play: () -> Unit) {
    Column(Modifier.width(if (compact) 86.dp else 210.dp).fillMaxHeight().background(Panel)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (!compact) Banner(Modifier.fillMaxWidth().height(145.dp))
            else Crest(Modifier.padding(vertical = 13.dp))
            Page.values().forEach { p ->
                val active = p == page
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)
                    .clip(CircleShape).background(if (active) Copper else Color.Transparent)
                    .semantics { selected = active }.clickable(role = Role.Tab) { set(p) }
                    .padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start) {
                    Icon(p.icon, if (compact) p.title else null, tint = if (active) Ink else Ash)
                    if (!compact) Text(p.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = if (active) Well else Paper, modifier = Modifier.padding(start = 13.dp))
                }
            }
            if (!compact) Text("PC design by @bruhnn", fontSize = 11.sp, color = Ash, modifier = Modifier.padding(16.dp))
        }
        if (compact) FilledIconButton(play, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp)) {
            Icon(Icons.Outlined.PlayArrow, "Launch game")
        } else Primary("Launch game", Icons.Outlined.PlayArrow, Modifier.fillMaxWidth().padding(12.dp), action = play)
    }
    VerticalDivider(color = Edge)
}

@Composable
internal fun Header(page: Page, subtitle: String, wide: Boolean, options: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        .heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!wide) {
            Crest()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(page.title, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.55).sp)
            Text(subtitle, fontSize = 12.sp, lineHeight = 17.sp, color = Ash, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        options()
    }
}

@Composable
internal fun ReviewBar(data: StudioData, controls: () -> Unit, review: () -> Unit, clear: () -> Unit) {
    HorizontalDivider(color = Edge)
    Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(clear) { Icon(Icons.Outlined.Close, "Clear selection", tint = Ash) }
        TextButton(controls, enabled = !data.busy) {
            Text(data.quality, fontWeight = FontWeight.Bold)
            Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
        }
        Primary("Review (" + data.selected.size + ")", Icons.Outlined.Inventory2, Modifier.weight(1f),
            enabled = !data.busy, action = review)
    }
}
