package com.example.bd2modmanager.ui.viewmodel

import com.example.bd2modmanager.R
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chaquo.python.Python
import com.example.bd2modmanager.SpinePreviewActivity
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.data.repository.CharacterRepository
import com.example.bd2modmanager.data.repository.ModRepository
import com.example.bd2modmanager.service.ModdingService
import com.example.bd2modmanager.service.AnimationChoices
import com.example.bd2modmanager.service.bundleDigest
import com.example.bd2modmanager.service.ShizukuManager
import com.example.bd2modmanager.service.TransferClient
import com.example.bd2modmanager.service.RestoreSelection
import com.example.bd2modmanager.service.SelectionRestoreState
import com.example.bd2modmanager.service.SelectionRestorer
import com.example.bd2modmanager.service.InstalledTargets
import com.example.bd2modmanager.service.InstallScan
import com.example.bd2modmanager.service.InstallDiscovery
import com.example.bd2modmanager.service.ModArrivals
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import com.example.bd2modmanager.service.VerifiedInstalls
import com.example.bd2modmanager.utils.ExportedBundle
import com.example.bd2modmanager.service.TransferRecord
import com.example.bd2modmanager.utils.ModEntryUtils
import com.example.bd2modmanager.utils.PcSkinFiles
import com.example.bd2modmanager.utils.BatchOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

class MainViewModel(private val savedStateHandle: SavedStateHandle) : ViewModel() {

    companion object {
        // Upper bound for install-time bundle fallback attempts.
        private const val MAX_BUNDLE_CANDIDATES = 3
    }

    private fun shouldIgnoreModEntry(entryName: String?): Boolean {
        return ModEntryUtils.shouldIgnoreModEntry(entryName)
    }

    private lateinit var characterRepository: CharacterRepository
    private lateinit var modRepository: ModRepository

    val modSourceDirectoryUri: StateFlow<Uri?> = savedStateHandle.getStateFlow("mod_source_dir_uri", null)

    private val _modsList = MutableStateFlow<List<ModInfo>>(emptyList())
    val modsList: StateFlow<List<ModInfo>> = _modsList.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isUpdatingCharacters = MutableStateFlow(false)
    val isUpdatingCharacters: StateFlow<Boolean> = _isUpdatingCharacters.asStateFlow()

    private val _scanError = MutableStateFlow<String?>(null)
    val scanError = _scanError.asStateFlow()
    private val _importing = MutableStateFlow(false)
    val importing = _importing.asStateFlow()
    private val _access = MutableStateFlow("Unavailable")
    val access = _access.asStateFlow()
    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles = _profiles.asStateFlow()

    fun checkShizuku() {
        _access.value = when {
            ShizukuManager.isAvailable() -> "Connected"
            ShizukuManager.isRunning() -> "Permission needed"
            else -> "Not running"
        }
    }

    private val _installed = MutableStateFlow<Map<Uri, String>>(emptyMap())
    val installed = _installed.asStateFlow()
    private val _discovery = MutableStateFlow(InstallScan())
    internal val discovery = _discovery.asStateFlow()
    private val _newSources = MutableStateFlow<Set<Uri>>(emptySet())
    val newSources = _newSources.asStateFlow()
    private var scannedFolder: Uri? = null
    private var folderCheck: Job? = null

    fun markSeen(mod: ModInfo) {
        val app = appContext ?: return
        val folder = modSourceDirectoryUri.value ?: return
        if (mod.sourceUri !in _newSources.value) return
        ModArrivals(app, folder).seen(mod.sourceUri)
        _newSources.update { it - mod.sourceUri }
    }

    fun onForeground() {
        checkShizuku()
        checkFolder(false)
        if (verifying?.isActive != true || access.value != "Connected") refreshInstalled()
    }

    fun checkFolder(debounce: Boolean) {
        val folder = modSourceDirectoryUri.value ?: return
        if (scannedFolder != folder || !::modRepository.isInitialized) return
        folderCheck?.cancel()
        folderCheck = viewModelScope.launch {
            if (debounce) kotlinx.coroutines.delay(1000)
            if (folder != modSourceDirectoryUri.value || _importing.value || _isLoading.value ||
                _isUpdatingCharacters.value || _moveState.value.busy || _showInstallDialog.value ||
                restoringSelection || _uninstallState.value !is UninstallState.Idle) return@launch
            val rows = modsList.value
            val changed = withContext(Dispatchers.IO) {
                runCatching { modRepository.changed(folder, rows) }.getOrDefault(true)
            }
            if (changed && folder == modSourceDirectoryUri.value && rows === modsList.value) {
                scanModSourceDirectory(folder)
            }
        }
    }

    private var verifying: Job? = null
    private fun stopChecking() {
        verifying?.cancel()
        verifying = null
        _discovery.value = InstallScan()
    }

    fun refreshInstalled(deep: Boolean = false) {
        val context = appContext ?: return
        if (_moveState.value.busy || _restoreSelection.value is SelectionRestoreState.Active ||
            _showInstallDialog.value || _uninstallState.value !is UninstallState.Idle) return
        stopChecking()
        checkShizuku()
        val rows = modsList.value
        val quality = selectedQuality.value
        if (access.value != "Connected" || rows.isEmpty()) {
            _installed.value = emptyMap()
            if (rows.isNotEmpty()) _discovery.value = InstallScan(issue = "Connect Shizuku to check installed mods.")
            return
        }
        val folder = modSourceDirectoryUri.value
        _discovery.value = InstallScan(running = true)
        verifying = viewModelScope.launch {
            val ticket = currentCoroutineContext().job
            fun publish(state: InstallScan) {
                if (!ticket.isActive || folder != modSourceDirectoryUri.value || rows !== modsList.value ||
                    (quality == "SD") != (selectedQuality.value == "SD")) return
                _discovery.value = state
                if (!state.running || state.checked > 0) _installed.value = state.found
            }
            try {
                val result = repackSemaphore.withPermit {
                    InstallDiscovery(context, quality).check(rows, deep) { state ->
                        viewModelScope.launch { publish(state) }
                    }
                }
                publish(result)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Log.w("BrownLustII", "Install check unavailable", e)
                publish(InstallScan(issue = "Check Shizuku access and refresh the game catalog."))
            }
        }
    }

    fun requestShizuku() {
        checkShizuku()
        if (_access.value == "Permission needed") runCatching { ShizukuManager.requestPermission(1001) }
            .onFailure { appContext?.let { message("Open Shizuku and authorize " + it.getString(R.string.app_name) + ".") } }
        else if (_access.value == "Not running") message("Start Shizuku first. You can also transfer files manually.")
    }

