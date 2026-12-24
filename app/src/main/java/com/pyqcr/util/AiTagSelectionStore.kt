package com.pyqcr.util

import android.content.Context

/** Persisted queue of image URIs waiting for AI Tag (same pattern as AI Rating). */
object AiTagSelectionStore {
    private const val PREFS = "pyqcr_ai_tag_select"
    private const val KEY = "ai_tag_selected_uris"

    fun load(context: Context): Set<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet()) ?: emptySet()

    fun save(context: Context, uris: Set<String>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY, uris).apply()
    }

    fun add(context: Context, uris: Collection<String>) {
        save(context, load(context) + uris)
    }
}
