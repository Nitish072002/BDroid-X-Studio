package com.example.bd2modmanager.data.model

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import java.util.Locale

/** Local display data from BD2ModManager by bruhnn. Never used for repack resolution. */
data class Outfit(
    val ids: List<String>, val name: String, val costume: String, val date: String,
    val element: String, val gender: String, val collab: Boolean, val npc: String,
    val dating: List<Int>, val aliases: List<String>
) {
    val id get() = ids.first()
    val title get() = "$name · $costume"
}

enum class Kind(val label: String) {
    CUT("Cutscene"), STAND("Standing"), SCENE("Scene"), DATE("Dating"),
    NPC("NPC"), GAME("Minigame"), OTHER("Other")
}

val ModInfo.ready: Boolean get() = resolutionState == ResolutionState.KNOWN && !targetHash.isNullOrBlank()
private val charPattern = Regex("""(?:char|cutscene)_?(\d{6})(?!\d)""")
private val datingPattern = Regex("""(?:illust_?)?dating_?(\d+)""")
private val npcPattern = Regex("""npc_?(\d+)""")
private val authorTag = Regex("""^\[([^]]{1,45})]""")
private val authorBy = Regex("""(?:^|\s)by\s+([^\[\]()]+)""", RegexOption.IGNORE_CASE)
private val words = Regex("""\s+""")
private fun String.key() = lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
private fun pairKey(name: String, costume: String) = name.key() + "|" + costume.key()

class Wardrobe(val outfits: List<Outfit>) {
    private val codes = outfits.flatMap { o -> o.ids.map { it to o } }.toMap()
    private val dates = outfits.flatMap { o -> o.dating.map { it to o } }.toMap()
    private val npcs = outfits.filter { it.npc.isNotBlank() }.associateBy { it.npc }
    private val names = outfits.groupBy { pairKey(it.name, it.costume) }
    fun identify(mod: ModInfo): Entry {
        val stem = (mod.resolvedFamilyKey.orEmpty() + " " + mod.assetId.orEmpty()).lowercase(Locale.ROOT)
        val date = datingPattern.find(stem)?.groupValues?.get(1)?.toIntOrNull()
        val npc = npcPattern.find(stem)?.groupValues?.get(1)
        val code = charPattern.find(stem)?.groupValues?.get(1)
        val outfit = date?.let { dates[it] } ?: npc?.let { npcs[it] } ?: code?.let { codes[it] }
            ?: names[pairKey(mod.character, mod.costume)]?.singleOrNull()
        val type = mod.type.lowercase(Locale.ROOT)
        val kind = when {
            "cutscene" in stem || type == "cutscene" -> Kind.CUT
            date != null || type == "dating" -> Kind.DATE
            npc != null || type == "npc" -> Kind.NPC
            "rhythm" in stem || "minigame" in stem || type == "minigame" -> Kind.GAME
            "illust_special" in stem || "specialillust" in stem || "storypack" in stem ||
                "illust_talk" in stem || type == "scene" -> Kind.SCENE
            code != null || type in listOf("idle", "standing") -> Kind.STAND
            else -> Kind.OTHER
        }
        val author = authorBy.find(mod.name)?.groupValues?.get(1)?.trim()
            ?: authorTag.find(mod.name)?.groupValues?.get(1)?.trim()
                ?.takeUnless { it.lowercase() in listOf("cut","idle","standing","cutscene","public","swap","dating") }
        return Entry(mod, outfit, kind, author.orEmpty())
    }

    companion object {
        fun read(context: Context) = context.assets.open("studio/wardrobe.json").bufferedReader().use {
            Wardrobe(Gson().fromJson(it, Array<Outfit>::class.java).toList())
        }
    }
}

data class Entry(val mod: ModInfo, val outfit: Outfit?, val kind: Kind, val author: String) {
    val uri get() = mod.uri
    val title get() = outfit?.title ?: listOf(mod.character, mod.costume).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    fun matches(query: String): Boolean {
        if (query.isBlank()) return true
        val lookup = listOf(mod.name, author, title, mod.character, mod.costume, kind.label, mod.type,
            mod.resolvedFamilyKey, mod.assetId, mod.targetHash, outfit?.aliases?.joinToString(" "))
            .filterNotNull().joinToString(" ")
        return query.trim().split(words).all { part ->
            val value = part.substringAfter(':')
            when (part.substringBefore(':', "").lowercase()) {
                "author" -> author.contains(value, true)
                "character", "char" -> (outfit?.name ?: mod.character).contains(value, true)
                "mod" -> mod.name.contains(value, true)
                "type" -> kind.label.contains(value, true) || mod.type.equals(value, true)
                "costume" -> (outfit?.costume ?: mod.costume).contains(value, true)
                else -> lookup.contains(part, true)
            }
        }
    }
}

data class Rack(val outfit: Outfit, val items: List<Entry>) {
    fun matches(query: String): Boolean {
        if (query.isBlank()) return true
        val s = (outfit.aliases + outfit.ids + outfit.title + outfit.element).joinToString(" ")
        return query.trim().split(words).all { s.contains(it, true) } || items.any { it.matches(query) }
    }
}

fun visibleEntries(entries: List<Entry>, selected: Set<Uri>, query: String, kind: String,
                   status: String, sort: String, arrivals: Set<Uri> = emptySet(),
                   installed: Set<Uri> = emptySet()): List<Entry> {
    val matches = entries.filter { e ->
        (kind == "All" || kind == e.kind.label) && when (status) {
            "New" -> e.mod.sourceUri in arrivals
            "Installed" -> e.mod.ready && e.uri in installed
            "Selected" -> e.uri in selected
            "Unselected" -> e.uri !in selected && e.mod.ready
            "Ready" -> e.mod.ready
            "Needs review" -> !e.mod.ready
            else -> true
        } && e.matches(query)
    }
    return when (sort) {
        "Character" -> matches.sortedBy { it.title.lowercase() }
        "Modified" -> matches.sortedByDescending { it.mod.modifiedAt }
        "Target" -> matches.sortedBy { it.mod.targetHash ?: "~" }
        "Author" -> matches.sortedBy { it.author.lowercase().ifBlank { "~" } }
        else -> matches.sortedBy { it.mod.name.lowercase() }
    }
}

fun visibleRacks(racks: List<Rack>, query: String, availability: String, element: String,
                 gender: String, collab: Boolean, kind: String, sort: String): List<Rack> {
    val matches = racks.filter { r ->
        (element == "All" || r.outfit.element.equals(element, true)) &&
        (gender == "All" || r.outfit.gender.equals(gender, true)) &&
        (!collab || r.outfit.collab) &&
        (kind == "All" || r.items.any { it.kind.label == kind }) &&
        when (availability) {
            "With mods" -> r.items.isNotEmpty()
            "No mods" -> r.items.isEmpty()
            else -> true
        } && r.matches(query)
    }
    return when (sort) {
        "Name" -> matches.sortedBy { it.outfit.title.lowercase() }
        "Newest" -> matches.sortedByDescending { it.outfit.date }
        "Oldest" -> matches.sortedBy { it.outfit.date }
        else -> matches.sortedWith(compareByDescending<Rack> { it.items.size }.thenBy { it.outfit.name })
    }
}

data class Profile(val name: String, val mods: List<String>) {
    fun available(all: List<ModInfo>): List<Uri> {
        val active = all.filter { it.ready }.associateBy { it.uri.toString() }
        return mods.mapNotNull { active[it]?.uri }.distinct()
    }
}
