package app.krala.data

import app.krala.data.sync.KeyFormat
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyFormatTest {
    @Test
    fun roundTrip() {
        val secret = ByteArray(16) { it.toByte() }
        val key = KeyFormat.format("abc234xyz9", secret)
        assertTrue(key.startsWith("krala_sk_abc234xyz9_"))
        val (id, s) = KeyFormat.parse("  $key  ")!!
        assertEquals("abc234xyz9", id)
        assertArrayEquals(secret, s)
        val data = "{\"chats\":[\"привет\"]}".repeat(200).toByteArray()
        val sealed = KeyFormat.seal(data, secret)
        assertArrayEquals(data, KeyFormat.open(sealed, secret))
        assertNull(KeyFormat.open(sealed, ByteArray(16)))
    }

    @Test
    fun rejectsJunk() {
        assertNull(KeyFormat.parse("sk-not-krala"))
        assertNull(KeyFormat.parse("krala_sk_short_AAAA"))
    }
}