    private fun message(text: String) {
        appContext?.let { Toast.makeText(it, text, Toast.LENGTH_LONG).show() }
    }

    private fun readProfiles(uri: Uri?) {
        val raw = appContext?.getSharedPreferences("studio_profiles", Context.MODE_PRIVATE)?.getString(uri.toString(), null)
        _profiles.value = runCatching {
            com.google.gson.Gson().fromJson(raw, Array<Profile>::class.java)?.toList()
        }.getOrNull().orEmpty()
    }

    private fun storeProfiles(items: List<Profile>) {
        val folder = modSourceDirectoryUri.value ?: return
        appContext?.getSharedPreferences("studio_profiles", Context.MODE_PRIVATE)?.edit()
            ?.putString(folder.toString(), com.google.gson.Gson().toJson(items))?.apply()
        _profiles.value = items
    }

    fun saveProfile(name: String) {
        val label = name.trim().take(36)
        if (label.isBlank() || selectedMods.value.isEmpty()) return
        val items = profiles.value.filterNot { it.name.equals(label, true) }
        storeProfiles(items + Profile(label, selectedMods.value.map { it.toString() }))
    }

    fun removeProfile(item: Profile) = storeProfiles(profiles.value - item)
    fun applyProfile(item: Profile) {
        val found = item.available(modsList.value)
        if (found.isEmpty()) return
        replaceSelection(found)
        val missing = item.mods.size - found.size
        message(if (missing > 0) "Selected "+found.size+". Skipped "+missing+" missing or unresolved mods."
                else "Loaded "+item.name+". Review the selection before repacking.")
    }

    private val _selectedMods = MutableStateFlow<Set<Uri>>(emptySet())
    val selectedMods: StateFlow<Set<Uri>> = _selectedMods.asStateFlow()

    private val _useAstc = MutableStateFlow(false)
    val useAstc: StateFlow<Boolean> = _useAstc.asStateFlow()

    private val _selectedQuality = MutableStateFlow("HD")
    val selectedQuality: StateFlow<String> = _selectedQuality.asStateFlow()



    private val _installJobs = MutableStateFlow<List<InstallJob>>(emptyList())
    val installJobs: StateFlow<List<InstallJob>> = _installJobs.asStateFlow()

    private val _showInstallDialog = MutableStateFlow(false)
    val showInstallDialog: StateFlow<Boolean> = _showInstallDialog.asStateFlow()

    private val _finalInstallResult = MutableStateFlow<FinalInstallResult?>(null)
    val finalInstallResult: StateFlow<FinalInstallResult?> = _finalInstallResult.asStateFlow()
    
    // 批次處理開始時間（用於計算總耗時）
    private var output = BatchOutput()
    private var batchStartTimeMs: Long = 0L

    private val _uninstallState = MutableStateFlow<UninstallState>(UninstallState.Idle)
    val uninstallState: StateFlow<UninstallState> = _uninstallState.asStateFlow()

    private val _unpackState = MutableStateFlow<UnpackState>(UnpackState.Idle)
    val unpackState: StateFlow<UnpackState> = _unpackState.asStateFlow()

    private val _unpackInputFile = MutableStateFlow<Uri?>(null)
    val unpackInputFile: StateFlow<Uri?> = _unpackInputFile.asStateFlow()

    private val _mergeState = MutableStateFlow<MergeState>(MergeState.Idle)
    val mergeState: StateFlow<MergeState> = _mergeState.asStateFlow()

    private val _showMergeDialog = MutableStateFlow(false)
    val showMergeDialog: StateFlow<Boolean> = _showMergeDialog.asStateFlow()

    private val _moveState = MutableStateFlow<MoveState>(MoveState.Idle)
    val moveState: StateFlow<MoveState> = _moveState.asStateFlow()

    private var appContext: Context? = null

    private var initialized = false
    private var scanJob: Job? = null
    private var pendingScanUri: Uri? = null

    fun initialize(context: Context) {
        if (initialized) return
        initialized = true

        appContext = context.applicationContext
        val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
        _useAstc.value = prefs.getBoolean("use_astc", false)
        _selectedQuality.value = prefs.getString("selected_quality", "HD") ?: "HD"

        val last = prefs.getString("studio_folder", null)?.let { Uri.parse(it) }
        if (modSourceDirectoryUri.value == null && last != null) {
            if (context.contentResolver.persistedUriPermissions.any { it.uri == last && it.isReadPermission }) {
                savedStateHandle["mod_source_dir_uri"] = last
            } else {
                _scanError.value = "Folder access expired. Choose your mods folder again."
            }
        }
        readProfiles(modSourceDirectoryUri.value)
        checkShizuku()
        refreshTransferReport()
        characterRepository = CharacterRepository(context)
        modRepository = ModRepository(context, characterRepository)

        if (modSourceDirectoryUri.value != null) startLibrary()

        viewModelScope.launch {
            installJobs.collect { jobs ->
                if (jobs.isNotEmpty() && jobs.all { it.status is JobStatus.Finished || it.status is JobStatus.Failed }) {
                    summarizeResults()
                }
            }
        }
    }

    // The bundled gallery and settings work before a folder is granted.
    private var libraryStarted = false
    private fun startLibrary() {
        if (libraryStarted) return
        libraryStarted = true
        viewModelScope.launch {
            val hasLocalData = withContext(Dispatchers.IO) {
                characterRepository.hasLocalCharactersJson() && characterRepository.hasLocalCatalogIndex(_selectedQuality.value)
            }

            if (hasLocalData) {
                characterRepository.loadLocalCharacterData()
                modSourceDirectoryUri.value?.let { scanModSourceDirectory(it) }
                try {
                    val status = characterRepository.updateCharacterData(_selectedQuality.value)
                    if (status == "SUCCESS") {
                        modSourceDirectoryUri.value?.let { scanModSourceDirectory(it) }
                    }
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Background character/catalog update failed", e)
                }
            } else {
                try {
                    _isUpdatingCharacters.value = true
                    // Refreshes characters.json and the catalog index (the single source
                    // of truth for mod resolution) for the current game version.
                    characterRepository.updateCharacterData(_selectedQuality.value)
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Error during initialization", e)
                }
                finishInitialization()
            }
        }

    }

