package com.example.bd2modmanager.data.repository

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.chaquo.python.Python
import com.example.bd2modmanager.data.model.ModCacheInfo
import com.example.bd2modmanager.data.model.ModDetails
import com.example.bd2modmanager.data.model.ModFileListCacheEntry
import com.example.bd2modmanager.data.model.ModInfo
import com.example.bd2modmanager.data.model.ResolutionState
import com.example.bd2modmanager.service.ModdingService
import com.example.bd2modmanager.utils.ModEntryUtils
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

class ModRepository(
    private val context: Context,
    private val characterRepository: CharacterRepository
) {

    companion object {
        // Bumped when the cached ModCacheInfo schema or resolution logic changes.
        const val MOD_CACHE_FILENAME = "mod_cache_v5.json"
        private const val MOD_FILELIST_CACHE_FILENAME = "mod_filelist_cache_v2.json"
        private const val CHARACTERS_JSON_FILENAME = "characters.json"
    }

    private fun shouldIgnoreModEntry(entryName: String?): Boolean {
        // Capture the PC marker name for resolution only. Never read its contents.
        if (entryName != null && entryName.endsWith(".modfile", true)) {
            return ModEntryUtils.shouldIgnoreModEntry(entryName.dropLast(8) + "marker.png")
        }
        return ModEntryUtils.shouldIgnoreModEntry(entryName)
    }

    private val gson = Gson()

    internal data class ScannedModCandidate(
        val uriString: String,
        val lastModified: Long,
        val name: String,
        val uri: Uri,
        val isDirectory: Boolean,
        val modDetails: ModDetails
    )

    // Use a previous Beta 9 listing if it belonged to this very tree. A brand
    // new folder with no history is a baseline, even if it has hundreds of ZIPs.
    internal fun previousSources(tree: Uri): Set<String>? {
        val keys = loadFileListCache().keys
        if (keys.isEmpty()) return null
        return keys.takeIf { entries -> entries.all { s ->
            val doc = Uri.parse(s)
            doc.authority == tree.authority && runCatching {
                DocumentsContract.getTreeDocumentId(doc) == DocumentsContract.getTreeDocumentId(tree)
            }.getOrDefault(false)
        } }
    }

    // A foreground check reads only the top-level cursor. Avoid reopening hundreds
    // of ZIPs each time the user returns from a file manager or the game.
    internal fun changed(tree: Uri, rows: List<ModInfo>): Boolean {
        val before = rows.associate { it.sourceUri to it.modifiedAt }
        val root = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED)
        val now = mutableMapOf<Uri, Long>()
        context.contentResolver.query(root, columns, null, null, null)?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(columns[0])
            val name = cursor.getColumnIndexOrThrow(columns[1])
            val type = cursor.getColumnIndexOrThrow(columns[2])
            val time = cursor.getColumnIndexOrThrow(columns[3])
            while (cursor.moveToNext()) {
                val doc = cursor.getString(id) ?: continue
                val label = cursor.getString(name) ?: continue
                if (cursor.getString(type) == DocumentsContract.Document.MIME_TYPE_DIR || label.endsWith(".zip", true))
                    now[DocumentsContract.buildDocumentUriUsingTree(tree, doc)] = cursor.getLong(time)
            }
        } ?: throw java.io.IOException("Folder unavailable")
        return now != before
    }

    suspend fun scanMods(dirUri: Uri, fullScan: Boolean = false): List<ModInfo> {
        return withContext(Dispatchers.IO) {
            val existingCache = if (fullScan) emptyMap() else loadModCache()
            val existingFileListCache = if (fullScan) emptyMap() else loadFileListCache()
            val newCache = mutableMapOf<String, ModCacheInfo>()
            val newFileListCache = mutableMapOf<String, ModFileListCacheEntry>()
            val tempModsList = mutableListOf<ModInfo>()
            val candidates = mutableListOf<ScannedModCandidate>()

            // Single ContentResolver query replaces DocumentFile.listFiles() + per-file queries.
            // DocumentFile does O(n*k) queries; this does O(1) regardless of file count.
            val treeDocId = DocumentsContract.getTreeDocumentId(dirUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(dirUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )

            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modifiedCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val documentId = cursor.getString(idCol) ?: continue
                    val displayName = cursor.getString(nameCol) ?: continue
                    val mimeType = cursor.getString(mimeCol) ?: ""
                    val lastModified = cursor.getLong(modifiedCol)

                    val isDirectory = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
                    val isZip = displayName.endsWith(".zip", ignoreCase = true)
                    if (!isDirectory && !isZip) continue

                    val fileUri = DocumentsContract.buildDocumentUriUsingTree(dirUri, documentId)
                    val uriString = fileUri.toString()
                    val modName = displayName.replace(Regex("\\.zip$", RegexOption.IGNORE_CASE), "")
                    val cachedFileList = existingFileListCache[uriString]
                    if (cachedFileList != null && lastModified > 0 && cachedFileList.name == modName && cachedFileList.lastModified == lastModified) {
                        newFileListCache[uriString] = cachedFileList
                    }

                    val cachedInfo = existingCache[uriString]

                    if (cachedInfo != null && uriString in newFileListCache && cachedInfo.lastModified == lastModified) {
                        newCache[uriString] = cachedInfo
                        tempModsList.addAll(expand(cachedInfo, fileUri, requireNotNull(cachedFileList)))
                    } else {
                        val modDetails = if (cachedFileList != null && lastModified > 0 && cachedFileList.name == modName && cachedFileList.lastModified == lastModified) {
                            ModDetails(cachedFileList.fileId, cachedFileList.fileNames)
                        } else {
                            val extracted = if (isDirectory) {
                                extractModDetailsFromDirectory(dirUri, fileUri)
                            } else {
                                extractModDetailsFromUri(fileUri)
                            }
                            newFileListCache[uriString] = ModFileListCacheEntry(
                                lastModified = lastModified,
                                name = modName,
                                isDirectory = isDirectory,
                                fileId = extracted.fileId,
                                fileNames = extracted.fileNames
                            )
                            extracted
                        }
                        candidates.add(
                            ScannedModCandidate(
                                uriString = uriString,
                                lastModified = lastModified,
                                name = modName,
                                uri = fileUri,
                                isDirectory = isDirectory,
                                modDetails = modDetails
                            )
                        )
                    }
                }
            } ?: throw java.io.IOException("Could not read this folder.")

            if (candidates.isNotEmpty()) {
                if (!Python.isStarted()) {
                    Python.start(com.chaquo.python.android.AndroidPlatform(context))
                }

                val batchPayload = JSONArray().apply {
                    candidates.forEachIndexed { index, candidate ->
                        put(JSONObject().apply {
                            put("id", index)
                            put("fileNames", JSONArray(candidate.modDetails.fileNames))
                        })
                    }
                }

                val prefs = context.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE)
                val selectedQuality = prefs.getString("selected_quality", "HD") ?: "HD"

                val (batchSuccess, batchResults) = ModdingService.resolveModBatch(
                    batchPayload.toString(),
                    context.filesDir.absolutePath,
                    selectedQuality
                ) { }

                val resultsById = mutableMapOf<Int, JSONObject>()
                if (batchSuccess && batchResults != null) {
                    for (i in 0 until batchResults.length()) {
                        val item = batchResults.optJSONObject(i) ?: continue
                        val id = item.optInt("id", -1)
                        val result = item.optJSONObject("result") ?: continue
                        if (id >= 0) resultsById[id] = result
                    }
                }

                candidates.forEachIndexed { index, candidate ->
                    val result = resultsById[index] ?: buildResolverFallback(candidate.modDetails.fileNames)
                    val cache = cacheResult(candidate, result)
                    newCache[candidate.uriString] = cache
                    tempModsList.addAll(expand(cache, candidate.uri, newFileListCache.getValue(candidate.uriString)))
                }
            }

            saveModCache(newCache)
            saveFileListCache(newFileListCache)
            tempModsList.sortedBy { it.name }
        }
    }

    internal fun cacheResult(candidate: ScannedModCandidate, result: JSONObject): ModCacheInfo {
        val parts = result.optJSONArray("parts")
        val count = parts?.length() ?: 0
        val all = if (count > 0) List(count) { requireNotNull(parts).getJSONObject(it) } else listOf(result)
        val seen = mutableSetOf<String>()
        val records = all.map { payload ->
            val state = parseResolutionState(payload)
            val target = payload.optNullableString("targetHash")
            val family = payload.optNullableString("resolvedFamilyKey")
            val files = payload.optJSONObject("pcFiles")?.let { obj ->
                obj.keys().asSequence().associateWith { obj.getString(it) }
            }.orEmpty()
            val fileNames = if (files.isEmpty()) candidate.modDetails.fileNames else files.values.toList()
            val fileId = family?.let { characterRepository.extractFileId(it) }
                ?: if (files.isNotEmpty()) fileNames.firstNotNullOfOrNull(characterRepository::extractFileId)
                else candidate.modDetails.fileId
            val best = characterRepository.findBestMatch(fileId, fileNames)
            val (character, costume, type) = when {
                state == ResolutionState.INVALID -> Triple("Needs review", "Check files", "invalid")
                state == ResolutionState.UNKNOWN -> Triple("Unknown", "Unknown", "unknown")
                best != null -> Triple(best.character, best.costume, best.type)
                else -> Triple((family ?: fileId)?.uppercase() ?: "Other",
                    if (family != null || fileId != null) "New / Unlisted" else "Other",
                    inferFallbackType(family, fileNames))
            }
            // Keep the real SAF document URI separate from a logical selection ID.
            // The first single-target mod retains its original profile ID.
            val label = family ?: target ?: "Unmatched files"
            var id = candidate.uriString
            var name = candidate.name
            if (count > 1) {
                val base = "studio-" + (family ?: target ?: "unmatched")
                var key = base
                var ordinal = 1
                while (!seen.add(key)) key = base + "-" + (++ordinal)
                id = candidate.uri.buildUpon().fragment(key).build().toString()
                name += " · " + label + if (ordinal > 1) " ($ordinal)" else ""
            }
            ModCacheInfo(uriString = id, lastModified = candidate.lastModified, name = name, character = character,
                costume = costume, type = type, targetHashedName = target, isDirectory = candidate.isDirectory,
                resolutionState = state, targetHash = target, resolvedFamilyKey = family,
                unresolvedFiles = jsonArrayToStringList(payload.optJSONArray("unresolvedFiles")),
                errorReason = payload.optNullableString("errorReason"),
                alternativeHashes = jsonArrayToStringList(payload.optJSONArray("candidateHashes")).filter { it != target },
                pcFiles = files)
        }
        return records.first().copy(siblings = records.drop(1))
    }

    internal fun expand(cached: ModCacheInfo, source: Uri, listing: ModFileListCacheEntry): List<ModInfo> =
        (listOf(cached) + cached.siblings).map { info ->
            val assets = if (info.pcFiles.isEmpty()) listing.fileNames.filterNot { it.endsWith(".modfile", true) }
                else info.pcFiles.values.toList()
            val asset = if (cached.siblings.isEmpty() && info.pcFiles.isEmpty()) listing.fileId
                else assets.firstNotNullOfOrNull(characterRepository::extractFileId)
            ModInfo(name = info.name, character = info.character, costume = info.costume, type = info.type,
                assetId = asset, modifiedAt = info.lastModified, uri = Uri.parse(info.uriString),
                targetHashedName = info.targetHashedName, isDirectory = info.isDirectory,
                resolutionState = info.resolutionState, targetHash = info.targetHash,
                resolvedFamilyKey = info.resolvedFamilyKey, unresolvedFiles = info.unresolvedFiles,
                errorReason = info.errorReason, alternativeHashes = info.alternativeHashes,
                pcFiles = info.pcFiles, assetNames = assets, sourceUri = source)
        }

    private fun getModCacheFile(): File {
        return File(context.filesDir, MOD_CACHE_FILENAME)
    }

    private fun getFileListCacheFile(): File {
        return File(context.filesDir, MOD_FILELIST_CACHE_FILENAME)
    }

    private fun loadFileListCache(): Map<String, ModFileListCacheEntry> {
        val cacheFile = getFileListCacheFile()
        if (!cacheFile.exists()) return emptyMap()
        return try {
            val json = cacheFile.readText()
            val type = object : TypeToken<Map<String, ModFileListCacheEntry>>() {}.type
            gson.fromJson(json, type) ?: emptyMap()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyMap()
        }
    }

    private fun saveFileListCache(cache: Map<String, ModFileListCacheEntry>) {
        try {
            val cacheFile = getFileListCacheFile()
            cacheFile.writeText(gson.toJson(cache))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (isNull(key)) return null
        return optString(key).ifBlank { null }
    }

    private fun loadModCache(): Map<String, ModCacheInfo> {
        val cacheFile = getModCacheFile()
        if (!cacheFile.exists()) return emptyMap()

        val charactersFile = File(context.filesDir, CHARACTERS_JSON_FILENAME)
        if (charactersFile.exists() && charactersFile.lastModified() > cacheFile.lastModified()) {
            return emptyMap()
        }

        // If the catalog index was rebuilt (game update), cached resolutions are stale.
        val indexFile = context.filesDir.listFiles { file ->
            file.name.startsWith("catalog_index_") && file.name.endsWith(".json")
        }?.maxByOrNull { it.lastModified() }
        if (indexFile != null && indexFile.lastModified() > cacheFile.lastModified()) {
            return emptyMap()
        }

        return try {
            val json = cacheFile.readText()
            val type = object : TypeToken<Map<String, ModCacheInfo>>() {}.type
            gson.fromJson(json, type) ?: emptyMap()
        } catch (e: Exception) {
            e.printStackTrace()
            emptyMap()
        }
    }

    private fun saveModCache(cache: Map<String, ModCacheInfo>) {
        try {
            val cacheFile = getModCacheFile()
            val json = gson.toJson(cache)
            cacheFile.writeText(json)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun extractModDetailsFromUri(zipUri: Uri): ModDetails {
        val fileNames = mutableListOf<String>()
        var fileId: String? = null
        try {
            context.contentResolver.openInputStream(zipUri)?.use {
                ZipInputStream(it).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory && !shouldIgnoreModEntry(entry.name)) {
                            fileNames.add(entry.name)
                            if (fileId == null) fileId = characterRepository.extractFileId(entry.name)
                        }
                        entry = zis.nextEntry
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return ModDetails(fileId, fileNames)
    }

    private fun extractModDetailsFromDirectory(treeUri: Uri, dirUri: Uri): ModDetails {
        val fileNames = mutableListOf<String>()
        var fileId: String? = null
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        fun collectRecursive(currentDirUri: Uri, relativePrefix: String, depth: Int) {
            if (depth > 5) return
            try {
                val docId = DocumentsContract.getDocumentId(currentDirUri)
                val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    while (cursor.moveToNext()) {
                        val childDocId = cursor.getString(idCol) ?: continue
                        val entryName = cursor.getString(nameCol) ?: continue
                        val mimeType = cursor.getString(mimeCol) ?: ""
                        val relativePath = if (relativePrefix.isEmpty()) entryName else "$relativePrefix/$entryName"
                        val isDir = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
                        if (isDir) {
                            if (shouldIgnoreModEntry("$relativePath/placeholder")) continue
                            val childDirUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                            collectRecursive(childDirUri, relativePath, depth + 1)
                        } else {
                            if (shouldIgnoreModEntry(relativePath)) continue
                            fileNames.add(relativePath)
                            if (fileId == null) {
                                fileId = characterRepository.extractFileId(entryName)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        collectRecursive(dirUri, "", 0)
        return ModDetails(fileId, fileNames)
    }

    private fun buildResolverFallback(fileNames: List<String>): JSONObject {
        return JSONObject().apply {
            put("resolutionState", ResolutionState.UNKNOWN.name)
            put("errorReason", "Resolver failed")
            put("unresolvedFiles", JSONArray(fileNames))
        }
    }

    private fun parseResolutionState(payload: JSONObject): ResolutionState {
        return try {
            ResolutionState.valueOf(payload.optString("resolutionState", ResolutionState.UNKNOWN.name))
        } catch (_: Exception) {
            ResolutionState.UNKNOWN
        }
    }

    private fun inferFallbackType(resolvedFamilyKey: String?, fileNames: List<String>): String {
        val hasCutsceneKey = resolvedFamilyKey?.contains("cutscene", ignoreCase = true) == true
        val hasCutsceneFile = fileNames.any { it.contains("cutscene", ignoreCase = true) }
        if (hasCutsceneKey || hasCutsceneFile) return "cutscene"

        val family = resolvedFamilyKey?.lowercase() ?: ""
        if (family.startsWith("char") ||
            family.startsWith("npc") ||
            family.startsWith("illust_") ||
            family.startsWith("specialillust")
        ) {
            return "idle"
        }
        return "misc"
    }

    private fun jsonArrayToStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = if (array.isNull(i)) "" else array.optString(i)
                if (item.isNotBlank()) add(item)
            }
        }
    }
}
