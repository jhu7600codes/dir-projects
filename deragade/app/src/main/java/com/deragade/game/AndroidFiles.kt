package com.deragade.game

import android.content.Context
import com.deragade.game.logic.Files
import java.io.File

/** custom levels live in the app's private files dir */
class AndroidFiles(ctx: Context) : Files {
    private val root = ctx.filesDir
    private fun dir(d: String) = File(root, d).apply { mkdirs() }
    private fun safe(n: String) = n.replace(Regex("[^a-zA-Z0-9_.-]"), "_")
    override fun list(dir: String) = dir(dir).list()?.sorted() ?: emptyList()
    override fun read(dir: String, name: String) = File(dir(dir), safe(name)).takeIf { it.exists() }?.readText()
    override fun write(dir: String, name: String, text: String) { File(dir(dir), safe(name)).writeText(text) }
    override fun delete(dir: String, name: String) { File(dir(dir), safe(name)).delete() }
}
