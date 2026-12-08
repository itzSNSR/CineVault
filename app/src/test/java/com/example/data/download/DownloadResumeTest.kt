package com.example.data.download

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The reported byte counter is display state; the real checkpoint is the bytes on disk.
 * These tests pin that down for every transfer shape so a resume never restarts a file
 * that is already partially downloaded.
 */
class DownloadResumeTest {
    @get:Rule val folder = TemporaryFolder()

    private fun row(id: Int = 7) = JSONObject()
        .put("id", id)
        .put("folder", folder.root.absolutePath)

    private fun partOf(row: JSONObject) = DownloadQueue.part(row)

    @Test fun sequentialFileUsesItsOwnLength() {
        val row = row().put("sequential", true).put("validator", "\"v1\"").put("bytes", 999).put("total", 4096)
        partOf(row).writeBytes(ByteArray(1024))
        assertEquals(1024L, DownloadQueue.savedBytes(row))
    }

    @Test fun fileWithoutValidatorFallsBackToTheRecordedCounter() {
        // No validator means the representation cannot be revalidated, so nothing is on disk
        // that may be resumed; the queued byte counter is all that is known.
        val row = row().put("validator", "").put("sequential", false).put("bytes", 2048)
        partOf(row).writeBytes(ByteArray(1024))
        assertEquals(2048L, DownloadQueue.savedBytes(row))
    }

    @Test fun parallelTransferCountsEveryRangeFile() {
        val row = row().put("rangeCount", 2).put("validator", "\"v1\"").put("bytes", 0).put("total", 16 * 1024 * 1024)
        val part = partOf(row)
        // The single assembled file must be ignored while the ranges are in flight.
        part.writeBytes(ByteArray(1024))
        val pieces = MultiConnectionTransfer.pieces(part, 2)
        pieces[0].writeBytes(ByteArray(3 * 1024 * 1024))
        pieces[1].writeBytes(ByteArray(1 * 1024 * 1024))
        assertEquals(4L * 1024 * 1024, DownloadQueue.savedBytes(row))
    }

    @Test fun hlsUsesCommittedSegmentBytes() {
        val row = row().put("hls", true).put("committed", 5_000L).put("bytes", 1L)
        partOf(row).writeBytes(ByteArray(1024))
        assertEquals(5_000L, DownloadQueue.savedBytes(row))
    }

    @Test fun rangeFileLongerThanItsRangeIsRejected() {
        // A stale piece from an aborted run must never be silently truncated into the file.
        val total = MultiConnectionTransfer.MIN_SIZE
        val part = folder.newFile(".cv-7.part")
        val width = (total + 1) / 2
        val first = MultiConnectionTransfer.pieces(part, 2)[0]
        first.writeBytes(ByteArray((width + 1).toInt()))
        val calls = java.util.concurrent.atomic.AtomicInteger()
        assertThrows(InvalidMedia::class.java) {
            MultiConnectionTransfer.download(part, total, 2, "\"v1\"",
                open = { _, _ ->
                    calls.incrementAndGet()
                    throw AssertionError("no request may be sent for an invalid checkpoint")
                },
                checkHttp = {}, onProgress = {})
        }
        assertEquals(0, calls.get())
    }

    @Test fun parallelTransferWithoutValidatorIsNotResumed() {
        val total = MultiConnectionTransfer.MIN_SIZE
        var thrown: Throwable? = null
        try {
            MultiConnectionTransfer.download(folder.newFile(".cv-7.part"), total, 2, "",
                open = { _, _ -> throw AssertionError("no request without a validator") },
                checkHttp = {}, onProgress = {})
        } catch (error: Throwable) {
            thrown = error
        }
        assertTrue(thrown is IllegalArgumentException)
    }

    @Test fun completedPiecesAssembleWithoutAnyRequest() {
        val total = MultiConnectionTransfer.MIN_SIZE
        val sample = ByteArray(total.toInt()) { (it % 251).toByte() }
        val part = folder.newFile(".cv-7.part")
        val width = (total + 1) / 2
        val pieces = MultiConnectionTransfer.pieces(part, 2)
        pieces[0].writeBytes(sample.copyOfRange(0, width.toInt()))
        pieces[1].writeBytes(sample.copyOfRange(width.toInt(), sample.size))
        MultiConnectionTransfer.download(part, total, 2, "\"v1\"",
            open = { _, _ -> throw AssertionError("finished ranges must not hit the network") },
            checkHttp = {}, onProgress = {})
        assertArrayEquals(sample, part.readBytes())
    }
}
