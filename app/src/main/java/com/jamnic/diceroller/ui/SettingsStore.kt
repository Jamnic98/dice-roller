package com.jamnic.diceroller.ui

import android.content.Context
import com.jamnic.diceroller.dice.DieType

/**
 * Persists the last die-type/count selection in SharedPreferences so the app
 * reopens with the same selection ready to roll.
 */
class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Last saved selection; defaults to D6, 1 die. */
    fun load(): Pair<DieType, Int> {
        val type = runCatching {
            DieType.valueOf(prefs.getString(KEY_TYPE, DieType.D6.name) ?: DieType.D6.name)
        }.getOrDefault(DieType.D6)
        val count = prefs.getInt(KEY_COUNT, 1).coerceIn(1, 2)
        return type to count
    }

    fun save(type: DieType, count: Int) {
        prefs.edit()
            .putString(KEY_TYPE, type.name)
            .putInt(KEY_COUNT, count.coerceIn(1, 2))
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "dice_selection"
        const val KEY_TYPE = "die_type"
        const val KEY_COUNT = "die_count"
    }
}
