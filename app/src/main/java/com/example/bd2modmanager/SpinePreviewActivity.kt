package com.example.bd2modmanager

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.bd2modmanager.service.AnimationChoices
import androidx.activity.ComponentActivity
import java.io.File

class SpinePreviewActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var tempDir: File? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val skelPath = intent.getStringExtra("skelPath")
        val atlasPath = intent.getStringExtra("atlasPath")
        val tempDirPath = intent.getStringExtra("tempDirPath")
        val useSpine42 = intent.getBooleanExtra("useSpine42", true)

        if (tempDirPath != null) {
            tempDir = File(tempDirPath)
        }

        if (skelPath == null || atlasPath == null) {
            // Handle error, maybe show a toast and finish
            finish()
            return
        }

        webView = WebView(this)
        setContentView(webView)

        webView?.settings?.apply {
            javaScriptEnabled = true
            allowFileAccess = true
            domStorageEnabled = true
            allowFileAccessFromFileURLs = true
            allowUniversalAccessFromFileURLs = false
            blockNetworkLoads = true
        }

        // Encode paths to be safe for URL
        val encodedSkelPath = Uri.encode(skelPath)
        val encodedAtlasPath = Uri.encode(atlasPath)

        val htmlFile = if (useSpine42) "preview.html" else "preview_legacy.html"
        val page = "file:///android_asset/spine-viewer/$htmlFile"
        val mod = intent.getStringExtra("modKey")
        val asset = intent.getStringExtra("assetKey")
        val digest = intent.getStringExtra("skeletonDigest")
        val choices = AnimationChoices(this)
        var url = "$page?skel=$encodedSkelPath&atlas=$encodedAtlasPath"
        if (mod != null && asset != null && digest != null) {
            val saved = choices.tracks(mod, asset, digest)
            url += "&choices=" + Uri.encode(saved?.toString() ?: "null")
        }
        // The viewer may request a preference update for its own rig only.
        // No file paths, mod identifiers or transfer operations come from script.
        webView?.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val target = request.url
                if (request.isForMainFrame && view.url?.substringBefore('?') == page &&
                    target.scheme == "bdroid-cut" && target.host == "use" &&
                    mod != null && asset != null && digest != null) {
                    val saved = runCatching {
                        choices.select(mod, asset, digest, requireNotNull(target.getQueryParameter("base")),
                            requireNotNull(target.getQueryParameter("track")))
                    }.isSuccess
                    view.evaluateJavascript("window.studioCuts.saved($saved)", null)
                }
                return true
            }
        }
        webView?.loadUrl(url)
    }

    override fun onDestroy() {
        super.onDestroy()
        // Clean up the temporary directory
        tempDir?.let {
            if (it.exists()) {
                it.deleteRecursively()
            }
        }
        // Destroy the WebView to prevent memory leaks
        webView?.let {
            (it.parent as? android.view.ViewGroup)?.removeView(it)
            it.removeAllViews()
            it.destroy()
        }
        webView = null
    }
}
