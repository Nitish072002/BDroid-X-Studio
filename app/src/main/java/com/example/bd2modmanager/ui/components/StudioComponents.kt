@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.bd2modmanager.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val pictures = object : LruCache<String, ImageBitmap>(20 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = maxOf(1, value.width * value.height / 256)
}

@Composable
fun Art(path: String, modifier: Modifier, crop: Boolean = false, label: String? = null) {
    val assets = LocalContext.current.assets
    val image by produceState<ImageBitmap?>(pictures.get(path), path) {
        value = pictures.get(path)
        if (value == null) value = withContext(Dispatchers.IO) {
            runCatching {
                assets.open("studio/" + path).use { BitmapFactory.decodeStream(it) }
                    ?.asImageBitmap()?.also { pictures.put(path, it) }
            }.getOrNull()
        }
    }
    val frame = image
    if (frame != null) Image(frame, label, modifier, contentScale = if (crop) ContentScale.Crop else ContentScale.Fit)
    else Box(modifier)
}

@Composable
fun Crest(modifier: Modifier = Modifier) {
    Canvas(modifier.size(26.dp)) {
        val k = size.minDimension / 4
        listOf(2f to .82f, .82f to 2f, 2f to 3.18f, 3.18f to 2f).forEachIndexed { i, (x, y) ->
            val path = Path().apply {
                moveTo(x*k, (y-.78f)*k)
                lineTo((x+.78f)*k, y*k)
                lineTo(x*k, (y+.78f)*k)
                lineTo((x-.78f)*k, y*k)
                close()
            }
            drawPath(path, if (i == 3) Color(0xffffe5cf) else Copper)
        }
    }
}

@Composable
fun Banner(modifier: Modifier) {
    Box(modifier.background(Panel), contentAlignment = Alignment.Center) {
        Art("banner.webp", Modifier.matchParentSize(), crop = true)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = .25f), Color.Black.copy(alpha = .46f), Panel))))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("BROWNDUST II", fontFamily = FontFamily.Serif, fontSize = 18.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Color.White)
            Text("BDroid X Studio", fontSize = 12.sp, color = Paper, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun SearchLine(value: String, hint: String, filtered: Boolean, change: (String) -> Unit, filters: () -> Unit) {
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.weight(1f).heightIn(min = 48.dp).background(Well, RoundedCornerShape(13.dp))
            .border(1.dp, Edge, RoundedCornerShape(13.dp)).padding(start = 13.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null, Modifier.size(21.dp), tint = Ash)
            BasicTextField(value, change, singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = Paper), cursorBrush = SolidColor(Copper),
                modifier = Modifier.weight(1f).padding(start = 9.dp, end = 4.dp).heightIn(min = 46.dp)
                    .semantics { contentDescription = hint },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) Text(hint, color = Ash, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        field()
                    }
                })
            if (value.isNotEmpty()) IconButton({ change("") }) {
                Icon(Icons.Outlined.Close, "Clear search", Modifier.size(19.dp))
            }
        }
        IconButton({ focus.clearFocus(); filters() }, Modifier.size(48.dp).background(
            if (filtered) Tint else Tile, RoundedCornerShape(13.dp)).border(1.dp, if (filtered) Copper else Edge, RoundedCornerShape(13.dp))) {
            Icon(Icons.Outlined.Tune, "Filters and sorting", tint = if (filtered) Hot else Paper)
        }
    }
}

