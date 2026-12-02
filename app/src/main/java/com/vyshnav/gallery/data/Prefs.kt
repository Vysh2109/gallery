package com.vyshnav.gallery.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)

    var sortField: SortField
        get() = enumOr(sp.getString("sort_field", null), SortField.DATE_TAKEN)
        set(v) = sp.edit().putString("sort_field", v.name).apply()

    var ascending: Boolean
        get() = sp.getBoolean("ascending", false)
        set(v) = sp.edit().putBoolean("ascending", v).apply()

    var filter: MediaFilter
        get() = enumOr(sp.getString("filter", null), MediaFilter.ALL)
        set(v) = sp.edit().putString("filter", v.name).apply()

    var columns: Int
        get() = sp.getInt("columns", 4).coerceIn(2, 6)
        set(v) = sp.edit().putInt("columns", v).apply()

    var albumSort: AlbumSort
        get() = enumOr(sp.getString("album_sort", null), AlbumSort.RECENT)
        set(v) = sp.edit().putString("album_sort", v.name).apply()

    var themeMode: ThemeMode
        get() = enumOr(sp.getString("theme", null), ThemeMode.SYSTEM)
        set(v) = sp.edit().putString("theme", v.name).apply()

    var pinnedAlbums: Set<Long>
        get() = longSet("pinned_albums")
        set(v) = putLongSet("pinned_albums", v)

    var excludedAlbums: Set<Long>
        get() = longSet("excluded_albums")
        set(v) = putLongSet("excluded_albums", v)

    var swipeReviewed: Set<Long>
        get() = longSet("swipe_reviewed")
        set(v) = putLongSet("swipe_reviewed", v)

    private fun longSet(key: String): Set<Long> =
        sp.getStringSet(key, emptySet())?.mapNotNull { it.toLongOrNull() }?.toSet() ?: emptySet()

    private fun putLongSet(key: String, v: Set<Long>) =
        sp.edit().putStringSet(key, v.map { it.toString() }.toSet()).apply()

    var dynamicColor: Boolean
        get() = sp.getBoolean("dynamic_color", true)
        set(v) = sp.edit().putBoolean("dynamic_color", v).apply()
}

private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
    name?.let { n -> enumValues<T>().firstOrNull { it.name == n } } ?: default
