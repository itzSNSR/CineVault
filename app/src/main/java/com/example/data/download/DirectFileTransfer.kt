package com.example.data.download

import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

internal class InvalidMedia(message: String) : IOException(message)

internal object DirectFileTransfer {
    const val CANNOT_RESUME = "Source does not support safe resume or the file changed. Partial download kept. Cancel and download again to restart."
    private val rangePattern = Regex("bytes (\\d+)-(\\d+)/(\\d+)")

    fun validator(response: Response): String? =
        response.header("ETag")?.takeIf { it.startsWith('"') && it.endsWith('"') }
            ?: response.header("Last-Modified")?.takeIf { it.isNotBlank() }

    fun range(response: Response, offset: Long, previousTotal: Long, previousValidator: String): LongRange {
        if (response.code != 206) throw InvalidMedia(CANNOT_RESUME)
        val match = rangePattern.matchEntire(response.header("Content-Range").orEmpty())
            ?: throw InvalidMedia("Invalid Content-Range")
        val (start, end, total) = match.groupValues.drop(1).map { it.toLongOrNull() ?: throw InvalidMedia("Invalid range size") }
        val length = response.body?.contentLength() ?: -1
        if (start != offset || end < start || end >= total || previousTotal > 0 && total != previousTotal ||
            length >= 0 && length != end - start + 1 ||
            previousValidator.isNotEmpty() && validator(response) != previousValidator ||
            offset > 0 && previousValidator.isBlank()) throw InvalidMedia(CANNOT_RESUME)
        return start..end
    }

    fun write(response: Response, part: File, offset: Long, previousTotal: Long, previousValidator: String,
              onHeaders: (String, Long) -> Unit, onProgress: (Long, Long) -> Unit) {
        val body = response.body ?: throw IOException("Server returned no media")
        if (part.length() != offset) throw InvalidMedia("Saved file length changed")
        if (offset > 0 && response.code != 206) throw InvalidMedia(CANNOT_RESUME)
        val range = if (response.code == 206) range(response, offset, previousTotal, previousValidator) else null
        if (range == null && response.code != 200) throw InvalidMedia("Unexpected HTTP ${response.code}")
        val total = if (range != null) response.header("Content-Range")!!.substringAfter('/').toLong() else body.contentLength()
        onHeaders(validator(response).orEmpty(), total)
        FileOutputStream(part, offset > 0).use { out ->
            var bytes = offset
            val input = body.byteStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (range != null && count > range.last - bytes + 1) throw InvalidMedia("Server exceeded its declared byte range")
                DownloadSpeedLimiter.acquire(count)
                out.write(buffer, 0, count)
                bytes += count
                onProgress(bytes, total)
            }
            out.fd.sync()
            if (total >= 0 && bytes != total) throw IOException("Received $bytes of $total bytes")
            onProgress(bytes, total)
        }
    }
}
