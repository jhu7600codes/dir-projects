package app.thirdoption.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("custom_cards")
private val KEY = stringPreferencesKey("cards")

// cards you made yourself, kept on the phone. one card per line, fields split by tabs.
class CustomStore(private val context: Context) {

    val cards: Flow<List<ThirdCard>> = context.store.data.map { decode(it[KEY].orEmpty()) }

    suspend fun add(a: String, b: String, third: String) {
        context.store.edit { prefs ->
            val list = decode(prefs[KEY].orEmpty()) +
                ThirdCard("c_${System.currentTimeMillis()}", listOf(clean(a), clean(b)), clean(third), YOURS)
            prefs[KEY] = encode(list)
        }
    }

    suspend fun remove(id: String) {
        context.store.edit { prefs ->
            prefs[KEY] = encode(decode(prefs[KEY].orEmpty()).filterNot { it.id == id })
        }
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ').trim().lowercase()

    private fun encode(list: List<ThirdCard>) =
        list.joinToString("\n") { listOf(it.id, it.normals[0], it.normals[1], it.third).joinToString("\t") }

    private fun decode(raw: String): List<ThirdCard> = raw.lines().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size == 4) ThirdCard(p[0], listOf(p[1], p[2]), p[3], YOURS) else null
    }
}
