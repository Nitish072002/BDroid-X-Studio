package com.example.bd2modmanager

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.lifecycle.SavedStateHandle
import com.example.bd2modmanager.data.model.*
import com.example.bd2modmanager.data.repository.ModRepository
import com.example.bd2modmanager.ui.viewmodel.MainViewModel
import com.google.gson.Gson
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowToast

/** Exercise the real Android repository and preferences against a local documents provider.
 * Seed known Android scan results so that these tests do not require Python, ARM64 JNI or a game. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class LibraryFlowTest {
    private val tree = Uri.parse("content://studio.test/tree/mods")
    private val file = DocumentsContract.buildDocumentUriUsingTree(tree, "file")
    private val external = Uri.parse("content://studio.test/document/source")
    private val state = SavedStateHandle()
    private val vm = MainViewModel(state)
    private val context: Context get() = RuntimeEnvironment.getApplication()
    @Volatile private var present = true
    @Volatile private var writes = 0

    private val provider = object : ContentProvider() {
        override fun onCreate() = true
        override fun query(uri: Uri, projection: Array<out String>?, where: String?,
                           args: Array<out String>?, sort: String?): MatrixCursor {
            val cols = projection ?: arrayOf(Document.COLUMN_DOCUMENT_ID)
            return MatrixCursor(cols).apply {
                if (present || uri == external) addRow(cols.map {
                    when (it) {
                        Document.COLUMN_DOCUMENT_ID -> "file"
                        Document.COLUMN_DISPLAY_NAME -> "Eclipse.zip"
                        Document.COLUMN_MIME_TYPE -> "application/zip"
                        Document.COLUMN_LAST_MODIFIED -> 42L
                        else -> null
                    }
                })
            }
        }
        override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
            if (method != "android:createDocument") return null
            writes++
            present = true
            return Bundle().apply { putParcelable("uri", file) }
        }
        override fun getType(uri: Uri) = "application/zip"
        override fun delete(uri: Uri, where: String?, args: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<out String>?) = 0
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    }

    @Before fun setup() {
        provider.attachInfo(context, android.content.pm.ProviderInfo().apply {
            authority = "studio.test"
            grantUriPermissions = true
            exported = true
        })
        ShadowContentResolver.registerProviderInternal("studio.test", provider)
        vm.initialize(context)
        state["mod_source_dir_uri"] = tree
        val key = file.toString()
        val cached = ModCacheInfo(key, 42L, "Eclipse", "Eclipse", "Dimension Witch", "idle", "sample",
            false, ResolutionState.KNOWN, resolvedFamilyKey = "char000701")
        val list = ModFileListCacheEntry(42L, "Eclipse", false, "char000701", listOf("char000701.png"))
        context.filesDir.resolve(ModRepository.MOD_CACHE_FILENAME).writeText(Gson().toJson(mapOf(key to cached)))
        context.filesDir.resolve("mod_filelist_cache_v2.json").writeText(Gson().toJson(mapOf(key to list)))
    }

    private fun finish() {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!vm.isLoading.value && !vm.importing.value) {
                assertNull(vm.scanError.value)
                return
            }
            Thread.sleep(10)
        }
        fail("Timed out waiting for provider")
    }

    @Test fun cacheSelectionAndProfileStorage() {
        vm.scanModSourceDirectory(tree)
        finish()
        assertEquals("char000701", vm.modsList.value.single().assetId)
        vm.toggleModSelection(file)
        vm.saveProfile("Favorites")
        val prefs = context.getSharedPreferences("studio_profiles", Context.MODE_PRIVATE)
        val snapshot = Gson().fromJson(prefs.getString(tree.toString(), null), Array<Profile>::class.java).single()
        assertEquals("Favorites", snapshot.name)
        assertEquals(listOf(file.toString()), snapshot.mods)
        vm.scanModSourceDirectory(tree)
        finish()
        assertEquals(setOf(file), vm.selectedMods.value)
        vm.replaceSelection(emptyList())
        vm.applyProfile(snapshot)
        assertEquals(setOf(file), vm.selectedMods.value)
        present = false
        vm.scanModSourceDirectory(tree)
        finish()
        assertTrue(vm.selectedMods.value.isEmpty())
        assertTrue(snapshot.available(vm.modsList.value).isEmpty())
        vm.removeProfile(snapshot)
        assertEquals("[]", prefs.getString(tree.toString(), null))
    }

    @Test fun returningToTheAppDetectsANewSourceOnlyOnce() {
        present = false
        vm.scanModSourceDirectory(tree)
        finish()
        assertTrue(vm.newSources.value.isEmpty())
        setup()
        present = true
        vm.onForeground()
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (vm.newSources.value == setOf(file) && !vm.isLoading.value) {
                val added = vm.modsList.value.single()
                vm.scanModSourceDirectory(tree)
                finish()
                assertEquals(setOf(file),vm.newSources.value)
                vm.markSeen(added)
                vm.scanModSourceDirectory(tree)
                finish()
                assertTrue(vm.newSources.value.isEmpty())
                return
            }
            Thread.sleep(10)
        }
        fail("No arrival after returning to the library")
    }

    @Test fun importAndRefuseDuplicate() {
        present = false
        val archive = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use {
                it.putNextEntry(ZipEntry("char000701.png"))
                it.write(byteArrayOf(1, 2, 3))
                it.closeEntry()
            }
        }.toByteArray()
        val sink = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerInputStream(external, archive.inputStream())
        shadowOf(context.contentResolver).registerOutputStream(file, sink)
        vm.importZip(external)
        finish()
        assertEquals(ShadowToast.getTextOfLatestToast(), 1, writes)
        assertArrayEquals(archive, sink.toByteArray())
        assertEquals("Eclipse", vm.modsList.value.single().name)
        vm.importZip(external)
        finish()
        assertEquals("This name is already in your mods folder.", ShadowToast.getTextOfLatestToast())
        assertEquals(1, writes)
        assertArrayEquals(archive, sink.toByteArray())
    }
}
