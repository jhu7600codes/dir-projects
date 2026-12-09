package app.subhop

import java.io.BufferedInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * reads google takeout's youtube subscriptions. takes the csv itself or the whole takeout zip.
 * the columns are channel id, channel url, channel title, but the header is translated in other
 * languages, so columns are found by what's in them, not by name.
 */
object Takeout {
    private val CHANNEL_ID = Regex("^UC[A-Za-z0-9_-]{22}$")

    fun read(input: InputStream): List<Creator> {
        val buf = BufferedInputStream(input)
        buf.mark(4)
        val head = ByteArray(2)
        val n = buf.read(head)
        buf.reset()
        if (n == 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) return readZip(buf)
        return parseCsv(buf.readBytes().toString(Charsets.UTF_8))
    }

    private fun readZip(input: InputStream): List<Creator> {
        // takeout names the file in your language (subscriptions.csv, подписки.csv...),
        // so read every csv and keep the one that actually has channels in it
        var best = emptyList<Creator>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.isDirectory || !e.name.endsWith(".csv", true)) continue
                val found = parseCsv(zip.readBytes().toString(Charsets.UTF_8))
                val preferred = e.name.contains("subscri", true) || e.name.contains("подпис", true)
                if (found.size > best.size || (preferred && found.isNotEmpty())) best = found
                if (preferred && found.isNotEmpty()) break
            }
        }
        return best
    }

    fun parseCsv(text: String): List<Creator> {
        val out = LinkedHashMap<String, Creator>()
        for (row in csvRows(text.removePrefix("﻿"))) {
            val id = row.firstOrNull { CHANNEL_ID.matches(it.trim()) }?.trim() ?: continue
            val url = row.firstOrNull { it.contains("youtube.com", true) }?.trim()
                ?: "https://www.youtube.com/channel/$id"
            val title = row.lastOrNull { it.isNotBlank() && it.trim() != id && it.trim() != url }?.trim() ?: id
            out[id] = Creator(id = id, title = title, ytUrl = url.replace("http://", "https://"))
        }
        return out.values.toList()
    }

    /** small rfc 4180 reader: quotes, doubled quotes, commas and newlines inside quotes */
    fun csvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else quoted = false
                } else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(cell.toString()); cell.clear() }
                '\r' -> {}
                '\n' -> { row.add(cell.toString()); cell.clear(); rows.add(row); row = mutableListOf() }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }
}
