package app.subhop

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

/** the whole list lives in one json file. a few hundred creators is tiny. */
class Store(context: Context) {
    private val file = File(context.filesDir, "creators.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

    fun load(): List<Creator> = try {
        if (file.exists()) json.decodeFromString<List<Creator>>(file.readText()) else emptyList()
    } catch (e: Exception) { emptyList() }

    fun save(list: List<Creator>) {
        val tmp = File(file.parentFile, "creators.json.tmp")
        tmp.writeText(json.encodeToString(list))
        tmp.renameTo(file)
    }
}
