package com.example.bd2modmanager.service

import android.content.Context
import android.net.Uri
import com.example.bd2modmanager.data.model.*

/** Freeze exactly the reviewed selection (including mods hidden by the current filter). */
internal data class RestoreGroup(val target: String, val mods: List<ModInfo>) {
    val label get() = mods.first().name
}

internal data class RestoreSelection(
    val quality: String,
    val groups: List<RestoreGroup>,
    val otherMods: List<String>
) {
    val modCount = groups.sumOf { it.mods.size }

    companion object {
        fun from(
            library: List<ModInfo>, selected: Set<Uri>, quality: String,
            known: (ModInfo) -> String? = { null }
        ): RestoreSelection? {
            if (selected.isEmpty()) return null
            val byUri = library.associateBy { it.uri }
            val chosen = selected.map { byUri[it]?.takeIf { mod -> mod.ready } ?: return null }
            fun target(mod: ModInfo) = known(mod) ?: requireNotNull(mod.targetHash)
            val grouped = chosen.groupBy(::target)
            val others = library.filter { it.ready && it.uri !in selected && target(it) in grouped }
            return RestoreSelection(quality, grouped.map { RestoreGroup(it.key, it.value) }, others.map { it.name })
        }
    }
}

/**
 * A repack can use an alternate bundle. Remember only a successful install's
 * actual destination, scoped to the source document, revision and catalog family.
 * Previous Studio versions have no history and use their normal restore target.
 */
internal class InstalledTargets(context: Context, quality: String) {
    private val family = if (quality == "SD") "sd" else "hd"
    private val prefs = context.getSharedPreferences("verified_restore_targets", Context.MODE_PRIVATE)
    private fun key(mod: ModInfo) = family + "/" + mod.uri
    private fun revision(mod: ModInfo) = "${mod.modifiedAt}/${mod.targetHash}/"

    fun record(jobs: List<InstallJob>) {
        val editor = prefs.edit()
        for (job in jobs) {
            val finished = job.status as? JobStatus.Finished ?: continue
            val target = checkedBundlePath(finished.relativePath).substringBefore('/')
            for (mod in job.job.modsToInstall) {
                if (target == mod.targetHash) editor.remove(key(mod))
                else editor.putString(key(mod), revision(mod) + target)
            }
        }
        editor.apply()
    }

    fun remember(target: String, mods: List<ModInfo>) {
        val editor = prefs.edit()
        for (mod in mods) {
            if (target == mod.targetHash) editor.remove(key(mod))
            else editor.putString(key(mod), revision(mod) + target)
        }
        editor.apply()
    }

    fun known(mod: ModInfo): String? {
        val value = prefs.getString(key(mod), null) ?: return null
        val prefix = revision(mod)
        if (!value.startsWith(prefix)) return null
        return value.substring(prefix.length).takeIf { it.isNotBlank() && '/' !in it }
    }
}

internal data class RestoreCounts(
    val restored: Int = 0, val original: Int = 0, val missing: Int = 0,
    val failures: List<String> = emptyList(), val verified: Set<Uri> = emptySet()
) {
    val processed get() = restored + original + missing + failures.size
    fun summary() = "$restored restored · $original already original · $missing not cached · ${failures.size} failed"
}

internal sealed class SelectionRestoreState {
    object Idle : SelectionRestoreState()
    data class Confirm(val plan: RestoreSelection) : SelectionRestoreState()
    data class Active(
        val plan: RestoreSelection, val counts: RestoreCounts = RestoreCounts(),
        val phase: String = "Connecting to Shizuku…", val current: String = ""
    ) : SelectionRestoreState()
    data class Done(
        val plan: RestoreSelection, val counts: RestoreCounts,
        val issue: String? = null, val stopped: Boolean = false
    ) : SelectionRestoreState() {
        val remaining get() = plan.groups.size - counts.processed
        val complete get() = remaining == 0 && issue == null && counts.failures.isEmpty() && !stopped
    }
}
