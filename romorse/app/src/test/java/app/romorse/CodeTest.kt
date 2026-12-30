package app.romorse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeTest {
    private val r = CodeBook.ROMORSE

    @Test fun `first twenty match the list jhu wrote`() {
        val list = ". .. ... .- - -. -.. -... ./ / /. /.. /... /.- /- /-. /-.. /-... /./ //".split(" ")
        assertEquals(list, ('a'..'t').map { r.codes[it] })
    }

    @Test fun `the rest keeps counting`() {
        assertEquals("//-.", r.codes['z'])
        assertEquals("//-..", r.codes['1'])
        assertEquals("///", r.codes['4'])
        assertEquals("///-.", r.codes['0'])
    }

    @Test fun `every code is unique`() {
        CodeBook.entries.forEach { b ->
            assertEquals(36, b.codes.size)
            assertEquals(36, b.codes.values.toSet().size)
        }
    }

    @Test fun `text survives the round trip`() {
        CodeBook.entries.forEach { b ->
            val e = b.encode("Hi JHU, 2026!")
            assertEquals(setOf(',', '!'), e.skipped)
            assertEquals("hi jhu 2026", b.read(b.write(e.words)))
        }
    }

    @Test fun `reads what phone keyboards do to dots and dashes`() {
        assertEquals("cd", r.read("… .—"))
        assertEquals("a ?", r.read("a .".drop(2) + " | .-."))
        assertEquals("a a", CodeBook.MORSE.read(".- / .-"))
        assertEquals("", r.read("  "))
    }

    @Test fun `presses land on the nearest symbol`() {
        assertEquals("..--//", listOf(50L, 239, 240, 539, 540, 2000).map { r.symbolFor(it, 120) }.joinToString(""))
        assertEquals('-', CodeBook.MORSE.symbolFor(2000, 120))
    }

    @Test fun `the tree reaches every letter one step at a time`() {
        CodeBook.entries.forEach { b ->
            val t = treeOf(b)
            assertTrue(t.spots.keys.containsAll(b.codes.values))
            assertTrue(t.spots.keys.all { it.isEmpty() || it.dropLast(1) in t.spots })
            assertEquals("two letters share a place", t.spots.size, t.spots.values.map { it.x to it.y }.toSet().size)
            // blanks are only there to get to a number
            assertTrue(t.spots.keys.filter { it.isNotEmpty() && b.decode(it) == null }
                .all { blank -> b.codes.values.any { it.startsWith(blank) } })
        }
    }

    @Test fun `falling off the tree stops at the last real place`() {
        assertEquals(".-", treeOf(r).reach(".-."))
        assertEquals("", treeOf(CodeBook.MORSE).reach("/"))
    }
}
