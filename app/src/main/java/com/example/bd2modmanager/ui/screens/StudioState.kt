package com.example.bd2modmanager.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.bd2modmanager.service.InstallScan
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val GAME_APP = "com.neowizgames.game.browndust2"

internal data class StudioData(
    val wardrobe: Wardrobe?, val folder: Uri?, val mods: List<ModInfo>, val selected: Set<Uri>,
    val status: String = "", val error: String? = null, val quality: String = "HD",
    val astc: Boolean = false, val access: String = "Not running", val profiles: List<Profile> = emptyList(),
    val transferReport: String = "", val testing: Boolean = false,
    val installed: Map<Uri, String> = emptyMap(),
    val newSources: Set<Uri> = emptySet(), val scan: InstallScan = InstallScan()
) {
    val busy get() = status.isNotEmpty() || testing
}

internal data class Actions(
    val pick: () -> Unit, val add: () -> Unit, val scan: () -> Unit, val refresh: () -> Unit,
    val toggle: (Uri) -> Unit, val visible: (Collection<Uri>) -> Unit, val clear: () -> Unit,
    val preview: (ModInfo) -> Unit, val restore: (String) -> Unit, val repack: () -> Unit,
    val merge: () -> Unit, val unpack: () -> Unit, val quality: (String) -> Unit, val astc: (Boolean) -> Unit,
    val access: () -> Unit, val save: (String) -> Unit, val remove: (Profile) -> Unit, val apply: (Profile) -> Unit,
    val play: () -> Unit, val testTransfer: () -> Unit = {}, val restoreSelected: () -> Unit = {},
    val seen: (ModInfo) -> Unit = {}, val checkInstalled: () -> Unit = {}
)

private fun launchGame(context: Context) {
    val start = context.packageManager.getLaunchIntentForPackage(GAME_APP)
    if (start == null || runCatching { context.startActivity(start) }.isFailure) {
        Toast.makeText(context, "Could not open BrownDust II. Check that the game is installed.", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun ModScreen(viewModel: MainViewModel, onSelectModSource: () -> Unit, onUninstallRequest: (String) -> Unit,
              onUnpackRequest: () -> Unit, onMergeRequest: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.applicationContext
    val folder by viewModel.modSourceDirectoryUri.collectAsState()
    val mods by viewModel.modsList.collectAsState()
    val selected by viewModel.selectedMods.collectAsState()
    val installed by viewModel.installed.collectAsState()
    val arrivals by viewModel.newSources.collectAsState()
    val detection by viewModel.discovery.collectAsState()
    DisposableEffect(folder) {
        val tree = folder
        val observer = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { viewModel.checkFolder(true) }
        }
        if (tree != null) runCatching {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            app.contentResolver.registerContentObserver(children, true, observer)
        }
        onDispose { runCatching { app.contentResolver.unregisterContentObserver(observer) } }
    }
    val quality by viewModel.selectedQuality.collectAsState()
    val astc by viewModel.useAstc.collectAsState()
    val access by viewModel.access.collectAsState()
    val scanning by viewModel.isLoading.collectAsState()
    val updating by viewModel.isUpdatingCharacters.collectAsState()
    val error by viewModel.scanError.collectAsState()
    val importing by viewModel.importing.collectAsState()
    val profiles by viewModel.profiles.collectAsState()
    val report by viewModel.transferReport.collectAsState()
    val testing by viewModel.testing.collectAsState()
    val wardrobe by produceState<Wardrobe?>(null, app) {
        value = withContext(Dispatchers.IO) { runCatching { Wardrobe.read(app) }.getOrElse { Wardrobe(emptyList()) } }
    }
    val status = when {
        importing -> "Importing ZIP…"
        updating -> "Refreshing game catalog…"
        scanning -> "Scanning mods…"
        else -> ""
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importZip(uri)
    }
    StudioScreen(
        StudioData(wardrobe, folder, mods, selected, status, error, quality, astc, access, profiles, report, testing, installed, arrivals, detection),
        Actions(
            pick = onSelectModSource,
            add = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
            scan = { folder?.let { viewModel.scanModSourceDirectory(it, fullScan = true) } },
            refresh = { folder?.let { viewModel.refreshModsAndMetadata(it) } },
            toggle = viewModel::toggleModSelection, visible = viewModel::toggleVisible,
            clear = { viewModel.replaceSelection(emptySet()) },
            preview = { viewModel.markSeen(it); viewModel.prepareAndShowPreview(ctx, it) }, restore = onUninstallRequest,
            repack = { viewModel.initiateBatchRepack(ctx) }, merge = onMergeRequest, unpack = onUnpackRequest,
            quality = viewModel::setSelectedQuality, astc = viewModel::setUseAstc,
            access = viewModel::requestShizuku, save = viewModel::saveProfile,
            remove = viewModel::removeProfile, apply = viewModel::applyProfile, play = { launchGame(ctx) },
            testTransfer = viewModel::checkTransfer, restoreSelected = viewModel::reviewRestoreSelection,
            seen = viewModel::markSeen, checkInstalled = { viewModel.refreshInstalled(deep = true) }
        )
    )
}
