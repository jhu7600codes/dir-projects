package app.thirdoption.world

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.worldStore by preferencesDataStore("tripl_world")
private val SAVE = stringPreferencesKey("save")

// one save slot, on the phone
object WorldSave {
    suspend fun load(context: Context): String? = context.worldStore.data.first()[SAVE]
    suspend fun save(context: Context, data: String) {
        context.worldStore.edit { it[SAVE] = data }
    }
}
