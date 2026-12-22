package com.example.bd2modmanager.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.example.bd2modmanager.R
import com.example.bd2modmanager.ui.components.*
import com.example.bd2modmanager.ui.theme.*

internal enum class Page(val title: String, val icon: ImageVector, val filled: ImageVector) {
    MODS("Mods", Icons.Outlined.GridView, Icons.Rounded.GridView),
    CHARACTERS("Characters", Icons.Outlined.PeopleAlt, Icons.Rounded.PeopleAlt),
    PROFILES("Profiles", Icons.Outlined.Layers, Icons.Rounded.Layers),
    TOOLS("Tools", Icons.Outlined.Settings, Icons.Rounded.Settings)
}

@Composable
internal fun BottomTabs(page: Page, set: (Page) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 13.dp)
        .padding(top = 6.dp, bottom = 9.dp), contentAlignment = Alignment.Center) {
        val small = maxWidth < 320.dp
        val fontScale = LocalDensity.current.fontScale
        Row(Modifier.widthIn(max = 490.dp).fillMaxWidth().glass().selectableGroup().padding(5.dp)) {
            Page.values().forEach { p ->
                val active = p == page
                val color by animateColorAsState(if (active) Hot else Color(0xffd7d7df), tween(180), label = "Tab color")
                val bg by animateColorAsState(if (active) Color.White.copy(.105f) else Color.Transparent,
                    tween(180), label = "Tab surface")
                Column(Modifier.weight(if (p == Page.CHARACTERS) 1.28f else 1f)
                    .clip(CircleShape).background(bg).selectable(active, role = Role.Tab) { set(p) }
                    .heightIn(min = 51.dp).padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (active) p.filled else p.icon, null, Modifier.size(23.dp), tint = color)
                    Text(p.title, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontSize = (if (small || fontScale > 1.15f) 10 else 11).sp, lineHeight = 14.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
internal fun SideTabs(page: Page, set: (Page) -> Unit, compact: Boolean, play: () -> Unit) {
    Column(Modifier.width(if (compact) 80.dp else 216.dp).fillMaxHeight().background(Well)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).selectableGroup(),
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (compact) AppIcon(Modifier.padding(vertical = 16.dp).size(42.dp))
            else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 23.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    AppIcon(Modifier.size(44.dp))
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                        Text("BrownDust II", color = Ash, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Page.values().forEach { p ->
                val active = p == page
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(17.dp)).background(if (active) Tile else Color.Transparent)
                    .selectable(active, role = Role.Tab) { set(p) }.heightIn(min = 48.dp)
                    .padding(11.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start) {
                    Icon(if (active) p.filled else p.icon, if (compact) p.title else null, tint = if (active) Hot else Ash)
                    if (!compact) Text(p.title, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                        color = if (active) Hot else Paper, modifier = Modifier.padding(start = 13.dp))
                }
            }
        }
        if (compact) Box(Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp)) {
            RoundAction(Icons.Rounded.PlayArrow, "Launch game", emphasized = true, action = play)
        } else Primary("Launch game", Icons.Rounded.PlayArrow, Modifier.fillMaxWidth().padding(14.dp), action = play)
    }
    VerticalDivider(thickness = .6.dp, color = Edge)
}

@Composable
internal fun Header(page: Page, subtitle: String, compact: Boolean, options: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 19.dp, end = 11.dp,
        top = if (compact) 4.dp else 13.dp, bottom = if (compact) 3.dp else 11.dp)) {
        val narrow = maxWidth < 320.dp
        val scale = LocalDensity.current.fontScale
        val size = if (compact) 23 else if (narrow || scale > 1.15f) 28 else 34
        val stack = scale >= 1.4f && maxWidth < 420.dp
        val title: @Composable () -> Unit = {
            Text(page.title, style = MaterialTheme.typography.headlineLarge,
                fontSize = size.sp, lineHeight = (size+5).sp, maxLines = 1,
                letterSpacing = (-.95).sp, overflow = TextOverflow.Ellipsis)
        }
        if (stack) {
            Column {
                title()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(subtitle, Modifier.weight(1f), color = Ash, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    options()
                }
            }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                title()
                Text(subtitle, fontSize = if (narrow || compact) 12.sp else 13.sp, lineHeight = 17.sp,
                    color = Ash, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            options()
        }
    }
}

@Composable
internal fun ReviewBar(data: StudioData, controls: () -> Unit, review: () -> Unit, clear: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 570.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.glass().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(clear, Modifier.size(46.dp)) {
                    Icon(Icons.Rounded.Close, "Clear selection", Modifier.size(20.dp), tint = Paper)
                }
                VerticalDivider(Modifier.height(20.dp), thickness = .7.dp, color = GlassEdge)
                Row(Modifier.clip(CircleShape).clickable(enabled = !data.busy, role = Role.Button, onClick = controls)
                    .heightIn(min = 47.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(data.quality, color = Paper, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp), tint = Ash)
                }
            }
            Primary("Review (" + data.selected.size + ")", Icons.Outlined.Inventory2, Modifier.weight(1f),
                enabled = !data.busy, action = review)
        }
    }
}
