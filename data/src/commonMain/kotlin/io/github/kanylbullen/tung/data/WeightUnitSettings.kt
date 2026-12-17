package io.github.kanylbullen.tung.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.kanylbullen.tung.core.WeightUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The unit weights are shown and typed in, kilograms or pounds (Settings →
 * Training), under `weight_unit` in the `settings` DataStore. Not synced:
 * each device keeps its own. Only display: every weight is stored and synced
 * in kilograms. Kilograms, the default, are stored as no key.
 */
class WeightUnitSettings(private val store: DataStore<Preferences>) {

    val unit: Flow<WeightUnit> =
        store.data.map { prefs -> WeightUnit.fromKey(prefs[KEY]) }.distinctUntilChanged()

    suspend fun current(): WeightUnit = unit.first()

    suspend fun set(value: WeightUnit) {
        store.edit { prefs -> if (value == WeightUnit.KG) prefs.remove(KEY) else prefs[KEY] = value.key }
    }

    companion object {
        internal val KEY = stringPreferencesKey("weight_unit")
    }
}
