package app.romorse

import kotlin.random.Random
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

    @Test fun `every code is unique and every character is taught once`() {
        CodeBook.entries.forEach { b ->
            assertEquals(36, b.codes.size)
            assertEquals(36, b.codes.values.toSet().size)
            assertEquals(b.codes.keys.sorted(), b.lessons.joinToString("").toList().sorted())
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

    @Test fun `rounds are full, cover the lesson and always hold the answer`() {
        CodeBook.entries.forEach { b ->
            b.lessons.indices.forEach { l ->
                repeat(50) { seed ->
                    val round = makeRound(b, l, Random(seed))
                    assertEquals(ROUND, round.size)
                    assertTrue(round.map { it.answer }.containsAll(b.lessons[l].toList()))
                    assertTrue(round.zipWithNext().none { (a, c) -> a.answer == c.answer })
                    round.forEach { assertTrue(it.answer in it.choices && it.choices.toSet().size == 4) }
                }
            }
        }
    }
}
