package com.pravdatv.app

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener

/**
 * youtube throttles one long open-ended request to about real time (so it buffers all the time),
 * but serves short range requests at full speed. this asks for the file a megabyte at a time.
 * the size comes from the url's clen; without it, it's a plain pass-through.
 */
@UnstableApi
class ChunkedDataSource(private val upstream: DataSource, private val chunk: Long = 1L shl 20) : DataSource {
    private var spec: DataSpec? = null
    private var pos = 0L
    private var end = 0L
    private var chunked = false
    private var chunkLeft = 0L

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val clen = dataSpec.uri.getQueryParameter("clen")?.toLongOrNull()
        val stop = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.position + dataSpec.length
            clen != null -> clen
            else -> null
        }
        if (stop == null || !dataSpec.uri.host.orEmpty().endsWith("googlevideo.com")) {
            chunked = false
            return upstream.open(dataSpec)
        }
        chunked = true
        spec = dataSpec
        pos = dataSpec.position
        end = stop
        if (pos >= end) return 0
        openChunk()
        return end - pos
    }

    private fun openChunk() {
        val s = spec!!
        val len = minOf(chunk, end - pos)
        upstream.open(s.subrange(pos - s.position, len))
        chunkLeft = len
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!chunked) return upstream.read(buffer, offset, length)
        if (pos >= end) return C.RESULT_END_OF_INPUT
        if (chunkLeft <= 0) {
            upstream.close()
            openChunk()
        }
        val n = upstream.read(buffer, offset, minOf(length.toLong(), chunkLeft).toInt())
        if (n == C.RESULT_END_OF_INPUT) {
            // the server ended a chunk early: carry on from where it stopped
            upstream.close()
            openChunk()
            return 0
        }
        pos += n
        chunkLeft -= n
        return n
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        spec = null
        upstream.close()
    }

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedDataSource(upstream.createDataSource())
    }
}
