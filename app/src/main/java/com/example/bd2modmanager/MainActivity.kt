package com.example.bd2modmanager

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.example.bd2modmanager.ui.dialogs.*
import com.example.bd2modmanager.ui.screens.ModScreen
import com.example.bd2modmanager.ui.theme.BD2ModManagerTheme
import com.example.bd2modmanager.ui.viewmodel.MainViewModel
import com.example.bd2modmanager.utils.SafManager
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val shizukuPermissionListener =
        Shizuku.OnRequestPermissionResultListener { _, _ -> viewModel.checkShizuku(); viewModel.refreshInstalled() }

    private val binderReady = Shizuku.OnBinderReceivedListener { viewModel.onForeground() }
    private val binderLost = Shizuku.OnBinderDeadListener { viewModel.refreshInstalled() }

    override fun onResume() {
        super.onResume()
        viewModel.onForeground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        rikka.shizuku.ShizukuProvider.enableMultiProcessSupport(true)
        viewModel.initialize(applicationContext)

        try {
            Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.addBinderReceivedListenerSticky(binderReady)
            Shizuku.addBinderDeadListener(binderLost)
        } catch (_: Exception) {
            // Shizuku not available
        }

        setContent {
            BD2ModManagerTheme {
                var uninstallConfirmationTarget by rememberSaveable { mutableStateOf<String?>(null) }
                var showUnpackDialog by rememberSaveable { mutableStateOf(false) }

                val modSourceDirLauncher = rememberLauncherForActivityResult(
                    contract = SafManager.PickDirectoryWithSpecialAccess(),
                    onResult = { uri ->
                        if (uri != null) {
                            viewModel.setModSourceDirectoryUri(this, uri)
                        }
                    }
                )

                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    ModScreen(
                        viewModel = viewModel,
                        onSelectModSource = { modSourceDirLauncher.launch(Unit) },
                        onUninstallRequest = { hash -> uninstallConfirmationTarget = hash },
                        onUnpackRequest = { showUnpackDialog = true },
                        onMergeRequest = { viewModel.initiateMerge(this) }
                    )
                }

                val showInstallDialog by viewModel.showInstallDialog.collectAsState()
                val moveState by viewModel.moveState.collectAsState()
                val access by viewModel.access.collectAsState()

                val selectionRestore by viewModel.restoreSelection.collectAsState()
                val stopping by viewModel.stopRestore.collectAsState()
                SelectionRestoreDialog(
                    state = selectionRestore, connected = access == "Connected", stopping = stopping,
                    onConnect = viewModel::requestShizuku, onRestore = viewModel::startRestoreSelection,
                    onStop = viewModel::stopRestoreSelection, onDismiss = viewModel::dismissRestoreSelection
                )

                if (showInstallDialog) {
                    val installJobs by viewModel.installJobs.collectAsState()
                    val finalResult by viewModel.finalInstallResult.collectAsState()
                    ParallelInstallDialog(
                        installJobs = installJobs,
                        finalResult = finalResult,
                        moveState = moveState,
                        connected = access == "Connected",
                        onConnect = viewModel::requestShizuku,
                        onMoveToGame = { viewModel.moveFilesToGame() },
                        onDismiss = { viewModel.closeInstallDialog() },
                        onCheckFiles = { viewModel.moveFilesToGame(checkOnly = true) }
                    )
                }

                val uninstallState by viewModel.uninstallState.collectAsState()
                UninstallDialog(
                    state = uninstallState,
                    moveState = moveState,
                    connected = access == "Connected",
                    onConnect = viewModel::requestShizuku,
                    onMoveToGame = { viewModel.moveFilesToGame() },
                    onCheckOriginal = { viewModel.moveFilesToGame(checkOnly = true) },
                    onDismiss = { viewModel.resetUninstallState() }
                )

                UninstallConfirmationDialog(
                    targetHash = uninstallConfirmationTarget,
                    onConfirm = { hash ->
                        viewModel.initiateUninstall(this, hash)
                        uninstallConfirmationTarget = null
                    },
                    onDismiss = {
                        uninstallConfirmationTarget = null
                    }
                )

                if (showUnpackDialog) {
                    val unpackState by viewModel.unpackState.collectAsState()
                    val unpackInputFile by viewModel.unpackInputFile.collectAsState()
                    UnpackDialog(
                        unpackState = unpackState,
                        inputFile = unpackInputFile,
                        onSetInputFile = { viewModel.setUnpackInputFile(it) },
                        onInitiateUnpack = { viewModel.initiateUnpack(this) },
                        onResetState = { viewModel.resetUnpackState() },
                        onDismiss = { showUnpackDialog = false }
                    )
                }

                val showMergeDialog by viewModel.showMergeDialog.collectAsState()
                if (showMergeDialog) {
                    val mergeState by viewModel.mergeState.collectAsState()
                    MergeSpineDialog(
                        state = mergeState,
                        onDismiss = { viewModel.resetMergeState() }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
            Shizuku.removeBinderReceivedListener(binderReady)
            Shizuku.removeBinderDeadListener(binderLost)
        } catch (_: Exception) {
            // Shizuku not available
        }
    }
}

