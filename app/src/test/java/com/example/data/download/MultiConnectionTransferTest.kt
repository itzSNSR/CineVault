package com.example.data.download

import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.Collections

class MultiConnectionTransferTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun interruptedWorkersResumeFromTheirOwnFiles() {
        val sample = ByteArray(MultiConnectionTransfer.MIN_SIZE.toInt()) { (it % 251).toByte() }
        val part = folder.newFile()
        val starts = Collections.synchronizedList(mutableListOf<Long>())
        val tag = "\"version-one\""
        fun runTransfer(progress: (Long) -> Unit) {
            MultiConnectionTransfer.download(part, sample.size.toLong(), 2, tag, { range, validator ->
                assertEquals(tag, validator)
                val (start, end) = range.removePrefix("bytes=").split("-").map(String::toInt)
                starts.add(start.toLong())
                Response.Builder().request(Request.Builder().url("https://example.test/video").build())
                    .protocol(Protocol.HTTP_1_1).code(206).message("Partial Content")
                    .header("ETag", tag).header("Content-Range", "bytes $start-$end/${sample.size}")
                    .body(sample.copyOfRange(start, end + 1).toResponseBody()).build()
            }, {}, progress)
        }
        assertThrows(IOException::class.java) {
            runTransfer { if (it >= sample.size / 4) throw IOException("Connection lost") }
        }
        val pieces = MultiConnectionTransfer.pieces(part, 2)
        val offsets = pieces.mapIndexed { index, f -> index * sample.size / 2L + f.length() }
        assertTrue(pieces.sumOf { it.length() } >= sample.size / 4)
        starts.clear()
        runTransfer {}
        assertEquals(offsets.sorted(), starts.sorted())
        assertArrayEquals(sample, part.readBytes())
    }
}