    fun setModSourceDirectoryUri(context: Context, uri: Uri?) {
        if (uri != null) {
            if (uri != modSourceDirectoryUri.value) {
                stopChecking()
                _installed.value = emptyMap()
                scannedFolder = null
                _newSources.value = emptySet()
                _modsList.value = emptyList()
                _selectedMods.value = emptySet()
                readProfiles(uri)
            }
            savedStateHandle["mod_source_dir_uri"] = uri
            _scanError.value = null
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit()
                    .putString("studio_folder", uri.toString()).apply()
            } catch (e: SecurityException) {
                context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit().remove("studio_folder").apply()
                message("Access is temporary. You may need to pick this folder again next time.")
                Log.w("MainViewModel", "Persistable URI permission skipped: ${e.message}")
            }
            if (libraryStarted) scanModSourceDirectory(uri) else startLibrary()
        }
    }

    fun setUseAstc(useAstc: Boolean) {
        _useAstc.value = useAstc
        appContext?.getSharedPreferences("app_settings", Context.MODE_PRIVATE)?.edit()?.putBoolean("use_astc", useAstc)?.apply()
    }

    fun setSelectedQuality(quality: String) {
        val previous = _selectedQuality.value
        _selectedQuality.value = quality
        appContext?.getSharedPreferences("app_settings", Context.MODE_PRIVATE)?.edit()?.putString("selected_quality", quality)?.apply()

        val prevNormalized = if (previous.equals("SD", ignoreCase = true)) "SD" else "HD"
        val nextNormalized = if (quality.equals("SD", ignoreCase = true)) "SD" else "HD"
        if (prevNormalized != nextNormalized) {
            stopChecking()
            _installed.value = emptyMap()
        }
        if (libraryStarted && prevNormalized != nextNormalized && ::characterRepository.isInitialized) {
            viewModelScope.launch {
                try {
                    _isUpdatingCharacters.value = true
                    appContext?.let { ctx ->
                        val cacheFile = File(ctx.filesDir, ModRepository.MOD_CACHE_FILENAME)
                        if (cacheFile.exists()) cacheFile.delete()
                    }
                    characterRepository.updateCharacterData(quality)
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Error refreshing catalog for quality $quality", e)
                } finally {
                    _isUpdatingCharacters.value = false
                    modSourceDirectoryUri.value?.let { scanModSourceDirectory(it) }
                }
            }
        }
    }

    private fun finishInitialization() {
        _isUpdatingCharacters.value = false
        modSourceDirectoryUri.value?.let { scanModSourceDirectory(it) }
    }


    fun replaceSelection(uris: Collection<Uri>) {
        val valid = modsList.value.filter { it.ready }.mapTo(hashSetOf()) { it.uri }
        _selectedMods.value = uris.filterTo(linkedSetOf()) { it in valid }
    }

    fun toggleModSelection(uri: Uri) {
        if (modsList.value.any { it.uri == uri && it.ready }) {
            val previous = selectedMods.value
            _selectedMods.value = if (uri in previous) previous - uri else previous + uri
        }
    }

    fun toggleVisible(uris: Collection<Uri>) {
        val previous = selectedMods.value
        replaceSelection(if (previous.containsAll(uris)) previous - uris.toSet() else previous + uris)
    }

    fun importZip(source: Uri) {
        val folder = modSourceDirectoryUri.value ?: return
        val context = appContext ?: return
        if (_importing.value) return
        _importing.value = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val name = DocumentFile.fromSingleUri(context, source)?.name ?: error("Missing ZIP name")
                    require(name.endsWith(".zip", true) && '/' !in name && '\\' !in name) { "Choose a .zip mod." }
                    val root = DocumentFile.fromTreeUri(context, folder) ?: error("Select a writable folder.")
                    require(root.findFile(name) == null) { "This name is already in your mods folder." }
                    val resolver = context.contentResolver
                    val stream = resolver.openInputStream(source) ?: error("Can't open ZIP")
                    stream.buffered().use { input ->
                        input.mark(8)
                        require(input.read() == 80 && input.read() == 75 && input.read() == 3 && input.read() == 4) {
                            "This is not a readable mod ZIP."
                        }
                        input.reset()
                        val copy = root.createFile("application/zip", name) ?: error("Folder is read-only.")
                        try {
                            val target = resolver.openOutputStream(copy.uri) ?: error("Can't write to folder.")
                            target.use { input.copyTo(it) }
                        } catch (e: Exception) {
                            runCatching { copy.delete() }
                            throw e
                        }
                    }
                }
                message("ZIP copied to your mods folder.")
            } catch (e: Exception) {
                message(e.message ?: "Could not add ZIP.")
            } finally {
                _importing.value = false
                if (folder == modSourceDirectoryUri.value) scanModSourceDirectory(folder)
            }
        }
    }

    private val _restoreSelection = MutableStateFlow<SelectionRestoreState>(SelectionRestoreState.Idle)
    internal val restoreSelection = _restoreSelection.asStateFlow()
    private val _stopRestore = MutableStateFlow(false)
    internal val stopRestore = _stopRestore.asStateFlow()
    private val restoringSelection get() = _restoreSelection.value !is SelectionRestoreState.Idle

    private fun currentRestorePlan(): RestoreSelection? {
        val context = appContext ?: return null
        val quality = selectedQuality.value
        val targets = InstalledTargets(context, quality)
        return RestoreSelection.from(modsList.value, selectedMods.value, quality, targets::known)
    }

    internal fun reviewRestoreSelection() {
        if (restoringSelection || _showInstallDialog.value || uninstallState.value !is UninstallState.Idle ||
            _moveState.value.busy || _testing.value || _isLoading.value || _isUpdatingCharacters.value) return
        val plan = currentRestorePlan()
        if (plan == null) {
            message("The selection changed. Review it again.")
            return
        }
        checkShizuku()
        _stopRestore.value = false
        _restoreSelection.value = SelectionRestoreState.Confirm(plan)
    }

    internal fun startRestoreSelection() {
        val plan = (_restoreSelection.value as? SelectionRestoreState.Confirm)?.plan ?: return
        val context = appContext ?: return
        checkShizuku()
        if (access.value != "Connected") {
            requestShizuku()
            return
        }
        if (plan != currentRestorePlan()) {
            dismissRestoreSelection()
            message("The selection or targets changed. Review them again.")
            return
        }
        stopChecking()
        _restoreSelection.value = SelectionRestoreState.Active(plan)
        viewModelScope.launch {
            val runner = SelectionRestorer(plan, { _stopRestore.value }) { _restoreSelection.value = it }
            val done = runner.run(context)
            // The checkboxes represent a selection. Keep skipped and unfinished mods selected.
            val restored = plan.groups.filter { group -> group.mods.any { it.uri in done.counts.verified } }
                .mapTo(mutableSetOf()) { it.target }
            _installed.update { old -> old.filterValues { it !in restored } }
            withContext(Dispatchers.IO) { VerifiedInstalls(context, plan.quality).clear(restored) }
            _selectedMods.update { it - done.counts.verified }
            _restoreSelection.value = done
            refreshInstalled()
            refreshTransferReport()
        }
    }

    internal fun stopRestoreSelection() {
        if (_restoreSelection.value is SelectionRestoreState.Active) _stopRestore.value = true
    }

    internal fun dismissRestoreSelection() {
        if (_restoreSelection.value !is SelectionRestoreState.Active) {
            _restoreSelection.value = SelectionRestoreState.Idle
            _stopRestore.value = false
        }
    }

    fun initiateBatchRepack(context: Context) {
        if (restoringSelection) return
        val allMods = _modsList.value
        val jobs = _selectedMods.value
            .mapNotNull { uri -> allMods.find { it.uri == uri } }
            .filter {
                !it.targetHash.isNullOrBlank() &&
                    it.resolutionState == ResolutionState.KNOWN
            }
            .groupBy { it.targetHash!! }
            .map { (hash, mods) -> RepackJob(hash, mods) }

        if (jobs.isNotEmpty() && !_showInstallDialog.value && uninstallState.value is UninstallState.Idle && !moveState.value.busy) {
            stopChecking()
            output = BatchOutput()
            _moveState.value = MoveState.Idle
            batchStartTimeMs = System.currentTimeMillis()  // 記錄開始時間
            _installJobs.value = jobs.map { InstallJob(it) }
            _finalInstallResult.value = null
            _showInstallDialog.value = true
            processInstallJobs(context)
        }
    }

    private val repackSemaphore = Semaphore(1)

    private fun processInstallJobs(context: Context) {
        viewModelScope.launch {
            if (!Python.isStarted()) {
                withContext(Dispatchers.IO) {
                    Python.start(com.chaquo.python.android.AndroidPlatform(context))
                }
            }

            val downloadSemaphore = Semaphore(4)

            _installJobs.value.forEach { installJob ->
                launch(Dispatchers.IO) {
                    downloadSemaphore.withPermit {
                        processSingleJob(context, installJob)
                    }
                }
            }
        }
    }

    private suspend fun processSingleJob(context: Context, installJob: InstallJob) {
        val job = installJob.job
        val hashedName = job.hashedName
        val repackedFiles = mutableListOf<File>()
        val modAssetsDir = File(context.cacheDir, "temp_mod_assets_${hashedName}")
        var lastProgressUpdateMs = 0L

        fun updateProgressThrottled(statusFactory: (String) -> JobStatus, message: String, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (force || now - lastProgressUpdateMs >= 150L) {
                lastProgressUpdateMs = now
                updateJobStatus(hashedName, statusFactory(message))
            }
        }

        try {
            updateJobStatus(hashedName, JobStatus.Installing("Extracting mod files..."))

            if (modAssetsDir.exists()) modAssetsDir.deleteRecursively()
            modAssetsDir.mkdirs()

            val animationPlan = AnimationChoices(context).plan(job.modsToInstall)
            val pcSkin = job.modsToInstall.any { it.pcFiles.isNotEmpty() }
            job.modsToInstall.forEach { modInfo ->
                if (modInfo.pcFiles.isNotEmpty()) {
                    PcSkinFiles.stage(context, modInfo, modAssetsDir)
                } else if (modInfo.isDirectory) {
                    DocumentFile.fromTreeUri(context, modInfo.uri)?.let { copyDirectoryToCache(context, it, modAssetsDir) }
                } else {
                    context.contentResolver.openInputStream(modInfo.uri)?.use { fis ->
                        ZipInputStream(fis).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                if (!entry.isDirectory && !shouldIgnoreModEntry(entry.name)) {
                                    val newFile = ModEntryUtils.resolveZipEntrySafely(modAssetsDir, entry.name)
                                    if (newFile != null) {
                                        newFile.parentFile?.mkdirs()
                                        newFile.outputStream().use { fos -> zis.copyTo(fos) }
                                    } else {
                                        Log.w("MainViewModel", "Skipped unsafe zip entry: ${entry.name}")
                                    }
                                }
                                entry = zis.nextEntry
                            }
                        }
                    }
                }
            }

            // The catalog is authoritative, but a family can be bundled in several
            // places. Try the best candidate first and fall back to alternatives when
            // some mod files do not exist in the downloaded bundle.
            val planned = _installJobs.value.map { it.job.hashedName }.toSet()
            val candidates = (listOf(hashedName) + job.modsToInstall.flatMap { it.alternativeHashes })
                .filter { it == hashedName || it !in planned }
                .distinct()
                .take(MAX_BUNDLE_CANDIDATES)

            var chosenRepoPath: String? = null
            var chosenRepackedFile: File? = null
            var bestUnmatchedCount = Int.MAX_VALUE
            var lastMessage: String? = null
            val candidateErrors = mutableListOf<String>()

            val bundleCacheDir = File(context.cacheDir, "bundle_cache").apply { mkdirs() }

            for ((index, candidate) in candidates.withIndex()) {
                updateJobStatus(hashedName, JobStatus.Downloading(
                    if (index == 0) "Downloading bundle..."
                    else "Trying alternative bundle (${index + 1}/${candidates.size})..."
                ))
                val (downloadSuccess, messageOrPath) = ModdingService.downloadBundle(
                    candidate, selectedQuality.value, bundleCacheDir.absolutePath,
                    context.filesDir.absolutePath
                ) { progress -> updateProgressThrottled({ JobStatus.Downloading(it) }, progress) }

                if (!downloadSuccess) {
                    candidateErrors.add("$candidate: $messageOrPath")
                    continue
                }
                val originalDataCache = File(messageOrPath)
                val relativePath = originalDataCache.relativeTo(bundleCacheDir)

                updateJobStatus(hashedName, JobStatus.Installing("Waiting to repack..."))
                val repackedFile = File(context.cacheDir, "repacked/$hashedName/${relativePath.path}")
                if (repackedFile.exists()) repackedFile.delete()
                repackedFile.parentFile?.mkdirs()
                repackedFiles.add(repackedFile)

                val (repackSuccess, repackMessage, unmatched) = repackSemaphore.withPermit {
                    updateJobStatus(hashedName, JobStatus.Installing("Repacking bundle..."))
                    // Atlas merging can modify the staging directory. Each Android
                    // candidate for a PC skin must start from the untouched input.
                    val attempt = if (pcSkin) File(modAssetsDir.parentFile, modAssetsDir.name + "_attempt") else modAssetsDir
                    try {
                        if (pcSkin) {
                            if (attempt.exists()) check(attempt.deleteRecursively())
                            check(modAssetsDir.copyRecursively(attempt))
                        }
                        ModdingService.repackBundle(
                            originalDataCache.absolutePath,
                            attempt.absolutePath,
                            repackedFile.absolutePath,
                            useAstc.value, pcSkin, animationPlan
                        ) { progress -> updateProgressThrottled({ JobStatus.Installing(it) }, progress) }
                    } finally {
                        if (pcSkin) attempt.deleteRecursively()
                    }
                }

                lastMessage = repackMessage
                if (repackSuccess) {
                    if (unmatched.isEmpty()) {
                        bestUnmatchedCount = 0
                        chosenRepoPath = relativePath.path
                        chosenRepackedFile = repackedFile
                        break
                    }
                    if (pcSkin) {
                        candidateErrors.add("This Android bundle lacks " + unmatched.take(4).joinToString())
                        continue
                    }
                    if (unmatched.size < bestUnmatchedCount) {
                        bestUnmatchedCount = unmatched.size
                        chosenRepoPath = relativePath.path
                        chosenRepackedFile = repackedFile
                    }
                } else {
                    candidateErrors.add("$candidate: $repackMessage")
                    // Evict possibly corrupt cached original bundle so retry fetches fresh
                    if (!pcSkin) try {
                        originalDataCache.takeIf { it.exists() }?.delete()
                    } catch (_: Exception) {}
                }
            }

            val repoPath = chosenRepoPath
            val repackedOutput = chosenRepackedFile
            if (repoPath == null || repackedOutput == null || !repackedOutput.exists()) {
                val detail = candidateErrors.ifEmpty { listOfNotNull(lastMessage) }.joinToString("\n")
                throw Exception("Repack failed: $detail")
            }

            val warningMessage = if (bestUnmatchedCount != Int.MAX_VALUE && bestUnmatchedCount > 0) {
                "Finished with warning: $bestUnmatchedCount file(s) did not match this bundle."
            } else null

            val publicUri = saveFileToDownloads(context, repackedOutput, repoPath, output.folder)

            if (publicUri != null) {
                output.record(context, publicUri, repoPath, repackedOutput)
                updateJobStatus(hashedName, JobStatus.Finished(repoPath, warning = warningMessage))
            } else {
                throw Exception("Failed to save file to Downloads folder.")
            }

        } catch (e: Exception) {
            e.printStackTrace()
            val fullError = e.message ?: "An unknown error occurred."
            updateJobStatus(hashedName, JobStatus.Failed(displayMessage = fullError, detailedLog = fullError))
        } finally {
            repackedFiles.forEach { file ->
                try {
                    if (file.exists()) file.delete()
                } catch (_: Exception) {}
            }
            try {
                if (modAssetsDir.exists()) modAssetsDir.deleteRecursively()
            } catch (_: Exception) {}
        }
    }

    private fun summarizeResults() {
        val finishedJobs = _installJobs.value
        val successfulJobs = finishedJobs.filter { it.status is JobStatus.Finished }
        val failedJobs = finishedJobs.filter { it.status is JobStatus.Failed }
        
        // 計算總耗時
        val elapsedTimeMs = System.currentTimeMillis() - batchStartTimeMs
        
        // 收集失敗任務的詳細資訊
        val failedJobDetails = failedJobs.map { job ->
            val failedStatus = job.status as JobStatus.Failed
            FailedJobInfo(hashedName = job.job.hashedName, error = failedStatus.detailedLog)
        }

        checkShizuku()

        val command = if (successfulJobs.isNotEmpty()) {
            output.command
        } else null

        _finalInstallResult.value = FinalInstallResult(
            successfulJobs = successfulJobs.size,
            failedJobs = failedJobs.size,
            command = command,
            outputPath = output.relative,
            elapsedTimeMs = elapsedTimeMs,
            failedJobDetails = failedJobDetails
        )
    }

    private fun updateJobStatus(hashedName: String, newStatus: JobStatus) {
        _installJobs.update { jobs ->
            jobs.map { job ->
                if (job.job.hashedName == hashedName) job.copy(status = newStatus) else job
            }
        }
    }

    fun closeInstallDialog() {
        _showInstallDialog.value = false
        _installJobs.value = emptyList()
        _finalInstallResult.value = null
        _selectedMods.value = emptySet()
        _moveState.value = MoveState.Idle
        refreshInstalled()
    }

    private val _transferReport = MutableStateFlow("")
    val transferReport = _transferReport.asStateFlow()
    private val _testing = MutableStateFlow(false)
    val testing = _testing.asStateFlow()

    private fun refreshTransferReport() {
        val context = appContext ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _transferReport.value = runCatching { TransferRecord(context).report() }
                .getOrDefault("No transfer details available.")
        }
    }

    fun checkTransfer() {
        val context = appContext ?: return
        if (restoringSelection || _testing.value || _moveState.value.busy) return
        _testing.value = true
        viewModelScope.launch {
            try {
                TransferClient.run(context, null, restore = false, checkOnly = true)
            } finally {
                _testing.value = false
                refreshTransferReport()
            }
        }
    }

    fun moveFilesToGame(checkOnly: Boolean = false) {
        if (restoringSelection || _moveState.value.busy || _moveState.value is MoveState.Success || _testing.value) return
        val context = appContext ?: return
        val batch = output
        val restore = _uninstallState.value as? UninstallState.Finished
        val shown = restore?.outputPath ?: _finalInstallResult.value?.outputPath
        if (shown == null || shown != batch.relative) {
            _moveState.value = MoveState.Failed("This export is no longer active. Prepare a fresh one.")
            return
        }
        stopChecking()
        val quality = selectedQuality.value
        val jobs = _installJobs.value
        _moveState.value = if (checkOnly) MoveState.Checking else MoveState.Moving
        viewModelScope.launch {
            val verified = mutableListOf<ExportedBundle>()
            val result = TransferClient.run(context, batch, restore != null, checkOnly) { verified.add(it) }
            if (output !== batch) return@launch
            if (verified.isNotEmpty()) {
                val changed = verified.mapTo(mutableSetOf()) { it.path.substringBefore('/') }
                val rows = modsList.value
                val confirmed = withContext(Dispatchers.IO) {
                    val store = VerifiedInstalls(context, quality)
                    store.record(verified, jobs, restore != null)
                    store.proofs(rows).filter { it.target in changed }
                        .flatMap { proof -> proof.mods.map { it to proof.target } }.toMap()
                }
                if (quality == selectedQuality.value) _installed.update {
                    it.filterValues { target -> target !in changed } + confirmed
                }
            }
            _moveState.value = result
            if (result is MoveState.Failed || result is MoveState.Checked && !result.matches) refreshInstalled()
            refreshTransferReport()
        }
    }

    fun resetMoveState() {
        _moveState.value = MoveState.Idle
    }

    fun initiateUninstall(context: Context, hashedName: String) {
        if (restoringSelection || _uninstallState.value !is UninstallState.Idle || _showInstallDialog.value ||
            _moveState.value.busy) return
        stopChecking()
        _moveState.value = MoveState.Idle
        output = BatchOutput()

        viewModelScope.launch {
            _uninstallState.value = UninstallState.Downloading(hashedName, "Starting download...")
            val bundleCacheDir = File(context.cacheDir, "bundle_cache").apply { mkdirs() }
            val (success, messageOrPath) = withContext(Dispatchers.IO) {
                if (!Python.isStarted()) {
                    Python.start(com.chaquo.python.android.AndroidPlatform(context))
                }
                ModdingService.downloadBundle(hashedName, selectedQuality.value, bundleCacheDir.absolutePath, context.filesDir.absolutePath) { progress ->
                    viewModelScope.launch(Dispatchers.Main) {
                        _uninstallState.value = UninstallState.Downloading(hashedName, progress)
                    }
                }
            }

            if (success) {
                val downloadedFile = File(messageOrPath)
                val relativePath = downloadedFile.relativeTo(bundleCacheDir)
                val publicUri = try {
                    withContext(Dispatchers.IO) {
                        saveFileToDownloads(context, downloadedFile, relativePath.path, output.folder)?.also {
                            output.record(context, it, relativePath.path, downloadedFile)
                        }
                    }
                } catch (e: Exception) {
                    _uninstallState.value = UninstallState.Failed("Could not prepare the original. " +
                        (e.message ?: e.javaClass.simpleName))
                    return@launch
                }

                if (publicUri != null) {
                    checkShizuku()
                    val command = output.command
                    _uninstallState.value = UninstallState.Finished(command, output.relative)
                } else {
                    _uninstallState.value = UninstallState.Failed("Failed to save original file to Downloads folder.")
                }
            } else {
                _uninstallState.value = UninstallState.Failed(messageOrPath)
            }
        }
    }

    fun resetUninstallState() {
        _uninstallState.value = UninstallState.Idle
        _moveState.value = MoveState.Idle
        refreshInstalled()
    }

    fun setUnpackInputFile(uri: Uri?) {
        _unpackInputFile.value = uri
    }

    fun initiateUnpack(context: Context) {
        val inputFile = _unpackInputFile.value ?: return

        viewModelScope.launch {
            _unpackState.value = UnpackState.Unpacking("Starting unpack...")
            val (success, message) = withContext(Dispatchers.IO) {
                val stamp = System.currentTimeMillis()
                val tempInputFile = File(context.cacheDir, "temp_unpack_input_$stamp.bundle")
                val tempOutputDir = File(context.cacheDir, "temp_unpack_output_$stamp")
                try {
                    if (!Python.isStarted()) {
                        Python.start(com.chaquo.python.android.AndroidPlatform(context))
                    }

                    val inputStream = context.contentResolver.openInputStream(inputFile)
                        ?: return@withContext Pair(false, "Could not open the selected file.")
                    var copiedBytes = 0L
                    inputStream.use { input ->
                        tempInputFile.outputStream().use { output ->
                            copiedBytes = input.copyTo(output)
                        }
                    }
                    if (copiedBytes <= 0L || !tempInputFile.exists()) {
                        return@withContext Pair(false, "Selected file is empty or unreadable.")
                    }

                    if (tempOutputDir.exists()) tempOutputDir.deleteRecursively()
                    tempOutputDir.mkdirs()

                    var lastUpdateMs = 0L
                    val unpackResult = ModdingService.unpackBundle(tempInputFile.absolutePath, tempOutputDir.absolutePath) { progress ->
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateMs >= 150L) {
                            lastUpdateMs = now
                            _unpackState.value = UnpackState.Unpacking(progress)
                        }
                    }

                    if (!unpackResult.first) {
                        return@withContext unpackResult
                    }

                    var savedCount = 0
                    var failedSaves = 0
                    tempOutputDir.listFiles()?.forEach { file ->
                        if (file.isFile) {
                            if (saveFileToDownloads(context, file, file.name, "outputs") != null) {
                                savedCount++
                            } else {
                                failedSaves++
                            }
                        }
                    }

                    if (failedSaves > 0) {
                        Pair(false, "Saved $savedCount file(s), but failed to save $failedSaves file(s) to Download/outputs.")
                    } else {
                        Pair(true, "Unpacked $savedCount file(s) to Download/outputs folder.")
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    Pair(false, e.message ?: "Unpack failed.")
                } finally {
                    try { tempInputFile.delete() } catch (_: Exception) {}
                    try { tempOutputDir.deleteRecursively() } catch (_: Exception) {}
                }
            }

            _unpackState.value = if (success) {
                UnpackState.Finished(message)
            } else {
                UnpackState.Failed(message)
            }
        }
    }

    fun resetUnpackState() {
        _unpackState.value = UnpackState.Idle
        _unpackInputFile.value = null
    }

    fun initiateMerge(context: Context) {
        if (selectedMods.value.size != 1) return

        val modUri = selectedMods.value.first()
        val modInfo = _modsList.value.find { it.uri == modUri } ?: return
        if (modInfo.pcFiles.isNotEmpty()) {
            _showMergeDialog.value = true
            _mergeState.value = MergeState.Failed("Use Review → Repack selected for PC skins. Textures merge in a temporary folder.")
            return
        }
        if (!modInfo.isDirectory) {
            _showMergeDialog.value = true
            _mergeState.value = MergeState.Failed("Spine merge only supports unzipped mod folders.")
            return
        }

        _showMergeDialog.value = true
        _mergeState.value = MergeState.Merging("Preparing files...")

        viewModelScope.launch {
            val tempDir = File(context.cacheDir, "temp_merge_${System.currentTimeMillis()}")
            try {
                val (success, message) = withContext(Dispatchers.IO) {
                    if (!Python.isStarted()) {
                        Python.start(com.chaquo.python.android.AndroidPlatform(context))
                    }

                    if (tempDir.exists()) tempDir.deleteRecursively()
                    tempDir.mkdirs()

                    val sourceDoc = DocumentFile.fromTreeUri(context, modInfo.uri)
                        ?: return@withContext Pair(false, "Failed to access original mod directory.")

                    copyDirectoryToCache(context, sourceDoc, tempDir, maxDepth = 0)

                    var lastUpdateMs = 0L
                    val mergeResult = ModdingService.mergeSpineAssets(tempDir.absolutePath) { progress ->
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateMs >= 150L) {
                            lastUpdateMs = now
                            _mergeState.value = MergeState.Merging(progress)
                        }
                    }

                    if (!mergeResult.first) {
                        return@withContext mergeResult
                    }

                    val filesToDelete = sourceDoc.listFiles().filter {
                        val n = it.name?.lowercase() ?: ""
                        it.isFile && (n.endsWith(".png") || n.endsWith(".atlas") || n.endsWith(".atlas.txt"))
                    }
                    filesToDelete.forEach { it.delete() }

                    tempDir.listFiles()?.forEach { file ->
                        val lower = file.name.lowercase()
                        if (file.isFile && (lower.endsWith(".png") || lower.endsWith(".atlas") || lower.endsWith(".atlas.txt"))) {
                            val newFile = sourceDoc.createFile("application/octet-stream", file.name)
                            newFile?.let {
                                context.contentResolver.openOutputStream(it.uri)?.use { output ->
                                    file.inputStream().use { input -> input.copyTo(output) }
                                }
                            }
                        } else if (file.isDirectory && file.name == ".old") {
                            val oldDirDoc = sourceDoc.findFile(".old")?.takeIf { it.isDirectory }
                                ?: sourceDoc.createDirectory(".old")
                            oldDirDoc?.let { copyDirectoryToSaf(context, file, it) }
                        }
                    }
                    Pair(true, "Successfully merged mod in-place!")
                }

                _mergeState.value = if (success) {
                    MergeState.Finished(message)
                } else {
                    MergeState.Failed(message)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                _mergeState.value = MergeState.Failed(e.message ?: "An unknown error occurred.")
            } finally {
                withContext(Dispatchers.IO) {
                    if (tempDir.exists()) tempDir.deleteRecursively()
                }
            }
        }
    }

    fun resetMergeState() {
        _mergeState.value = MergeState.Idle
        _showMergeDialog.value = false
    }

    private fun copyDirectoryToSaf(context: Context, sourceDir: File, destinationDoc: DocumentFile) {
        sourceDir.listFiles()?.forEach { file ->
            if (file.isFile) {
                if (shouldIgnoreModEntry(file.name)) return@forEach
                val newFile = destinationDoc.createFile("application/octet-stream", file.name)
                newFile?.let {
                    context.contentResolver.openOutputStream(it.uri)?.use { output ->
                        file.inputStream().use { input ->
                            input.copyTo(output)
                        }
                    }
                }
            } else if (file.isDirectory) {
                val newDir = destinationDoc.createDirectory(file.name)
                newDir?.let {
                    copyDirectoryToSaf(context, file, it)
                }
            }
        }
    }



    fun refreshModsAndMetadata(dirUri: Uri) {
        if (_isUpdatingCharacters.value) {
            scanModSourceDirectory(dirUri)
            return
        }
        _isUpdatingCharacters.value = true
        viewModelScope.launch {
            try {
                characterRepository.updateCharacterData(_selectedQuality.value, force = true)
            } catch (e: Exception) {
                Log.e("MainViewModel", "Error refreshing metadata", e)
            } finally {
                _isUpdatingCharacters.value = false
                modSourceDirectoryUri.value?.let { scanModSourceDirectory(it) }
            }
        }
    }

    // Serialize scans on the main dispatcher. The repository does file I/O on Dispatchers.IO.
    private var rescanEntries = false

    fun scanModSourceDirectory(dirUri: Uri, fullScan: Boolean = false) {
        if (dirUri != modSourceDirectoryUri.value) return
        rescanEntries = rescanEntries || fullScan
        pendingScanUri = dirUri
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            _isLoading.value = true
            try {
                while (true) {
                    val current = pendingScanUri ?: break
                    pendingScanUri = null
                    isUpdatingCharacters.first { !it }
                    if (current != modSourceDirectoryUri.value) continue
                    try {
                        val fullPass = rescanEntries
                        rescanEntries = false
                        val prior = if (scannedFolder != current) withContext(Dispatchers.IO) {
                            modRepository.previousSources(current)
                        } else null
                        val mods = modRepository.scanMods(current, fullPass)
                        if (current == modSourceDirectoryUri.value) {
                            stopChecking()
                            scannedFolder = current
                            _newSources.value = ModArrivals(requireNotNull(appContext), current).update(mods, prior)
                            _scanError.value = null
                            _modsList.value = mods
                            replaceSelection(selectedMods.value)
                            _installed.update { old -> old.filterKeys { id -> mods.any { it.uri == id && it.ready } } }
                            refreshInstalled(deep = fullPass)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (current == modSourceDirectoryUri.value) {
                            _scanError.value = "Scan failed. Check access or choose your folder again."
                            Log.w("BrownLustII", "Folder scan failed", e)
                        }
                    }
                }
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun saveFileToDownloads(context: Context, file: File, relativeDestPath: String, rootDir: String): Uri? {
        val resolver = context.contentResolver
        if (relativeDestPath.startsWith("/") || relativeDestPath.split('/').any { it.isEmpty() || it == ".." || it == "." }) return null
        val finalRelativePath = File(rootDir, relativeDestPath)
        if (android.os.Build.VERSION.SDK_INT < 29) {
            val downloads = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return null
            val dest = ModEntryUtils.resolveZipEntrySafely(downloads, finalRelativePath.path) ?: return null
            dest.parentFile?.mkdirs()
            file.copyTo(dest, overwrite = true)
            return Uri.fromFile(dest)
        }

        val relativePathWithSlash = File(Environment.DIRECTORY_DOWNLOADS, finalRelativePath.parent ?: return null).path + File.separator

        val queryUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?"
        val selectionArgs = arrayOf(relativePathWithSlash, finalRelativePath.name)

        // Helper: find existing MediaStore entry for this path
        fun findExistingUri(): Uri? {
            resolver.query(queryUri, projection, selection, selectionArgs, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idColumn = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                    if (idColumn != -1) {
                        return ContentUris.withAppendedId(queryUri, cursor.getLong(idColumn))
                    }
                }
            }
            return null
        }

        // Helper: write file content to a MediaStore URI
        fun writeToUri(targetUri: Uri): Boolean {
            return try {
                resolver.openOutputStream(targetUri, "wt")?.use { outputStream ->
                    file.inputStream().use { inputStream -> inputStream.copyTo(outputStream) == file.length() }
                } ?: false
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

        // Strategy 1: Try to overwrite an existing entry directly
        findExistingUri()?.let { existingUri ->
            if (writeToUri(existingUri)) return existingUri
            return null
        }

        // Strategy 2: Insert a new entry
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, finalRelativePath.name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePathWithSlash)
        }

        try {
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                if (writeToUri(uri)) return uri
                // Clean up if write fails
                try { resolver.delete(uri, null, null) } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            // UNIQUE constraint failure from a concurrent insert — fall back to overwrite
            Log.w("MainViewModel", "MediaStore insert conflict, falling back to overwrite: ${e.message}")
            findExistingUri()?.let { existingUri ->
                if (writeToUri(existingUri)) return existingUri
            }
        }

        return null
    }

    private fun copyDirectoryToCache(
        context: Context,
        sourceDir: DocumentFile,
        destinationDir: File,
        depth: Int = 0,
        maxDepth: Int = 5
    ) {
        if (depth > maxDepth) return
        if (!destinationDir.exists()) destinationDir.mkdirs()
        sourceDir.listFiles().forEach { file ->
            val fileName = file.name ?: return@forEach
            if ('/' in fileName || '\\' in fileName || fileName == "." || fileName == "..") return@forEach
            if (file.isDirectory) {
                if (depth < maxDepth && !shouldIgnoreModEntry("$fileName/placeholder")) {
                    val subDest = File(destinationDir, fileName)
                    copyDirectoryToCache(context, file, subDest, depth + 1, maxDepth)
                }
            } else if (file.isFile && !shouldIgnoreModEntry(fileName)) {
                val destFile = File(destinationDir, fileName)
                try {
                    context.contentResolver.openInputStream(file.uri)?.use { input ->
                        destFile.outputStream().use { output -> input.copyTo(output) }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun normalizePreviewAssetName(fileName: String): String {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".skel.bytes") -> fileName.dropLast(6)
            lower.endsWith(".skel.txt") -> fileName.dropLast(4)
            lower.endsWith(".atlas.txt") -> fileName.dropLast(4)
            else -> fileName
        }
    }

    private fun isPreviewAssetFile(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".skel") ||
            lower.endsWith(".skel.bytes") ||
            lower.endsWith(".skel.txt") ||
            lower.endsWith(".json") ||
            lower.endsWith(".atlas") ||
            lower.endsWith(".atlas.txt") ||
            lower.endsWith(".png")
    }

    fun prepareAndShowPreview(context: Context, modInfo: ModInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            val tempDir = File(context.cacheDir, "spine_preview_${System.currentTimeMillis()}")
            if (!tempDir.mkdirs()) {
                return@launch
            }

            var skelPath: String? = null
            var atlasPath: String? = null

            fun copyPreviewDocDir(dir: DocumentFile, depth: Int) {
                if (depth > 5) return
                dir.listFiles().forEach { file ->
                    val rawName = file.name ?: return@forEach
                    if (file.isDirectory) {
                        if (!shouldIgnoreModEntry("$rawName/placeholder")) {
                            copyPreviewDocDir(file, depth + 1)
                        }
                    } else if (!shouldIgnoreModEntry(rawName) && isPreviewAssetFile(rawName)) {
                        val normalizedName = normalizePreviewAssetName(rawName)
                        val destFile = ModEntryUtils.resolveZipEntrySafely(tempDir, normalizedName) ?: return@forEach
                        context.contentResolver.openInputStream(file.uri)?.use { input ->
                            destFile.outputStream().use { output -> input.copyTo(output) }
                        }
                        val lowerNorm = normalizedName.lowercase()
                        if (lowerNorm.endsWith(".skel") || lowerNorm.endsWith(".json")) {
                            skelPath = destFile.absolutePath
                        } else if (lowerNorm.endsWith(".atlas")) {
                            atlasPath = destFile.absolutePath
                        }
                    }
                }
            }

            try {
                if (modInfo.pcFiles.isNotEmpty()) {
                    PcSkinFiles.stage(context, modInfo, tempDir)
                    tempDir.listFiles().orEmpty().forEach { file ->
                        when (file.extension.lowercase()) {
                            "skel", "json" -> skelPath = file.absolutePath
                            "atlas" -> atlasPath = file.absolutePath
                        }
                    }
                } else if (modInfo.isDirectory) {
                    DocumentFile.fromTreeUri(context, modInfo.uri)?.let { copyPreviewDocDir(it, 0) }
                } else {
                    context.contentResolver.openInputStream(modInfo.uri)?.use { fis ->
                        ZipInputStream(fis).use { zis ->
                            var entry = zis.nextEntry
                            while (entry != null) {
                                val fileName = entry.name.substringAfterLast('/')
                                if (!entry.isDirectory && !shouldIgnoreModEntry(entry.name) && isPreviewAssetFile(fileName)) {
                                    val normalizedName = normalizePreviewAssetName(fileName)
                                    val destFile = ModEntryUtils.resolveZipEntrySafely(tempDir, normalizedName)
                                    if (destFile != null) {
                                        destFile.outputStream().use { fos -> zis.copyTo(fos) }
                                        val lowerNorm = normalizedName.lowercase()
                                        if (lowerNorm.endsWith(".skel") || lowerNorm.endsWith(".json")) {
                                            skelPath = destFile.absolutePath
                                        } else if (lowerNorm.endsWith(".atlas")) {
                                            atlasPath = destFile.absolutePath
                                        }
                                    }
                                }
                                entry = zis.nextEntry
                            }
                        }
                    }
                }

                val sourceSkelPath = skelPath
                if (sourceSkelPath != null && atlasPath != null) {
                    val sourceSkelFile = File(sourceSkelPath)
                    val inspection = com.example.bd2modmanager.utils.SpineVersionUtils.inspectSkeleton(sourceSkelFile)
                    val previewSkelFile = if (inspection.isJson && !sourceSkelFile.name.endsWith(".json", ignoreCase = true)) {
                        val jsonAlias = File(tempDir, "${sourceSkelFile.nameWithoutExtension}.json")
                        if (!sourceSkelFile.renameTo(jsonAlias)) {
                            sourceSkelFile.copyTo(jsonAlias, overwrite = true)
                        }
                        jsonAlias
                    } else {
                        sourceSkelFile
                    }
                    val digest = previewSkelFile.bundleDigest()
                    val asset = sourceSkelFile.nameWithoutExtension.lowercase() + ".skel"
                    withContext(Dispatchers.Main) {
                        val intent = Intent(context, SpinePreviewActivity::class.java).apply {
                            // Old Spine 3.x previews can still play, but cannot be converted to 4.2.
                            if (inspection.isSpine42 || inspection.version?.startsWith("4.1.") == true) {
                                putExtra("modKey", modInfo.uri.toString())
                                putExtra("assetKey", asset)
                                putExtra("skeletonDigest", digest)
                            }
                            putExtra("skelPath", previewSkelFile.absolutePath)
                            putExtra("atlasPath", atlasPath)
                            putExtra("tempDirPath", tempDir.absolutePath)
                            putExtra("useSpine42", inspection.isSpine42)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        }
                        context.startActivity(intent)
                    }
                } else {
                    tempDir.deleteRecursively()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "No valid Spine (.skel/.json + .atlas) files found for preview.", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                tempDir.deleteRecursively()
                withContext(Dispatchers.Main) { message("Preview failed. Check the mod's animation and atlas files.") }
            }
        }
    }
}
