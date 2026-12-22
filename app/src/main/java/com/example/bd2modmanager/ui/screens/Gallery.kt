package com.example.bd2modmanager.ui.screens

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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

@Composable
internal fun Gallery(rows: List<Rack>, list: Boolean, selected: Set<Uri>, installed: Set<Uri>, state: LazyGridState,
                     open: (Rack) -> Unit) {
    LazyVerticalGrid(
        columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(136.dp),
        state = state, contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize().testTag("gallery")
    ) {
        items(rows, key = { it.outfit.id }, contentType = { list }) { row ->
            val checked = row.items.count { it.uri in selected }
            val o = row.outfit
            val shape = RoundedCornerShape(21.dp)
            Surface(modifier = Modifier.fillMaxWidth().clip(shape).clickable(role = Role.Button) { open(row) },
                shape = shape, color = Panel, border = BorderStroke(if (checked > 0) 1.4.dp else .7.dp,
                    if (checked > 0) Accent else Color.White.copy(.11f))) {
                if (list) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(o, 46.dp)
                        Column(Modifier.weight(1f)) {
                            Labels(o)
                            Spacer(Modifier.height(6.dp))
                            StatusFlags(row, installed)
                        }
                        if (row.items.isNotEmpty()) BadgeCount(row.items.size)

                    }
                } else {
                    Column {
                        Box(Modifier.fillMaxWidth().aspectRatio(.90f).background(
                            Brush.verticalGradient(listOf(o.glow().copy(.32f), o.glow().copy(.10f), Color.Transparent)))) {
                            Box(Modifier.matchParentSize().background(Brush.radialGradient(
                                listOf(o.glow().copy(.22f), Color.Transparent))))
                            Art("portraits/" + o.id + ".webp", Modifier.fillMaxSize().padding(4.dp, 9.dp, 4.dp, 0.dp))
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                0f to Color.Transparent, .82f to Color.Transparent, 1f to Panel)))
                            if (row.items.isNotEmpty()) Box(Modifier.align(Alignment.TopStart).padding(8.dp)) {
                                BadgeCount(row.items.size)
                            }
                            if (checked != 0) Box(Modifier.align(Alignment.TopEnd).padding(8.dp)
                                .size(24.dp).background(Well.copy(.88f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Layers, "$checked selected", Modifier.size(16.dp), tint = Hot)
                            }
                        }
                        Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 12.dp)) {
                            Labels(o)
                            Spacer(Modifier.height(9.dp))
                            StatusFlags(row, installed)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Labels(o: Outfit) {
    Text(o.name, color = Paper, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = (-.35).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(o.costume, color = Ash, fontSize = 13.sp, lineHeight = 19.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun BadgeCount(count: Int) {
    Text(if (count == 1) "1 mod" else "$count mods",
        fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 15.sp, color = Paper,
        modifier = Modifier.background(Color(0xd916161b), CircleShape)
            .border(.6.dp, Color.White.copy(.15f), CircleShape).padding(horizontal = 8.dp, vertical = 4.dp))
}

// Keep complete labels together and wrap the second status on narrow cards or at large font scales.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusFlags(row: Rack, installed: Set<Uri>) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Flag(Kind.CUT, row, installed)
        Flag(Kind.STAND, row, installed)
    }
}

@Composable
private fun Flag(kind: Kind, row: Rack, installed: Set<Uri>) {
    val present = row.items.any { it.kind == kind && it.mod.ready && it.uri in installed }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (present) Icons.Rounded.CheckCircle else Icons.Outlined.Remove,
            kind.label + if (present) " installed" else " not verified", Modifier.size(12.dp), tint = if (present) Moss else Muted)
        Spacer(Modifier.width(2.dp))
        Text(kind.label, color = if (present) Paper else Ash, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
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
