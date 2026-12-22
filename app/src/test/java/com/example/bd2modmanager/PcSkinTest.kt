package com.example.bd2modmanager

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.data.repository.CharacterRepository
import com.example.bd2modmanager.data.repository.ModRepository
import com.example.bd2modmanager.service.RestoreSelection
import com.example.bd2modmanager.utils.PcSkinFiles
import com.google.gson.Gson
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PcSkinTest {
    @get:Rule val temp = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private val staging by lazy { temp.newFolder("stage") }
    private val source by lazy { temp.newFile("Liatris.zip") }
    private val pc = mapOf("PC/Neon.skel" to "char001206.skel", "PC/Neon.atlas" to "char001206.atlas",
        "PC/Textures/page.png" to "char001206.png")
    private val content = mapOf("PC/Neon.skel" to "skeleton", "PC/Neon.atlas" to "Textures\\page.png\r\nsize: 32,32\r\nbody\r\n",
        "PC/Textures/page.png" to "standing", "PC/Cut/cutscene_char001206.png" to "cutscene",
        "PC/char001206.modfile" to "marker", "PC/preview.png" to "preview")
    private fun zip(items: Map<String,String> = content) {
        ZipOutputStream(source.outputStream()).use { zip ->
            for ((path, bytes) in items) {
                zip.putNextEntry(ZipEntry(path.replace('/', '\\')))
                zip.write(bytes.toByteArray())
                zip.closeEntry()
            }
        }
    }
    private fun mod() = ModInfo("Liatris","Liatris","Neon Stalker","idle", uri = Uri.fromFile(source),
        targetHashedName = "standing",isDirectory = false, resolutionState=ResolutionState.KNOWN,pcFiles=pc)
    private fun assertStaged() {
        assertEquals(pc.values.toSet(), staging.list()!!.toSet())
        assertEquals("standing", File(staging,"char001206.png").readText())
        assertEquals("skeleton", File(staging,"char001206.skel").readText())
        assertEquals("char001206.png\nsize: 32,32\nbody\n", File(staging,"char001206.atlas").readText())
    }

    @Test fun scannerOutputSurvivesCacheAndRestoresIndependently() {
        val json = JSONObject(javaClass.getResourceAsStream("/pc-liatris.json")!!.bufferedReader().use { it.readText() })
        val files = json.getJSONArray("files")
        val list = (0 until files.length()).map { files.getString(it) }
        val listing = ModFileListCacheEntry(42,"Neon",false,"char001206",list)
        val repo = ModRepository(context, CharacterRepository(context))
        val uri = Uri.fromFile(source)
        val input = ModRepository.ScannedModCandidate(uri.toString(),42,"Neon",uri,false,ModDetails("char001206",list))
        val saved = repo.cacheResult(input, json.getJSONObject("result"))
        val cached = Gson().fromJson(Gson().toJson(saved),ModCacheInfo::class.java)
        val loaded = repo.expand(cached,uri,listing)
        assertEquals(2,loaded.size)
        assertTrue(loaded.all { it.sourceUri == uri && it.ready })
        assertNotEquals(loaded.first().uri,loaded.last().uri)
        assertEquals(setOf("standing","cut"),loaded.map { it.targetHash }.toSet())
        val wardrobe = Wardrobe.read(context)
        assertEquals(setOf(Kind.STAND,Kind.CUT),loaded.map { wardrobe.identify(it).kind }.toSet())
        assertTrue(loaded.all { wardrobe.identify(it).outfit?.id == "001206" })
        val idle = loaded.single { it.targetHash == "standing" }
        val restore = RestoreSelection.from(loaded,setOf(idle.uri),"FHD")!!
        assertEquals("standing",restore.groups.single().target)
        assertTrue(restore.otherMods.isEmpty())
        zip()
        val before = source.readBytes()
        PcSkinFiles.stage(context,idle,staging)
        assertStaged()
        assertArrayEquals(before,source.readBytes())
    }

    @Test fun inspectionReadStagingPreservesNestedOrdinaryArchives() {
        zip()
        val original = source.readBytes()
        val normal = mod().copy(pcFiles = emptyMap(), assetNames = listOf("PC/Neon.atlas","PC/Textures/page.png"))
        PcSkinFiles.forInspection(context,normal,staging) { true }
        assertEquals("standing",File(staging,"PC/Textures/page.png").readText())
        assertEquals(content["PC/Neon.atlas"],File(staging,"PC/Neon.atlas").readText())
        assertArrayEquals(original,source.readBytes())
        assertThrows(IllegalArgumentException::class.java) {
            PcSkinFiles.forInspection(context,normal.copy(assetNames=listOf("../host.png")),staging) { true }
        }
    }

    @Test fun missingAssetAndDanglingAtlasPageAreRejected() {
        zip(content - "PC/Textures/page.png")
        assertTrue(runCatching { PcSkinFiles.stage(context,mod(),staging) }.exceptionOrNull()?.message.orEmpty().contains("Missing"))
        zip(content + ("PC/Neon.atlas" to "missing.png\nsize: 128,128\n"))
        assertTrue(runCatching { PcSkinFiles.stage(context,mod(),staging) }.exceptionOrNull()?.message.orEmpty().contains("atlas page"))
    }

    @Test fun duplicateNamesAndUnsafePathsAreNeverStaged() {
        for (mapping in listOf(mapOf("../escape.png" to "ok.png"),mapOf("pic.png" to "../escape.png"),
            mapOf("page.png" to "texture.png", "other.png" to "TEXTURE.png"),
            mapOf("plugin.dll" to "char001206.png"))) {
            val bad = mod().copy(pcFiles=mapping)
            assertTrue(runCatching { PcSkinFiles.stage(context,bad,staging) }.isFailure)
        }
        assertTrue(staging.list()!!.isEmpty())
        assertFalse(temp.root.resolve("escape.png").exists())
    }

    @Test fun nestedFolderReadsOnlyTheChosenDocumentAndSelectedPages() {
        val tree = Uri.parse("content://pc.test/tree/Mods")
        val skin = DocumentsContract.buildDocumentUriUsingTree(tree,"Neon")
        val opened = mutableSetOf<String>()
        val provider = object : ContentProvider() {
            override fun onCreate() = true
            override fun query(uri: Uri, projection: Array<out String>?, where: String?, args: Array<out String>?,
                               sort: String?): MatrixCursor {
                val parent = DocumentsContract.getDocumentId(uri)
                val cols = requireNotNull(projection)
                check(parent == "Neon" || parent == "Neon/PC" || parent == "Neon/PC/Textures")
                val prefix = parent.removePrefix("Neon").trimStart('/').let { if (it.isEmpty()) "" else "$it/" }
                return MatrixCursor(cols).apply {
                    for (child in content.keys.filter { it.startsWith(prefix) }.map {
                        it.removePrefix(prefix).substringBefore('/')
                    }.distinct()) addRow(cols.map {
                        when (it) {
                            Document.COLUMN_DISPLAY_NAME -> child
                            Document.COLUMN_DOCUMENT_ID -> "$parent/$child"
                            Document.COLUMN_MIME_TYPE -> if (prefix + child in content) "application/octet-stream"
                                else Document.MIME_TYPE_DIR
                            else -> null
                        }
                    })
                }
            }
            override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
                val path = DocumentsContract.getDocumentId(uri).removePrefix("Neon/")
                opened.add(path)
                val f = temp.newFile()
                f.writeText(content.getValue(path))
                return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            }
            override fun getType(uri: Uri) = "application/octet-stream"
            override fun delete(uri: Uri, where: String?, args: Array<out String>?) = 0
            override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<out String>?) = 0
            override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        }
        provider.attachInfo(context,android.content.pm.ProviderInfo().apply {
            authority="pc.test"; grantUriPermissions=true; exported=true
        })
        ShadowContentResolver.registerProviderInternal("pc.test",provider)
        PcSkinFiles.stage(context,mod().copy(sourceUri=skin,isDirectory=true),staging)
        assertEquals(pc.keys,opened)
        assertStaged()
        val scratch = temp.newFolder()
        PcSkinFiles.forInspection(context,mod().copy(sourceUri=skin,isDirectory=true),scratch) { true }
        assertEquals(File(staging,"char001206.atlas").readText(),File(scratch,"char001206.atlas").readText())
        assertEquals(pc.keys,opened)
    }
}
