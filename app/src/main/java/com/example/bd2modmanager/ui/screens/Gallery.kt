package com.example.bd2modmanager.ui.screens

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.components.*
import com.example.bd2modmanager.ui.theme.*

internal fun Outfit.glow() = when (element) {
    "dark" -> Color(0xff9273d9)
    "water" -> Color(0xff60afde)
    "fire" -> Color(0xffed825b)
    "light" -> Color(0xffeab86e)
    else -> Color(0xff6cce9a)
}

@Composable
internal fun Gallery(rows: List<Rack>, list: Boolean, selected: Set<Uri>, state: LazyGridState,
                     open: (Rack) -> Unit) {
    LazyVerticalGrid(
        columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(140.dp),
        state = state, contentPadding = PaddingValues(14.dp, 5.dp, 14.dp, 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().testTag("gallery")
    ) {
        items(rows, key = { it.outfit.id }, contentType = { list }) { row ->
            val checked = row.items.count { it.uri in selected }
            val o = row.outfit
            val shape = RoundedCornerShape(16.dp)
            Surface(modifier = Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button) { open(row) },
                shape = shape, color = Tile, border = BorderStroke(1.dp, if (checked > 0) Copper else Edge.copy(alpha = .65f))) {
                if (list) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(o, 51.dp)
                        Column(Modifier.weight(1f)) { Labels(o) }
                        if (row.items.isNotEmpty()) BadgeCount(row.items.size)
                        Icon(Icons.Outlined.ChevronRight, null, tint = Ash, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Column {
                        Box(Modifier.fillMaxWidth().aspectRatio(.91f).background(
                            Brush.radialGradient(listOf(o.glow().copy(alpha = .2f), Color.Transparent)))) {
                            Art("portraits/" + o.id + ".webp", Modifier.fillMaxSize().padding(6.dp, 9.dp, 6.dp, 0.dp))
                            if (row.items.isNotEmpty()) Box(Modifier.align(Alignment.TopStart).padding(8.dp)) {
                                BadgeCount(row.items.size)
                            }
                            if (checked != 0) Icon(Icons.Outlined.CheckCircle,
                                "$checked selected", Modifier.align(Alignment.TopEnd).padding(8.dp)
                                    .size(21.dp).background(Well, CircleShape), tint = Hot)
                        }
                        Column(Modifier.padding(horizontal = 11.dp, vertical = 9.dp)) {
                            Labels(o)
                            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Edge)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Flag(Kind.CUT, row)
                                Flag(Kind.STAND, row)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Labels(o: Outfit) {
    Text(o.name, color = Paper, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(o.costume, color = Ash, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun BadgeCount(count: Int) {
    Text(if (count == 1) "1 mod" else "$count mods",
        fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xffffd5bb),
        modifier = Modifier.background(Color(0xf05d3a27), CircleShape).border(1.dp, Copper.copy(.36f), CircleShape)
            .padding(horizontal = 9.dp, vertical = 4.dp))
}

@Composable
private fun RowScope.Flag(kind: Kind, row: Rack) {
    val present = row.items.any { it.kind == kind }
    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(if (present) Icons.Outlined.Check else Icons.Outlined.Remove,
            if (present) "Mod found" else "No mod", Modifier.size(14.dp), tint = if (present) Moss else Ash.copy(.65f))
        Text(kind.label, color = if (present) Paper else Ash, fontSize = 11.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun OutfitHeader(rack: Rack) {
    val o = rack.outfit
    Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(o.glow().copy(.16f), Tile)),
        RoundedCornerShape(16.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Art("portraits/" + o.id + ".webp", Modifier.width(105.dp).height(140.dp))
        Column(Modifier.weight(1f).padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(o.name, color = Paper, fontWeight = FontWeight.Bold, fontSize = 21.sp)
            Text(o.costume, fontSize = 15.sp)
            Text(o.element.replaceFirstChar { it.uppercase() } + (if (o.collab) " · Collab" else "") +
                "  ·  " + o.id, color = o.glow(), fontSize = 13.sp)
            Text(o.date, color = Ash, fontSize = 12.sp)
        }
    }
}
