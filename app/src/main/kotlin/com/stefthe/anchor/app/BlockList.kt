package com.stefthe.anchor.app

import android.content.Context
import android.content.Intent

data class AppEntry(
    val packageName: String,
    val label: String,
)

/** Searchable multi-select over [apps]. Pure state; persist [selected] through [BlockListStore]. */
class BlockListSelection(
    apps: List<AppEntry>,
    initiallySelected: Set<String> = emptySet(),
) {
    private val all = apps.sortedBy { it.label.lowercase() }
    private val picked = initiallySelected.toMutableSet()

    val selected: Set<String> get() = picked.toSet()

    fun isSelected(packageName: String): Boolean = packageName in picked

    fun toggle(packageName: String) {
        if (!picked.remove(packageName)) picked.add(packageName)
    }

    /** Apps whose label or package contains [query] (case-insensitive); everything if blank. */
    fun filter(query: String): List<AppEntry> {
        val q = query.trim()
        return if (q.isEmpty()) all else all.filter { it.label.contains(q, true) || it.packageName.contains(q, true) }
    }
}

/** Persists the set of blocked package names in private app preferences. */
class BlockListStore(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(): Set<String> = prefs.getStringSet(KEY, emptySet()).orEmpty().toSet()

    fun save(packages: Set<String>) {
        prefs.edit().putStringSet(KEY, packages.toSet()).apply()
    }

    private companion object {
        const val FILE = "block_list"
        const val KEY = "packages"
    }
}

/** Launchable apps, found with a launcher-intent query (see the manifest `<queries>`), excluding Anchor itself. */
class InstalledApps(
    private val context: Context,
) {
    fun list(): List<AppEntry> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm
            .queryIntentActivities(intent, 0)
            .map { AppEntry(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
    }
}
