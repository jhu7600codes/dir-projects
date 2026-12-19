package com.pravdatv.app

import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.pravdatv.core.Frontends
import com.pravdatv.core.Streams
import com.pravdatv.core.YouTube
import android.net.Uri
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChunkProbe {
    @Test fun speed() = runBlocking {
        if (System.getenv("PROBE") == null) return@runBlocking
        val yt = YouTube()
        val p = Streams(yt, Frontends(yt.http)).get("dQw4w9WgXcQ", 720)!!
        val src = ChunkedDataSource.Factory(OkHttpDataSource.Factory(yt.http).setUserAgent(p.userAgent)).createDataSource()
        val t0 = System.currentTimeMillis()
        val total = src.open(DataSpec(Uri.parse(p.videoUrl)))
        val buf = ByteArray(65536); var got = 0L
        while (got < 6_000_000) { val n = src.read(buf, 0, buf.size); if (n < 0) break; got += n }
        src.close()
        println("PROBE total=$total got=$got in ${System.currentTimeMillis() - t0} ms = ${got / 1024 * 1000 / (System.currentTimeMillis() - t0)} KB/s")
    }
}
