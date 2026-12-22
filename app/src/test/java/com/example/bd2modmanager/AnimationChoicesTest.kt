package com.example.bd2modmanager

import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import com.example.bd2modmanager.data.model.ModInfo
import com.example.bd2modmanager.service.AnimationChoices
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationChoicesTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val store get() = AnimationChoices(context)
    private val digest = "5".repeat(64)
    private val asset = "cutscene_char068002.skel"
    private val mod = ModInfo("Example", "Valze", "Dominant Santa", "cut",
        uri = Uri.parse("content://test/pack#studio-cutscene_char068002"),
        targetHashedName = "cut", isDirectory = false,
        pcFiles = mapOf("PC/rig.skel" to asset))
    private val key = mod.uri.toString()

    @Test fun independentCutsPersistAndResetWithoutChangingSiblings() {
        val sibling = mod.copy(uri = Uri.parse("content://test/pack#studio-different"), pcFiles = emptyMap(),
            assetNames = listOf("nested/other.skel.bytes"))
        assertEquals("{}", store.plan(listOf(mod, sibling)))
        store.select(key, asset, digest, "A_cut", "A_cut_v2")
        assertEquals("A_cut_v2", store.summary(key))
        assertEquals("", store.summary(sibling.uri.toString()))
        assertNull(store.tracks(key, asset, "8".repeat(64)))
        val first = JSONObject(store.plan(listOf(mod, sibling)))
        assertEquals(1, first.length())
        val entry = first.getJSONObject(asset)
        assertEquals(digest, entry.getString("sha256"))
        assertFalse(entry.getJSONObject("tracks").has("B_cut"))
        store.select(key, asset, digest, "B_cut", "B_cut_v2")
        store.select(key, asset, digest, "A_cut", "A_cut_v3")
        assertEquals("A_cut_v3, B_cut_v2", store.summary(key))
        store.select(key, asset, digest, "B_cut", "B_cut")
        assertEquals("A_cut_v3", store.summary(key))
        store.select(key, asset, digest, "A_cut", "A_cut")
        assertEquals("{}", store.plan(listOf(mod)))
    }

    @Test fun previewRejectsOtherFamiliesAndConflictingMods() {
        for (invalid in listOf("B_cut_v2", "A_cut_v", "A_cut_v2.exe", "A_cut_v2/other", "bulb")) {
            assertThrows(IllegalArgumentException::class.java) {
                store.select(key, asset, digest, "A_cut", invalid)
            }
        }
        store.select(key, asset, digest, "A_cut", "A_cut_v2")
        val other = mod.copy(uri = Uri.parse("content://test/second"))
        assertThrows(IllegalArgumentException::class.java) { store.plan(listOf(mod, other)) }
        assertEquals("{}", store.plan(listOf(other)))
        assertThrows(IllegalArgumentException::class.java) {
            store.plan(listOf(mod.copy(pcFiles = mapOf("PC/rig.skel" to "unrelated.skel"))))
        }
    }

    @Test fun bothViewerPagesSaveOnlyFromLocalMainFrameAndReloadTheSelection() {
        fun request(url: String, main: Boolean = true) = object : WebResourceRequest {
            override fun getUrl(): Uri = Uri.parse(url)
            override fun isForMainFrame() = main
            override fun isRedirect() = false
            override fun hasGesture() = true
            override fun getMethod() = "GET"
            override fun getRequestHeaders() = emptyMap<String,String>()
        }
        for (modern in listOf(true, false)) {
            val intent = Intent(context, SpinePreviewActivity::class.java)
                .putExtra("skelPath", "/example/spine.skel")
                .putExtra("atlasPath", "/example/spine.atlas")
                .putExtra("useSpine42", modern)
                .putExtra("modKey", key).putExtra("assetKey", asset).putExtra("skeletonDigest", digest)
            val controller = Robolectric.buildActivity(SpinePreviewActivity::class.java, intent).setup()
            val web = controller.get().findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as WebView
            val page = Uri.parse(web.url)
            assertEquals(if (modern) "preview.html" else "preview_legacy.html", page.lastPathSegment)
            val prev = JSONObject(page.getQueryParameter("choices")!!)
            assertEquals(if (modern) "" else "A_cut_v2", prev.optString("A_cut"))
            val client = web.webViewClient
            val action = "bdroid-cut://use?base=A_cut&track=A_cut_v3"
            assertTrue(client.shouldOverrideUrlLoading(web, request(action, false)))
            assertTrue(client.shouldOverrideUrlLoading(web, request("https://example.invalid/")))
            assertEquals(if (modern) "" else "A_cut_v2", store.summary(key))
            assertTrue(client.shouldOverrideUrlLoading(web, request(if (modern) action.dropLast(1)+"2" else action)))
            assertEquals(if (modern) "A_cut_v2" else "A_cut_v3", store.summary(key))
            controller.pause().stop().destroy()
        }
    }
}
