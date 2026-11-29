package app.krala.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** krala's own action tags in replies: <remind at="...">what</remind> and <draw>prompt</draw> */
object Actions {
    data class Reminder(val at: LocalDateTime, val what: String)

    private val remind = Regex("""<\s*remind\s+at\s*=\s*["']?([0-9]{4}-[0-9]{2}-[0-9]{2}[ T][0-9]{1,2}:[0-9]{2})["']?\s*>(.*?)<\s*/\s*remind\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val draw = Regex("""<\s*draw\s*>(.*?)(<\s*/\s*draw\s*>|$)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd H:mm")

    fun reminders(text: String): List<Reminder> = remind.findAll(text).mapNotNull { m ->
        val at = runCatching { LocalDateTime.parse(m.groupValues[1].replace('T', ' '), fmt) }.getOrNull() ?: return@mapNotNull null
        Reminder(at, m.groupValues[2].trim())
    }.toList()

    fun draws(text: String): List<String> = draw.findAll(text).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()

    fun strip(text: String): String {
        var t = remind.replace(text, "")
        t = draw.replace(t, "")
        // a reminder still streaming in (no closing tag yet), or a half typed "<rem" / "<dr" at the end
        val r = t.lowercase().lastIndexOf("<remind")
        if (r >= 0 && !t.lowercase().substring(r).contains("</remind>")) t = t.substring(0, r)
        for (open in listOf("<remind", "<draw")) {
            for (n in open.length downTo 2) if (t.lowercase().endsWith(open.take(n))) { t = t.dropLast(n); break }
        }
        return t.trim()
    }

    /** the --now-- line: krala needs the time to set reminders and to not be confused about "today" */
    fun nowLine(now: LocalDateTime = LocalDateTime.now(), zone: ZoneId = ZoneId.systemDefault()): String =
        "now: " + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) + ", " + now.dayOfWeek.name.lowercase() + " (" + zone.id + ")"
}
