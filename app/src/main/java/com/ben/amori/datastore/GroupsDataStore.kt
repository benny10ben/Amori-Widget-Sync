package com.ben.amori.datastore

import android.content.Context
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import com.ben.amori.model.Group
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("groups_prefs")

class GroupsDataStore(private val context: Context, private val userId: String) {
    private val gson = Gson()
    private val GROUPS_KEY = stringPreferencesKey("groups_list_$userId")

    suspend fun saveGroups(groups: List<Group>) {
        val json = gson.toJson(groups)
        context.dataStore.edit { prefs ->
            prefs[GROUPS_KEY] = json
        }
    }

    val groupsFlow: Flow<List<Group>> = context.dataStore.data.map { prefs ->
        val json = prefs[GROUPS_KEY] ?: "[]"
        val type = object : TypeToken<List<Group>>() {}.type
        gson.fromJson(json, type)
    }
}
