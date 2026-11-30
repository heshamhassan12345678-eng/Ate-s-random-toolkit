package com.accessibilitygiver

import android.content.ComponentName
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One change the user made: which services were turned on or off. */
data class ActionRecord(
    val id: Long,
    val time: Long,
    val enable: Boolean,
    val appLabels: List<String>,
    /** Only the services whose state actually changed, so undo restores exactly that. */
    val services: List<ComponentName>,
    val undone: Boolean = false,
) {
    val summary: String
        get() {
            val verb = if (enable) "Turned on" else "Turned off"
            val target = if (appLabels.size == 1) appLabels.first() else "${appLabels.size} apps"
            return "$verb $target"
        }
}

/** Settings and the saved action list, kept in SharedPreferences. */
class AppPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    init {
        // Left over from the old one-time "grant all" warning, which was removed.
        prefs.edit().remove("grant_all_warning_accepted").apply()
    }

    /** Ask before turning accessibility on or off. On by default. */
    var confirmChanges: Boolean
        get() = prefs.getBoolean(KEY_CONFIRM, true)
        set(value) = prefs.edit().putBoolean(KEY_CONFIRM, value).apply()

    /** Newest first. */
    fun loadActions(): List<ActionRecord> = runCatching {
        val json = JSONArray(prefs.getString(KEY_ACTIONS, "[]") ?: "[]")
        List(json.length()) { json.getJSONObject(it).toRecord() }
    }.getOrDefault(emptyList())

    fun saveActions(actions: List<ActionRecord>) {
        val json = JSONArray()
        actions.take(MAX_ACTIONS).forEach { json.put(it.toJson()) }
        prefs.edit().putString(KEY_ACTIONS, json.toString()).apply()
    }

    private fun ActionRecord.toJson() = JSONObject()
        .put("id", id)
        .put("time", time)
        .put("enable", enable)
        .put("labels", JSONArray(appLabels))
        .put("services", JSONArray(services.map { it.flattenToString() }))
        .put("undone", undone)

    private fun JSONObject.toRecord(): ActionRecord {
        val labels = getJSONArray("labels")
        val services = getJSONArray("services")
        return ActionRecord(
            id = getLong("id"),
            time = getLong("time"),
            enable = getBoolean("enable"),
            appLabels = List(labels.length()) { labels.getString(it) },
            services = List(services.length()) { services.getString(it) }
                .mapNotNull { ComponentName.unflattenFromString(it) },
            undone = optBoolean("undone", false),
        )
    }

    private companion object {
        const val NAME = "accessibility_giver"
        const val KEY_CONFIRM = "confirm_changes"
        const val KEY_ACTIONS = "actions"
        const val MAX_ACTIONS = 200
    }
}
