package com.deragade.game.editor

/** a tiny json reader/writer, so core needs no libraries. maps, lists, strings, numbers, bools, null. */
object Json {
    fun write(v: Any?): String = StringBuilder().also { w(it, v) }.toString()

    private fun w(sb: StringBuilder, v: Any?) {
        when (v) {
            null -> sb.append("null")
            is String -> str(sb, v)
            is Boolean -> sb.append(v)
            is Int, is Long -> sb.append(v)
            is Double -> if (v == Math.floor(v) && kotlin.math.abs(v) < 1e15) sb.append(v.toLong()) else sb.append(fmt(v))
            is Float -> w(sb, v.toDouble())
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, x) in v) { if (!first) sb.append(','); first = false; str(sb, k.toString()); sb.append(':'); w(sb, x) }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (x in v) { if (!first) sb.append(','); first = false; w(sb, x) }
                sb.append(']')
            }
            else -> str(sb, v.toString())
        }
    }

    private fun fmt(d: Double): String {
        // 4 decimals is plenty for positions and beats, keeps levels small
        val s = "%.4f".format(java.util.Locale.ROOT, d).trimEnd('0')
        return if (s.endsWith('.')) s.dropLast(1) else s
    }

    private fun str(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when (c) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
        }
        sb.append('"')
    }

    fun parse(text: String): Any? = Reader(text).run { val v = value(); ws(); if (i != s.length) err("trailing data"); v }

    private class Reader(val s: String) {
        var i = 0
        fun err(m: String): Nothing = throw IllegalArgumentException("json: $m at $i")
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            if (i >= s.length) err("unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> string()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else err("unexpected '$c'")
            }
        }
        fun lit(w: String, v: Any?): Any? { if (!s.startsWith(w, i)) err("bad literal"); i += w.length; return v }
        fun num(): Double {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(st, i).toDoubleOrNull() ?: err("bad number")
        }
        fun string(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) err("unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s[i++]
                        when (e) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }
        fun obj(): Map<String, Any?> {
            i++
            val m = LinkedHashMap<String, Any?>()
            ws()
            if (s[i] == '}') { i++; return m }
            while (true) {
                ws()
                val k = string()
                ws(); if (s[i] != ':') err("expected :"); i++
                m[k] = value()
                ws()
                when (s[i++]) { ',' -> continue; '}' -> return m; else -> err("expected , or }") }
            }
        }
        fun arr(): List<Any?> {
            i++
            val l = ArrayList<Any?>()
            ws()
            if (s[i] == ']') { i++; return l }
            while (true) {
                l += value()
                ws()
                when (s[i++]) { ',' -> continue; ']' -> return l; else -> err("expected , or ]") }
            }
        }
    }
}

fun Map<String, Any?>.d(k: String, def: Double) = (this[k] as? Number)?.toDouble() ?: def
fun Map<String, Any?>.i(k: String, def: Int) = (this[k] as? Number)?.toInt() ?: def
fun Map<String, Any?>.s(k: String, def: String) = this[k] as? String ?: def
fun Map<String, Any?>.b(k: String, def: Boolean) = this[k] as? Boolean ?: def