@Composable
fun Pill(title: String, active: Boolean, choose: () -> Unit, icon: ImageVector? = null) {
    val bg by animateColorAsState(if (active) Copper else Tile, label = "filter")
    Row(Modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(22.dp))
        .semantics { selected = active }.clickable(role = Role.Button, onClick = choose)
        .padding(vertical = 6.dp).background(bg, CircleShape)
        .border(1.dp, if (active) Copper else Edge, CircleShape)
        .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(15.dp), tint = if (active) Ink else Ash)
        Text(title, color = if (active) Well else Paper, fontSize = 13.sp, lineHeight = 18.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun ChoiceGroup(label: String, choices: List<String>, value: String, change: (String) -> Unit) {
    Text(label, color = Ash, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        choices.forEach { option -> Pill(option, option == value, { change(option) }) }
    }
}

@Composable
fun Primary(text: String, icon: ImageVector, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    Button(action, modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
        Icon(icon, null, Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
fun Empty(title: String, message: String, icon: ImageVector, label: String? = null, action: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = Copper, modifier = Modifier.size(38.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = Ash)
        if (label != null) Primary(label, Icons.Outlined.ArrowForward, action = action)
    }
}

@Composable
fun OptionRow(name: String, caption: String, icon: ImageVector, enabled: Boolean = true, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 66.dp).clip(RoundedCornerShape(14.dp))
        .background(Tile).clickable(enabled = enabled, onClick = action).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, tint = if (enabled) Copper else Ash)
        Column(Modifier.weight(1f)) {
            Text(name, color = if (enabled) Paper else Ash, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (caption.isNotBlank()) Text(caption, color = Ash, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (enabled) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(19.dp), tint = Ash)
    }
}

val Kind.symbol: ImageVector get() = when (this) {
    Kind.CUT -> Icons.Outlined.Movie
    Kind.STAND -> Icons.Outlined.Person
    Kind.SCENE -> Icons.Outlined.Image
    Kind.DATE -> Icons.Outlined.FavoriteBorder
    Kind.NPC -> Icons.Outlined.Groups
    Kind.GAME -> Icons.Outlined.SportsEsports
    Kind.OTHER -> Icons.Outlined.Category
}
val Kind.tone: Color get() = when (this) {
    Kind.CUT -> Color(0xffd2aae8)
    Kind.STAND -> Color(0xffedbb83)
    Kind.SCENE -> Color(0xff93cede)
    Kind.DATE -> Color(0xfff1a2b5)
    Kind.NPC -> Moss
    Kind.GAME -> Color(0xffadcaff)
    Kind.OTHER -> Ash
}

@Composable
fun Avatar(outfit: Outfit?, size: Dp = 42.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(Well), contentAlignment = Alignment.Center) {
        if (outfit != null) Art("heads/" + outfit.id + ".png", Modifier.fillMaxSize())
        else Icon(Icons.Outlined.Inventory2, null, tint = Ash)
    }
}

@Composable
fun ModLine(e: Entry, checked: Boolean, toggle: () -> Unit, details: () -> Unit, preview: () -> Unit) {
    val valid = e.mod.ready
    val bg by animateColorAsState(if (checked) Color(0xff302720) else Panel, label = "selection")
    Row(Modifier.fillMaxWidth().background(bg)
        .semantics { if (valid) selected = checked }
        .combinedClickable(onClick = if (valid) toggle else details, onLongClick = preview, onLongClickLabel = "Preview")
        .padding(start = 12.dp, end = 3.dp).heightIn(min = 86.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Avatar(e.outfit, 45.dp)
            if (checked) Icon(Icons.Outlined.CheckCircle, null,
                Modifier.size(19.dp).background(Well, CircleShape), tint = Copper)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f).padding(vertical = 11.dp)) {
            Text(e.mod.name, color = Paper, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ash, fontSize = 13.sp, lineHeight = 19.sp)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                val tone = if (valid) e.kind.tone else Rose
                Icon(if (valid) e.kind.symbol else Icons.Outlined.ErrorOutline, null, Modifier.size(14.dp), tint = tone)
                Spacer(Modifier.width(4.dp))
                Text(if (valid) e.kind.label else "Needs review", fontSize = 12.sp, color = tone, fontWeight = FontWeight.Medium)
                if (e.author.isNotEmpty()) Text("  ·  " + e.author, fontSize = 12.sp, color = Ash, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Checkbox(checked, { toggle() }, enabled = valid, modifier = Modifier.semantics { contentDescription = "Select " + e.mod.name })
        IconButton(details, Modifier.width(36.dp)) {
            Icon(Icons.Outlined.MoreVert, "Details for " + e.mod.name, tint = Ash, modifier = Modifier.size(21.dp))
        }
    }
}
