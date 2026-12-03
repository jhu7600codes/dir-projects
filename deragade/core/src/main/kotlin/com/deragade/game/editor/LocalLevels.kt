package com.deragade.game.editor

import com.deragade.game.logic.Files

/** levels you made, one json file each */
class LocalLevels(private val files: Files) {
    private val dir = "levels"

    fun all(): List<CustomLevel> = files.list(dir).filter { it.endsWith(".json") }
        .mapNotNull { n -> files.read(dir, n)?.let { CustomLevel.fromJson(it) } }
        .sortedByDescending { it.id }

    fun load(id: String) = files.read(dir, "$id.json")?.let { CustomLevel.fromJson(it) }
    fun save(l: CustomLevel) = files.write(dir, "${l.id}.json", l.toJson())
    fun delete(id: String) = files.delete(dir, "$id.json")

    /** same level apart from the verified/online flags */
    fun sameContent(a: CustomLevel, b: CustomLevel): Boolean {
        fun strip(l: CustomLevel) = l.copy().also { it.verified = false; it.onlineId = "" }.toJson()
        return strip(a) == strip(b)
    }
}
