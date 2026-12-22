@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.example.bd2modmanager.ui.components

import android.graphics.BitmapFactory
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.rounded.*
import com.example.bd2modmanager.R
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
    Image(painterResource(R.drawable.royal_crown), null, modifier.size(28.dp))
}

@Composable
fun AppIcon(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24)
    Box(modifier.aspectRatio(1f).clip(shape).background(
        Brush.linearGradient(listOf(Color(0xffea345b), Color(0xff941239), Color(0xff260719))))
        .border(.8.dp, Color.White.copy(.32f), shape), contentAlignment = Alignment.Center) {
        Crest(Modifier.fillMaxSize(.71f))
    }
}

internal fun Outfit.glow() = when (element) {
    "dark" -> Color(0xff9273d9)
    "water" -> Color(0xff60afde)
    "fire" -> Color(0xffed825b)
    "light" -> Color(0xffeab86e)
    else -> Color(0xff6cce9a)
}

@Composable
fun SearchLine(value: String, hint: String, filtered: Boolean, change: (String) -> Unit, filters: () -> Unit) {
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 46.dp)
        .clip(shape).background(Color(0xff222227)).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Search, null, Modifier.size(22.dp), tint = Ash)
        BasicTextField(value, change, singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Paper), cursorBrush = SolidColor(Accent),
            modifier = Modifier.weight(1f).padding(start = 6.dp, end = 4.dp).heightIn(min = 46.dp)
                .semantics { contentDescription = hint },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = Ash, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            })
        if (value.isNotEmpty()) IconButton({ change("") }, Modifier.size(44.dp)) {
            Icon(Icons.Rounded.Cancel, "Clear search", Modifier.size(19.dp), tint = Ash)
        }
        VerticalDivider(Modifier.height(21.dp), thickness = .7.dp, color = Color(0xff49494f))
        IconButton({ focus.clearFocus(); filters() }, Modifier.size(46.dp)) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(Icons.Rounded.Tune, "Filters and sorting", Modifier.size(22.dp),
                    tint = if (filtered) Accent else Paper)
                if (filtered) Box(Modifier.size(7.dp).background(Accent, CircleShape))
            }
        }
    }
}

@Composable
fun Pill(title: String, active: Boolean, choose: () -> Unit, icon: ImageVector? = null) {
    val bg by animateColorAsState(if (active) Paper else Panel, label = "Filter")
    Row(Modifier.heightIn(min = 44.dp).clip(CircleShape).semantics { selected = active }
        .clickable(role = Role.Button, onClick = choose)
        .padding(vertical = 5.dp).background(bg, CircleShape)
        .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = if (active) Ink else Ash)
        Text(title, color = if (active) Ink else Paper, fontSize = 14.sp, lineHeight = 19.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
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
fun Empty(title: String, message: String, icon: ImageVector, label: String? = null, action: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(38.dp))
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = Ash)
        if (label != null) Primary(label, Icons.Rounded.ChevronRight, action = action)
    }
}

@Composable
fun OptionRow(name: String, caption: String, icon: ImageVector, enabled: Boolean = true,
              tone: Color = Color(0xffe13458), grouped: Boolean = false, action: () -> Unit) {
    val shape = if (grouped) RectangleShape else RoundedCornerShape(17.dp)
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(shape).background(Panel)
        .clickable(enabled = enabled, onClick = action).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(31.dp).background(if (enabled) tone else tone.copy(.55f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(21.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(name, color = if (enabled) Paper else Ash, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            if (caption.isNotBlank()) Text(caption, color = Ash, fontSize = 13.sp, lineHeight = 17.sp)
        }
        if (enabled) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = Muted)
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
    val shape = RoundedCornerShape(28)
    val tone = if (outfit == null) Edge else outfit.glow()
    Box(Modifier.size(size).clip(shape).background(Brush.linearGradient(listOf(tone.copy(.32f), Well)))
        .border(.6.dp, Color.White.copy(.10f), shape), contentAlignment = Alignment.Center) {
        if (outfit != null) Art("heads/" + outfit.id + ".png", Modifier.fillMaxSize().padding(1.dp))
        else Icon(Icons.Outlined.Inventory2, null, tint = Ash)
    }
}

@Composable
internal fun NewBadge() {
    Text("NEW", color = Color(0xff9acbff), fontSize = 10.sp, lineHeight = 14.sp, letterSpacing = .3.sp,
        fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.padding(end = 5.dp).clip(RoundedCornerShape(5.dp))
            .background(Color(0xff16385c)).padding(horizontal = 5.dp, vertical = 2.dp))
}

@Composable
fun ModLine(e: Entry, checked: Boolean, installed: Boolean, fresh: Boolean, toggle: () -> Unit, details: () -> Unit, preview: () -> Unit) {
    val valid = e.mod.ready
    val bg by animateColorAsState(if (checked) Picked else Panel, label = "selection")
    Row(Modifier.fillMaxWidth().background(bg)
        .semantics { if (valid) selected = checked }
        .combinedClickable(onClick = if (valid) toggle else details, onLongClick = preview, onLongClickLabel = "Preview")
        .padding(start = 12.dp, end = 1.dp).heightIn(min = 80.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Avatar(e.outfit, 47.dp)
            if (installed && valid) Icon(Icons.Rounded.CheckCircle, "Installed " + e.mod.name,
                Modifier.size(19.dp).background(Well, CircleShape), tint = Moss)
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth()) {
                if (fresh) NewBadge()
                Text(e.mod.name, color = Paper, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = (-.25).sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Ash, fontSize = 13.sp, lineHeight = 19.sp)
            Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                val tone = if (valid) e.kind.tone else Rose
                Icon(if (valid) e.kind.symbol else Icons.Outlined.ErrorOutline, null, Modifier.size(14.dp), tint = tone)
                Spacer(Modifier.width(4.dp))
                Text(if (valid) e.kind.label else "Needs review", fontSize = 12.sp, color = tone, fontWeight = FontWeight.Medium)
                if (e.author.isNotEmpty()) Text("  ·  " + e.author, fontSize = 12.sp, color = Ash, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SelectionCircle(checked, "Select " + e.mod.name, valid, toggle)
        IconButton(details, Modifier.width(44.dp)) {
            Icon(Icons.Rounded.MoreHoriz, "Details for " + e.mod.name, tint = Ash, modifier = Modifier.size(21.dp))
        }
    }
}
