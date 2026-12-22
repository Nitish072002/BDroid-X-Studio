package com.example.bd2modmanager.ui.dialogs

import com.example.bd2modmanager.R
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.bd2modmanager.service.*
import com.example.bd2modmanager.ui.theme.*

@Composable
internal fun SelectionRestoreDialog(
    state: SelectionRestoreState, connected: Boolean, stopping: Boolean,
    onConnect: () -> Unit, onRestore: () -> Unit, onStop: () -> Unit, onDismiss: () -> Unit
) {
    if (state is SelectionRestoreState.Idle) return
    val running = state is SelectionRestoreState.Active
    val done = state as? SelectionRestoreState.Done
    val complete = done?.complete == true && done.counts.missing == 0
    val accent = when {
        complete -> Moss
        done?.issue != null -> Rose
        else -> Hot
    }
    val title = when {
        running -> if (stopping) "Stopping safely" else "Restoring originals"
        done == null -> "Restore selected?"
        done.stopped -> "Restore stopped"
        complete -> "Originals verified"
        else -> "Restore summary"
    }
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        icon = {
            Icon(when {
                complete -> Icons.Outlined.CheckCircle
                done != null -> Icons.Outlined.Info
                else -> Icons.Outlined.Restore
            }, null, tint = accent)
        },
        title = { Text(title) },
        text = {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxWidth().verticalScroll(scroll),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (state) {
                    is SelectionRestoreState.Confirm -> RestoreScope(state.plan, connected)
                    is SelectionRestoreState.Active -> RestoreProgress(state, stopping)
                    is SelectionRestoreState.Done -> RestoreSummary(state)
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when {
                running -> OutlinedButton(onClick = onStop, enabled = !stopping) {
                    Text(if (stopping) "Stopping…" else "Stop safely")
                }
                done != null -> Button(onClick = onDismiss) { Text("Done") }
                !connected -> Button(onClick = onConnect) { Text("Check Shizuku access") }
                else -> Button(onClick = onRestore) { Text("Restore originals") }
            }
        },
        dismissButton = {
            if (state is SelectionRestoreState.Confirm) TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun RestoreScope(plan: RestoreSelection, connected: Boolean) {
    Column(Modifier.fillMaxWidth().background(Tile, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CountRow("Selected mods", plan.modCount)
        CountRow("Game files", plan.groups.size)
        HorizontalDivider(color = Edge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Texture quality", color = Ash)
            Text(plan.quality, color = Hot, fontWeight = FontWeight.Bold)
        }
    }
    Text("This disables mods by restoring each shared game file once. Your mod files and profiles stay saved.")
    if (plan.otherMods.isNotEmpty()) {
        val n = plan.otherMods.size
        Text(if (n == 1) "One unselected mod shares a file and may also be disabled."
            else "$n unselected mods share these files and may also be disabled.",
            color = Hot, fontWeight = FontWeight.SemiBold)
        Text(plan.otherMods.take(3).joinToString("\n") + if (n > 3) "\n+ ${n - 3} more" else "",
            maxLines = 5, overflow = TextOverflow.Ellipsis, color = Ash, style = MaterialTheme.typography.bodySmall)
    }
    Text(if (connected) "Close BrownDust II and keep this app open. Some originals may need to download."
        else "Open Shizuku and authorize " + LocalContext.current.getString(R.string.app_name) + ". You’ll confirm again before restoring.",
        style = MaterialTheme.typography.bodySmall, color = Ash)
}

@Composable
private fun CountRow(label: String, count: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(1f), color = Ash)
        Text(count.toString(), fontWeight = FontWeight.SemiBold, color = Paper)
    }
}

@Composable
private fun RestoreProgress(state: SelectionRestoreState.Active, stopping: Boolean) {
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    val total = state.plan.groups.size
    val completed = state.counts.processed
    Text("$completed of $total files checked", fontWeight = FontWeight.SemiBold, color = Paper)
    LinearProgressIndicator(progress = { completed.toFloat() / total }, modifier = Modifier.fillMaxWidth())
    if (state.current.isNotBlank()) Text(state.current, color = Paper, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(if (stopping) "Finishing the current operation. Keep this app open."
        else state.phase, style = MaterialTheme.typography.bodySmall, color = Ash)
    Text(state.counts.summary(), style = MaterialTheme.typography.bodySmall, color = Hot)
}

@Composable
private fun RestoreSummary(state: SelectionRestoreState.Done) {
    val totals = state.counts
    Column(Modifier.fillMaxWidth().background(Tile, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CountRow("Restored", totals.restored)
        CountRow("Already original", totals.original)
        if (totals.missing > 0) CountRow("Not cached", totals.missing)
        if (totals.failures.isNotEmpty()) CountRow("Failed to prepare", totals.failures.size)
        if (state.remaining > 0) CountRow("Unverified", state.remaining)
    }
    if (state.issue != null) SelectionContainer {
        Text(state.issue, color = Rose, style = MaterialTheme.typography.bodySmall)
    }
    if (totals.missing > 0) {
        Text("Files missing from the game cache were skipped. Check texture quality if this was unexpected.",
            color = Ash, style = MaterialTheme.typography.bodySmall)
    }
    if (totals.failures.isNotEmpty()) SelectionContainer {
        val reasons = totals.failures.distinctBy { it.substringAfterLast(" · ") }
        Text(reasons.take(4).joinToString("\n"), color = Rose, style = MaterialTheme.typography.bodySmall)
    }
    if (state.issue != null || totals.failures.isNotEmpty()) {
        val clipboard = LocalClipboardManager.current
        val context = LocalContext.current
        OutlinedButton(onClick = {
            val report = buildString {
                append(context.getString(R.string.app_name) + " " + com.example.bd2modmanager.BuildConfig.VERSION_NAME +
                    " · Android " + android.os.Build.VERSION.RELEASE + " · " + state.plan.quality)
                append("\nRestore selected · " + totals.summary() + " · " + state.remaining + " unverified")
                state.issue?.let { append("\n" + it) }
                for (item in totals.failures.take(8)) append("\n" + item.take(300))
            }
            clipboard.setText(AnnotatedString(report))
            android.widget.Toast.makeText(context, "Restore details copied", android.widget.Toast.LENGTH_SHORT).show()
        }, modifier = Modifier.fillMaxWidth()) { Text("Copy restore details") }
    }
    Text(if (totals.verified.size == state.plan.modCount)
        "The selected game files match the originals. Your mods are still in the library."
        else "Only verified mods were deselected. The rest stay selected for review.")
}
