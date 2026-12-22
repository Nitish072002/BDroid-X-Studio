package com.example.bd2modmanager.service

import android.content.Context
import com.example.bd2modmanager.data.model.ModInfo
import com.example.bd2modmanager.data.model.installKeys
import org.json.JSONObject

/**
 * Choices belong to the exact logical mod (including its PC part) and previewed
 * skeleton. They configure the next export. They never create an install receipt.
 */
internal class AnimationChoices(context: Context) {
    val prefs = context.applicationContext.getSharedPreferences("studio_animation_choices", Context.MODE_PRIVATE)

    private fun stored(mod: String): JSONObject? =
        prefs.getString(mod, null)?.let { JSONObject(it) }

    fun summary(mod: String): String {
        val tracks = stored(mod)?.getJSONObject("tracks") ?: return ""
        return tracks.keys().asSequence().sorted().joinToString { tracks.getString(it) }
    }

    fun reset(mod: String) = prefs.edit().remove(mod).apply()

    /** null means that the mod was replaced since the last selection. */
    fun tracks(mod: String, asset: String, digest: String): JSONObject? {
        val choice = stored(mod) ?: return JSONObject()
        return if (choice.getString("asset") == asset && choice.getString("sha256") == digest)
            choice.getJSONObject("tracks") else null
    }

    fun select(mod: String, asset: String, digest: String, base: String, track: String) {
        require(mod.isNotBlank() && asset.endsWith(".skel") && '/' !in asset && '\\' !in asset)
        require(digest.matches(Regex("[a-f0-9]{64}")))
        require(base.isNotBlank() && base.length <= 200 && base.none { it.isISOControl() })
        require(track == base || (track.startsWith(base) &&
            track.drop(base.length).matches(Regex("_?[vV][0-9]{1,4}"))))
        val next = tracks(mod, asset, digest) ?: JSONObject()
        if (track == base) next.remove(base) else next.put(base, track)
        require(next.length() <= 64)
        if (next.length() == 0) return reset(mod)
        val value = JSONObject().put("asset", asset).put("sha256", digest).put("tracks", next)
        prefs.edit().putString(mod, value.toString()).apply()
    }

    /** Snapshot once per job so all alternative Android bundles get the same choices. */
    fun plan(mods: List<ModInfo>): String {
        val result = JSONObject()
        for (mod in mods) {
            val choice = stored(mod.uri.toString()) ?: continue
            val asset = choice.getString("asset")
            require(asset in mod.installKeys()) {
                "The animation file changed. Reset choices in mod details and preview again."
            }
            require(!result.has(asset) && mods.none { it !== mod && asset in it.installKeys() }) {
                "More than one selected mod replaces $asset. Select just one for this animation."
            }
            result.put(asset, choice)
        }
        return result.toString()
    }
}
