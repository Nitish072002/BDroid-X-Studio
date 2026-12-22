package com.example.bd2modmanager.service

import android.content.Context
import android.net.Uri
import com.example.bd2modmanager.data.model.ModInfo

/** A source is the actual ZIP or top-level folder, even for split PC packages. */
internal class ModArrivals(context: Context, folder: Uri) {
    private val store = context.getSharedPreferences("library_arrivals", Context.MODE_PRIVATE)
    private val key = "sources/" + folder
    private val unseen = "unseen/" + folder

    fun update(mods: List<ModInfo>, prior: Set<String>? = null): Set<Uri> {
        val current = mods.mapTo(linkedSetOf()) { it.sourceUri.toString() }
        val previous = store.getStringSet(key, null) ?: prior ?: current
        val pending = (store.getStringSet(unseen, null).orEmpty() + (current - previous)).intersect(current)
        store.edit().putStringSet(key, current).putStringSet(unseen, pending).apply()
        return pending.mapTo(linkedSetOf()) { Uri.parse(it) }
    }

    fun seen(source: Uri) {
        val entries = store.getStringSet(unseen, null).orEmpty()
        if (source.toString() in entries) store.edit().putStringSet(unseen, entries - source.toString()).apply()
    }
}
