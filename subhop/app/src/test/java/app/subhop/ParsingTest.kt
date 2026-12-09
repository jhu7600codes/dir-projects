package app.subhop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ParsingTest {
    private val csv = "﻿Channel Id,Channel Url,Channel Title\n" +
        "UCX6OQ3DkcsbYNE6H8uQQuVA,http://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA,MrBeast\n" +
        "UCBJycsmduvYEL83R_U4JriQ,http://www.youtube.com/channel/UCBJycsmduvYEL83R_U4JriQ,\"Marques, \"\"MKBHD\"\" Brownlee\"\n\n"

    @Test fun csvEnglish() {
        val list = Takeout.parseCsv(csv)
        assertEquals(2, list.size)
        assertEquals("MrBeast", list[0].title)
        assertEquals("https://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA", list[0].ytUrl)
        assertEquals("Marques, \"MKBHD\" Brownlee", list[1].title)
    }

    @Test fun csvTranslatedHeader() {
        val ru = "Идентификатор канала,URL канала,Название канала\r\nUCX6OQ3DkcsbYNE6H8uQQuVA,http://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA,Мистер Бист\r\n"
        assertEquals("Мистер Бист", Takeout.parseCsv(ru).single().title)
    }

    @Test fun zip() {
        val bytes = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("Takeout/YouTube/playlists/playlists.csv")); z.write("a,b\n1,2\n".toByteArray())
                z.putNextEntry(ZipEntry("Takeout/YouTube/subscriptions/subscriptions.csv")); z.write(csv.toByteArray())
            }
        }.toByteArray()
        assertEquals(2, Takeout.read(bytes.inputStream()).size)
    }

    @Test fun tiktokLinksFromYoutubePage() {
        val html = """"url":"https://www.youtube.com/redirect?event=channel_header&redir_token=x&q=https%3A%2F%2Fwww.tiktok.com%2F%40MrBeast%3Flang%3Den","x" """ +
            """"description":"follow me tiktok.com/@mrbeast. and https://vm.tiktok.com/ZMabc123/ ok""""
        val text = Links.decodePage(html)
        assertEquals(listOf("mrbeast"), Links.tiktokHandles(text))
        assertEquals(listOf("https://vm.tiktok.com/ZMabc123"), Links.tiktokShortLinks(text))
    }

    @Test fun youtubeBits() {
        val html = """"channelMetadataRenderer":{"title":"Some \"Guy\"","description":"hi","avatar":{"thumbnails":[{"url":"https://yt3.ggpht.com/a=s900","width":900}]},"vanityChannelUrl":"http://www.youtube.com/@Some-Guy""""
        assertEquals("Some-Guy", Links.ytHandle(html))
        assertEquals("https://yt3.ggpht.com/a=s900", Links.ytAvatar(html))
        assertEquals("Some \\\"Guy\\\"", Links.ytTitle(html))
        assertEquals(listOf("some_guy", "someguy", "some.guy"), Links.guesses("Some-Guy", "Some Guy"))
    }

    @Test fun tiktokProfile() {
        val html = """"webapp.user-detail":{"statusCode":0,"userInfo":{"user":{"id":"1","uniqueId":"mrbeast","nickname":"MrBeast","avatarThumb":"https://p16.tiktok/a.jpg"},"stats":{"followerCount":149600000}}}"""
        val r = Links.parseTiktok(html, "MrBeast") as Links.TtResult.Exists
        assertEquals("MrBeast", r.profile.name)
        assertEquals("https://p16.tiktok/a.jpg", r.profile.avatar)
        assertEquals(149_600_000L, r.profile.followers)
        assertTrue(Links.parseTiktok(""""webapp.user-detail":{"statusCode":10221}""", "x") is Links.TtResult.Missing)
        assertTrue(Links.parseTiktok("<html>captcha</html>", "x") is Links.TtResult.Unknown)
    }

    @Test fun manual() {
        assertEquals("manual:@mkbhd", Links.manualCreator("https://youtube.com/@MKBHD")?.id)
        assertEquals("UCX6OQ3DkcsbYNE6H8uQQuVA", Links.manualCreator("https://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA")?.id)
        assertNull(Links.manualCreator("hi"))
        assertEquals("149.6m", compact(149_600_000))
    }

    @Test fun queueAndCsv() {
        val a = Creator("a", "A", "u", tiktok = "a", match = Match.GUESS)
        val b = Creator("b", "B", "u", tiktok = "b", match = Match.LINKED)
        val c = Creator("c", "C", "u", tiktok = "c", match = Match.LINKED, skipped = true)
        val d = Creator("d", "D", "u", tiktok = "d", match = Match.LINKED, followed = true)
        assertEquals(listOf("b", "a"), MainViewModel.queue(listOf(a, b, c, d)).map { it.id })
        assertEquals("\"a, \"\"b\"\"\"", MainViewModel.csvCell("a, \"b\""))
        assertEquals("plain", MainViewModel.csvCell("plain"))
    }
}
