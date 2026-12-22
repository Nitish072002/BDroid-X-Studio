package com.example.bd2modmanager.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.example.bd2modmanager.ui.theme.*

// Tint and edge highlights are drawn once per surface, without blurring moving artwork.
private val glass = Brush.verticalGradient(listOf(GlassTop, GlassBottom))
private val highlight = Brush.verticalGradient(listOf(GlassEdge, Color.White.copy(.07f), Color.White.copy(.12f)))
private val ruby = Brush.verticalGradient(listOf(Color(0xFFE32952), Color(0xFFBD123A)))

internal fun Modifier.glass(shape: Shape = CircleShape) =
    clip(shape).background(glass).border(0.8.dp, highlight, shape)

@Composable
internal fun RoundAction(icon: ImageVector, description: String, enabled: Boolean = true,
                         emphasized: Boolean = false, action: () -> Unit) {
    IconButton(action, Modifier.size(46.dp), enabled = enabled) {
        val circle = Modifier.size(37.dp)
        Box(if (emphasized && enabled) circle.clip(CircleShape).background(ruby)
            .border(0.8.dp, highlight, CircleShape) else circle.glass(), contentAlignment = Alignment.Center) {
            Icon(icon, description, Modifier.size(if (emphasized) 24.dp else 21.dp),
                tint = if (enabled) Paper else Muted)
        }
    }
}

@Composable
internal fun Segmented(options: List<String>, value: String, enabled: Boolean = true, onPick: (String) -> Unit) {
    val shell = RoundedCornerShape(12.dp)
    val thumb = RoundedCornerShape(9.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 46.dp).selectableGroup(),
        contentAlignment = Alignment.CenterStart) {
        val segment = (maxWidth - 6.dp) / options.size
        val index = options.indexOf(value).coerceAtLeast(0)
        val offset by animateDpAsState(segment * index, tween(180), label = "Segment selection")
        Box(Modifier.matchParentSize().padding(vertical = 4.dp).background(Color(0xff303036), shell)) {
            Box(Modifier.padding(horizontal = 3.dp, vertical = 3.dp).offset(x = offset).width(segment)
                .fillMaxHeight().shadow(3.dp, thumb).background(Color(0xff5d5d65), thumb)
                .border(.5.dp, Color.White.copy(.15f), thumb))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 3.dp)) {
            options.forEach { option ->
                val selected = option == value
                Box(Modifier.weight(1f).heightIn(min = 46.dp).clip(shell)
                    .selectable(selected, enabled = enabled, role = Role.RadioButton) { onPick(option) }
                    .padding(horizontal = 2.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(option, color = if (enabled) Paper else Ash, fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        lineHeight = 16.sp, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun SettingSwitch(value: Boolean, enabled: Boolean, label: String, set: (Boolean) -> Unit) {
    val bg by animateColorAsState(if (value) Color(0xff30c65d) else Color(0xff44444b), tween(160), label = "Switch color")
    val left by animateDpAsState(if (value) 22.dp else 2.dp, tween(160), label = "Switch position")
    Box(Modifier.height(48.dp).width(52.dp).semantics { contentDescription = label }
        .toggleable(value, enabled, role = Role.Switch, onValueChange = set), contentAlignment = Alignment.Center) {
        Box(Modifier.size(51.dp, 31.dp).background(bg.copy(alpha = if (enabled) 1f else .45f), CircleShape),
            contentAlignment = Alignment.CenterStart) {
            Box(Modifier.offset(x = left).size(27.dp).shadow(2.dp, CircleShape)
                .background(if (enabled) Color.White else Ash, CircleShape))
        }
    }
}

@Composable
internal fun SelectionCircle(selected: Boolean, label: String, enabled: Boolean, toggle: () -> Unit) {
    val bg by animateColorAsState(if (selected) Accent else Color.Transparent, tween(150), label = "Mod selection")
    Box(Modifier.size(44.dp, 48.dp).semantics { contentDescription = label }
        .toggleable(selected, enabled, role = Role.Checkbox) { toggle() }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(23.dp).background(bg, CircleShape)
            .border(1.5.dp, if (selected) Color.Transparent else if (enabled) Color(0xff757580) else Edge, CircleShape),
            contentAlignment = Alignment.Center) {
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = Ink)
        }
    }
}

@Composable
internal fun GroupedPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Panel), content = content)
}

@Composable
internal fun InsetDivider(inset: Dp = 56.dp) {
    HorizontalDivider(Modifier.padding(start = inset), thickness = .5.dp, color = Edge)
}

@Composable
fun Primary(text: String, icon: ImageVector, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    Button(action, modifier.heightIn(min = 48.dp).clip(CircleShape)
        .then(if (enabled) Modifier.background(ruby) else Modifier.background(Tile))
        .border(.7.dp, highlight, CircleShape), enabled = enabled, shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White,
            disabledContainerColor = Color.Transparent, disabledContentColor = Muted),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Icon(icon, null, Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp,
            letterSpacing = (-.22).sp, textAlign = TextAlign.Center)
    }
}
