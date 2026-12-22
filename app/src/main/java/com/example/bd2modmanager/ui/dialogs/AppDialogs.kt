package com.example.bd2modmanager.ui.dialogs

import com.example.bd2modmanager.R
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.components.InstallJobRow
import com.example.bd2modmanager.ui.components.SelectionRow
import android.net.Uri
import com.example.bd2modmanager.data.model.MoveState


@Composable
fun UnpackDialog(
    unpackState: UnpackState,
    inputFile: Uri?,
    onSetInputFile: (Uri) -> Unit,
    onInitiateUnpack: () -> Unit,
    onResetState: () -> Unit,
    onDismiss: () -> Unit
) {
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            uri?.let { onSetInputFile(it) }
        }
    )

    AlertDialog(
        onDismissRequest = {
            if (unpackState !is UnpackState.Unpacking) {
                onResetState()
                onDismiss()
            }
        },
        icon = { Icon(Icons.Default.Unarchive, contentDescription = "Unpack Bundle") },
        title = { Text("Unpack Bundle") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                when (val state = unpackState) {
                    is UnpackState.Idle -> {
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            SelectionRow(
                                label = "Input File:",
                                value = inputFile?.lastPathSegment ?: "Not selected",
                                onClick = { filePickerLauncher.launch(arrayOf("*/*")) }
                            )
                            Text("Output will be saved to Download/outputs/", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    is UnpackState.Unpacking -> {
                        Text("Unpacking in progress...", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(16.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(16.dp))
                        Text(state.progressMessage, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                    }
                    is UnpackState.Finished -> {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Success", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("Success!", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(state.message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    }
                    is UnpackState.Failed -> {
                        Icon(Icons.Default.Error, contentDescription = "Failed", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(16.dp))
                        Text("Operation Failed", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Text(state.error, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (unpackState is UnpackState.Idle) {
                Button(
                    onClick = onInitiateUnpack,
                    enabled = inputFile != null
                ) {
                    Text("Unpack")
                }
            }
        },
        dismissButton = {
            if (unpackState !is UnpackState.Unpacking) {
                TextButton(onClick = {
                    onResetState()
                    onDismiss()
                }) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
fun ParallelInstallDialog(
    installJobs: List<InstallJob>,
    finalResult: FinalInstallResult?,
    moveState: MoveState,
    connected: Boolean,
    onConnect: () -> Unit,
    onMoveToGame: () -> Unit,
    onDismiss: () -> Unit,
    onCheckFiles: (() -> Unit)? = null
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = { if (finalResult != null && !moveState.busy) onDismiss() },
        modifier = Modifier
            .fillMaxHeight(0.8f)
            .fillMaxWidth(0.95f),
        title = {
            Text(when {
                finalResult == null -> "Processing mods"
                finalResult.successfulJobs == 0 -> "Repack failed"
                moveState is MoveState.Success -> "Mods copied"
                moveState is MoveState.Failed -> "Copy interrupted"
                moveState is MoveState.Moving -> "Copying mods"
                moveState is MoveState.Checking -> "Checking game files"
                moveState is MoveState.Checked -> if (moveState.matches) "Mods verified" else "Game file check"
                else -> "Mods ready to copy"
            })
        },
        text = {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(1f)) {
                    if (finalResult == null) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(installJobs, key = { it.job.hashedName }) { installJob ->
                                InstallJobRow(installJob)
                            }
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.verticalScroll(rememberScrollState())
                        ) {
                            Text("Summary: ${finalResult.successfulJobs} succeeded, ${finalResult.failedJobs} failed.", style = MaterialTheme.typography.titleMedium)
                            
                            // 顯示總耗時
                            if (finalResult.elapsedTimeMs > 0) {
                                val elapsedSeconds = finalResult.elapsedTimeMs / 1000.0
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = String.format("Total time: %.1f seconds", elapsedSeconds),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            
                            installJobs.forEach { job ->
                                (job.status as? JobStatus.Finished)?.warning?.let { warning ->
                                    Text(warning, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            finalResult.command?.let { command ->
                                TransferPanel(false, finalResult.outputPath, command, moveState, connected, onConnect, onMoveToGame, onCheckFiles)
                            }

                            // 顯示失敗任務的詳細資訊
                            if (finalResult.failedJobDetails.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                Text(
                                    "Failed Groups:",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Spacer(Modifier.height(8.dp))
                                finalResult.failedJobDetails.forEach { failedJob ->
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp)
                                            .background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(8.dp))
                                            .clickable {
                                                clipboardManager.setText(AnnotatedString(failedJob.error))
                                                Toast.makeText(context, "Error log copied!", Toast.LENGTH_SHORT).show()
                                            }
                                            .padding(12.dp)
                                    ) {
                                        Text(
                                            text = "Group: ${failedJob.hashedName.take(16)}...",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        SelectionContainer {
                                            Text(
                                                text = failedJob.error,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier
                                                    .horizontalScroll(rememberScrollState())
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (finalResult != null && !moveState.busy) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(onClick = onDismiss) { Text("OK") }
                    }
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
fun UninstallConfirmationDialog(
    targetHash: String?,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (targetHash == null) return

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, contentDescription = "Warning") },
        title = { Text("Remove mods?") },
        text = {
            Text(
                "To install a mod, tap Cancel and use Review → Repack selected.\n\nPrepare the original to check it or remove all mods in this group.\n\nTarget · ${targetHash}",
                textAlign = TextAlign.Center
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(targetHash) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Prepare original")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun UninstallDialog(
    state: UninstallState,
    moveState: MoveState,
    connected: Boolean,
    onConnect: () -> Unit,
    onMoveToGame: () -> Unit,
    onDismiss: () -> Unit,
    onCheckOriginal: (() -> Unit)? = null
) {
    if (state is UninstallState.Idle) return

    AlertDialog(
        onDismissRequest = {
            if (state !is UninstallState.Downloading && !moveState.busy) {
                onDismiss()
            }
        },
        icon = {
            when (state) {
                is UninstallState.Downloading -> Icon(Icons.Default.Download, contentDescription = "Downloading")
                is UninstallState.Finished -> when (moveState) {
                    is MoveState.Success -> Icon(Icons.Default.CheckCircle, "Copied")
                    is MoveState.Failed -> Icon(Icons.Default.Error, "Copy failed", tint = MaterialTheme.colorScheme.error)
                    else -> Icon(Icons.Default.Restore, "Restore")
                }
                is UninstallState.Failed -> Icon(Icons.Default.Error, contentDescription = "Failed")
                else -> {}
            }
        },
        title = {
            val text = when (state) {
                is UninstallState.Downloading -> "Preparing original"
                is UninstallState.Finished -> when (moveState) {
                    is MoveState.Success -> "Original restored"
                    is MoveState.Failed -> "Restore interrupted"
                    is MoveState.Moving -> "Copying original"
                    is MoveState.Checking -> "Checking original"
                    is MoveState.Checked -> if (moveState.matches) "Original verified" else "File comparison"
                    else -> "Remove group mods?"
                }
                is UninstallState.Failed -> "Restore Failed"
                else -> ""
            }
            Text(text)
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                when (state) {
                    is UninstallState.Downloading -> {
                        Text("Downloading original file for: ${state.hashedName}", textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(state.progressMessage, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                    is UninstallState.Finished -> TransferPanel(
                        true, state.outputPath, state.command, moveState, connected, onConnect, onMoveToGame, onCheckOriginal
                    )
                    is UninstallState.Failed -> Text(state.error, textAlign = TextAlign.Center)
                    else -> {}
                }
            }
        },
        confirmButton = {
            if (state !is UninstallState.Downloading && !moveState.busy) {
                Button(onClick = onDismiss) {
                    Text("OK")
                }
            }
        },
        dismissButton = null
    )
}

@Composable
fun MergeSpineDialog(state: MergeState, onDismiss: () -> Unit) {
    if (state is MergeState.Idle) return

    AlertDialog(
        onDismissRequest = {
            if (state !is MergeState.Merging) {
                onDismiss()
            }
        },
        icon = {
            when (state) {
                is MergeState.Merging -> Icon(Icons.Default.Merge, contentDescription = "Merging")
                is MergeState.Finished -> Icon(Icons.Default.CheckCircle, contentDescription = "Success")
                is MergeState.Failed -> Icon(Icons.Default.Error, contentDescription = "Failed")
                else -> {}
            }
        },
        title = {
            val text = when (state) {
                is MergeState.Merging -> "Merging Spine Assets..."
                is MergeState.Finished -> "Merge Successful!"
                is MergeState.Failed -> "Merge Failed"
                else -> ""
            }
            Text(text)
        },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                when (state) {
                    is MergeState.Merging -> {
                        Text("Merging spine assets...", textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(state.progressMessage, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                    is MergeState.Finished -> {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Success", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(state.message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
                    }
                    is MergeState.Failed -> {
                        Text(state.error, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.error)
                    }
                    else -> {}
                }
            }
        },
        confirmButton = {
            if (state !is MergeState.Merging) {
                Button(onClick = onDismiss) {
                    Text("OK")
                }
            }
        },
        dismissButton = null
    )
}

/** Shared transfer actions. Authentication and errors stay visible on the same batch. */
@Composable
internal fun TransferPanel(
    restore: Boolean, outputPath: String, command: String, state: MoveState, connected: Boolean,
    onConnect: () -> Unit, onCopy: () -> Unit, onCheckOriginal: (() -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var manual by rememberSaveable(outputPath) { mutableStateOf(false) }
    val batch = outputPath.substringBeforeLast('/').substringAfterLast('/')
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state is MoveState.Success) {
            Text(state.message, color = MaterialTheme.colorScheme.primary)
            Text("You can open the game now.", style = MaterialTheme.typography.bodyMedium)
        } else if (state is MoveState.Checked) {
            Text(state.message, color = MaterialTheme.colorScheme.primary)
            if (restore && !state.matches) {
                Text("Copying the original will remove mods in this group.", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            Text(if (restore) "Copying the original removes all mods in this group."
                 else "Copying applies the successfully repacked mods.",
                style = MaterialTheme.typography.bodyMedium)
        }
        Text("Export · " + batch, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Keep each layout branch balanced when the dialog changes state. The old inline
        // return from the busy branch could pop a Compose group twice during recomposition.
        val finished = state is MoveState.Success || (state is MoveState.Checked && state.matches)
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (state is MoveState.Checking) "Comparing files without changes…" else "Checking, copying and verifying…")
        } else if (!finished) {
            if (state is MoveState.Failed) {
                SelectionContainer {
                    Text(state.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(context.getString(R.string.app_name) + " " + com.example.bd2modmanager.BuildConfig.VERSION_NAME +
                        " · Android " + android.os.Build.VERSION.RELEASE + "\n" +
                        (if (restore) "Restore " else "Apply ") +
                        batch + "\n" + state.error))
                    Toast.makeText(context, "Error copied", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.fillMaxWidth()) { Text("Copy error details") }
            }
            Text(if (connected) "Close BrownDust II before copying. Shizuku is connected."
                else "Open Shizuku and allow " + context.getString(R.string.app_name) + " to copy files.",
                style = MaterialTheme.typography.bodySmall)
            if (connected && onCheckOriginal != null) {
                OutlinedButton(onClick = onCheckOriginal, modifier = Modifier.fillMaxWidth()) {
                    Text(if (restore) "Check original" else "Check game files")
                }
                Text("Checks the exact files and edit access without changing them.", style = MaterialTheme.typography.bodySmall)
            }
            val checkFirst = state is MoveState.Failed && state.checkBeforeRetry
            if (checkFirst) {
                Text("Export folder", style = MaterialTheme.typography.labelMedium)
                SelectionContainer { Text(outputPath, style = MaterialTheme.typography.bodySmall) }
            } else {
                if (connected) {
                    Text("Keep this app open. Before editing a file in place, the app verifies a backup in Downloads.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = if (connected) onCopy else onConnect, modifier = Modifier.fillMaxWidth()) {
                    Text(when {
                        !connected -> "Check Shizuku access"
                        state is MoveState.Failed && restore -> "Retry restore"
                        state is MoveState.Failed -> "Retry copy"
                        restore -> "Copy original to game"
                        else -> "Copy batch to game"
                    })
                }
            }
            if (!checkFirst) TextButton(onClick = { manual = !manual }, modifier = Modifier.fillMaxWidth()) {
                Text(if (manual) "Hide transfer details" else "Manual transfer options")
            }
            if (manual && !checkFirst) {
                SelectionContainer { Text(outputPath, style = MaterialTheme.typography.bodySmall) }
                if (command.isBlank()) {
                    Text("The file provider returned an unusual name. Use Shizuku to copy this export.")
                } else {
                    Text("Optional Windows method", style = MaterialTheme.typography.titleSmall)
                    Text("Connect your phone to a trusted PC with USB debugging on. Open PowerShell in platform-tools. Run .\\adb.exe shell and approve the connection on your phone. Paste the command below at the Android shell prompt. Stop if access is denied.",
                        style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(command))
                        Toast.makeText(context, "Android shell command copied", Toast.LENGTH_SHORT).show()
                    }, modifier = Modifier.fillMaxWidth()) { Text("Copy shell command") }
                    SelectionContainer {
                        Text(command, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                .padding(10.dp).horizontalScroll(rememberScrollState()))
                    }
                }
            }
        }
    }
}
