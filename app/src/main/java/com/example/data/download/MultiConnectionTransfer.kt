package com.example.data.download

import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/** Each file is a contiguous prefix of one fixed range. Its actual length is the checkpoint. */
internal object MultiConnectionTransfer {
    const val MIN_SIZE = 8L * 1024 * 1024

    fun pieces(part: File, count: Int) =
        (0 until count).map { File(part.parentFile, "${part.name}.range-$it") }

    fun download(part: File, total: Long, count: Int, validator: String,
                 open: (String, String) -> Response, checkHttp: (Response) -> Unit,
                 onProgress: (Long) -> Unit) {
        require(count in 2..8 && total >= MIN_SIZE && validator.isNotBlank())
        val files = pieces(part, count)
        val width = (total + count - 1) / count
        val received = AtomicLong(files.sumOf { it.length() })
        val failure = AtomicReference<Exception?>()
        onProgress(received.get())
        val workers = files.mapIndexed { index, file ->
            thread(name = "cv-range-$index") {
                try {
                    val base = width * index
                    val end = minOf(total, base + width) - 1
                    var offset = base + file.length()
                    // A range file is only ever length-as-checkpoint: a stale piece longer than
                    // the range it belongs to cannot be trusted and must not be truncated.
                    if (offset > end + 1) throw InvalidMedia("Invalid saved range length")
                    while (offset <= end && failure.get() == null) {
                        open("bytes=$offset-$end", validator).use { response ->
                            checkHttp(response)
                            if (response.code == 200) throw InvalidMedia(DirectFileTransfer.CANNOT_RESUME)
                            val range = DirectFileTransfer.range(response, offset, total, validator)
                            if (range.last > end) throw InvalidMedia("Server exceeded the requested range")
                            FileOutputStream(file, true).use { out ->
                                val input = response.body!!.byteStream()
                                val buffer = ByteArray(64 * 1024)
                                while (failure.get() == null) {
                                    val n = input.read(buffer)
                                    if (n < 0) break
                                    if (n > range.last - offset + 1) throw InvalidMedia("Server exceeded its declared range")
                                    DownloadSpeedLimiter.acquire(n)
                                    out.write(buffer, 0, n)
                                    offset += n
                                    onProgress(received.addAndGet(n.toLong()))
                                }
                                out.fd.sync()
                                if (offset != range.last + 1) throw IOException("Interrupted byte range")
                            }
                        }
                    }
                } catch (e: Exception) {
                    failure.compareAndSet(null, e)
                }
            }
        }
        workers.forEach { it.join() }
        failure.get()?.let { throw it }
        // A process death during assembly leaves all verified pieces available to reassemble.
        FileOutputStream(part).use { out ->
            for (file in files) file.inputStream().use { it.copyTo(out) }
            out.fd.sync()
        }
        if (part.length() != total) throw IOException("Incomplete assembled file")
    }
}
