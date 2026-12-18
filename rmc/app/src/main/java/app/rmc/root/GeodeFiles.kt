package app.rmc.root

/** an entry in the root file browser */
data class RootEntry(val path: String, val name: String, val isDir: Boolean)

/**
 * finds macros in geode's data folder through su.
 * geode on android keeps its save data (and every mod's save dir) under the launcher's media folder;
 * older setups use the app data dir. eclipse menu stores its replays inside its own mod save dir,
 * so if that dir exists eclipse is installed and its replays are shown first.
 */
object GeodeFiles {
    const val ECLIPSE_ID = "eclipse.eclipse-menu"

    val defaultRoots = listOf(
        "/storage/emulated/0/Android/media/com.geode.launcher",
        "/data/data/com.geode.launcher",
        "/data/data/com.robtopx.geometryjump",
    )

    fun roots(extra: List<String>) = (extra.filter { it.isNotBlank() } + defaultRoots).distinct()

    /** eclipse's replay folder, or null if eclipse isn't installed */
    fun findEclipseReplays(extra: List<String>): String? {
        val rs = roots(extra).joinToString(" ") { Su.q(it) }
        val out = Su.text(
            "find $rs -maxdepth 8 -type d -path '*$ECLIPSE_ID*' -iname 'replays' 2>/dev/null | head -n 1",
            30,
        ).trim()
        if (out.isNotEmpty()) return out
        // installed but no replays folder yet: open the mod's save dir instead
        val modDir = Su.text(
            "find $rs -maxdepth 7 -type d -path '*/mods/$ECLIPSE_ID' 2>/dev/null | head -n 1",
            30,
        ).trim()
        return modDir.ifEmpty { null }
    }

    /** the geode save folder to open when eclipse isn't there */
    fun findGeodeSave(extra: List<String>): String? {
        for (r in roots(extra)) {
            val out = Su.text(
                "find ${Su.q(r)} -maxdepth 4 -type d -name geode 2>/dev/null | head -n 1",
                20,
            ).trim()
            if (out.isNotEmpty()) return out
        }
        return roots(extra).firstOrNull { Su.exec("[ -d ${Su.q(it)} ]", 10).ok }
    }

    /** every .gdr2 under the roots, newest first */
    fun findAllMacros(extra: List<String>): List<String> {
        val rs = roots(extra).joinToString(" ") { Su.q(it) }
        val out = Su.text("find $rs -maxdepth 10 -type f -iname '*.gdr2' 2>/dev/null | xargs -r ls -t 2>/dev/null", 60)
        return out.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun list(dir: String): List<RootEntry> {
        val out = Su.text("ls -1pa ${Su.q(dir)} 2>/dev/null", 20)
        return out.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "./" && it != "../" }
            .map { line ->
                val isDir = line.endsWith("/")
                val name = line.removeSuffix("/")
                RootEntry(dir.trimEnd('/') + "/" + name, name, isDir)
            }
            .filter { it.isDir || it.name.endsWith(".gdr2", ignoreCase = true) }
            .sortedWith(compareBy<RootEntry> { !it.isDir }.thenBy { it.name.lowercase() })
    }

    fun read(path: String): ByteArray {
        val r = Su.exec("cat ${Su.q(path)}", 60)
        if (!r.ok) throw IllegalStateException(r.err.trim().ifEmpty { "can't read $path" })
        return r.out
    }
}
