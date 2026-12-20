package com.example.util

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.Subtitle
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/** Inspect the payload before choosing a parser or writing a sidecar file. */
data class CaptionDocument(val bytes: ByteArray, val extension: String, val mime: String) {
    fun timeline(): Subtitle {
        val parser = DefaultSubtitleParserFactory().create(Format.Builder().setSampleMimeType(mime).build())
        return parser.parseToLegacySubtitle(bytes, 0, bytes.size)
    }

    companion object {
        private const val LIMIT = 4 * 1024 * 1024

        /**
         * A cue timing line, tolerant of short hours, 1-3 digit milliseconds and
         * both comma/dot separators so SRT/VTT variants are not rejected as blank.
         */
        private val timingLine = Regex("""(?m)^[ \t]*(?:\d{1,3}:)?\d{1,2}:\d{2}[,.]\d{1,3}[ \t]*-->""")
        private val cueTime = Regex("""(?:(\d{1,3}):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""")

        private fun bounded(input: InputStream): ByteArray {
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size() + count <= LIMIT) { "Caption exceeds size limit" }
                output.write(buffer, 0, count)
            }
            return output.toByteArray()
        }

        fun read(input: InputStream): CaptionDocument {
            var bytes = bounded(input)
            if (bytes.take(2) == listOf(0x1f.toByte(), 0x8b.toByte())) {
                bytes = GZIPInputStream(ByteArrayInputStream(bytes)).use(::bounded)
            } else if (bytes.take(2) == listOf(0x50.toByte(), 0x4b.toByte())) {
                bytes = ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                    val entry = zip.nextEntry ?: error("Empty caption archive")
                    require(!entry.isDirectory) { "Unsupported caption archive" }
                    val single = bounded(zip)
                    require(zip.nextEntry == null) { "Choose an individual caption file" }
                    single
                }
            }
            val encoding = when (bytes.take(2)) {
                listOf(0xff.toByte(), 0xfe.toByte()) -> Charsets.UTF_16LE
                listOf(0xfe.toByte(), 0xff.toByte()) -> Charsets.UTF_16BE
                else -> Charsets.UTF_8
            }
            val text = bytes.toString(encoding).trimStart('\uFEFF', ' ', '\r', '\n', '\t')
            val format = when {
                text.startsWith("WEBVTT", true) -> "vtt" to MimeTypes.TEXT_VTT
                text.startsWith("[Script Info]", true) && text.contains("Dialogue:", true) ->
                    "ass" to MimeTypes.TEXT_SSA
                !text.startsWith("<") && timingLine.containsMatchIn(text) ->
                    "srt" to MimeTypes.APPLICATION_SUBRIP
                else -> error("Unrecognized caption file")
            }
            val payload = if (format.first == "srt" || format.first == "vtt") {
                normalizeCues(text, isVtt = format.first == "vtt")
            } else {
                text
            }
            return CaptionDocument(payload.toByteArray(Charsets.UTF_8), format.first, format.second)
        }

        /**
         * Rewrites cue timing lines to the strict `HH:MM:SS,mmm` / `HH:MM:SS.mmm`
         * form Media3 expects. Cue text, numbering, headers and VTT settings are
         * left unchanged.
         */
        internal fun normalizeCues(text: String, isVtt: Boolean): String {
            val newline = if (text.contains("\r\n")) "\r\n" else "\n"
            val separator = if (isVtt) '.' else ','
            val lines = text.split("\n")
            val result = StringBuilder(text.length + 64)
            for ((index, raw) in lines.withIndex()) {
                val line = raw.removeSuffix("\r")
                result.append(if ("-->" in line) normalizeCueLine(line, separator) else line)
                if (index != lines.lastIndex) result.append(newline)
            }
            return result.toString()
        }

        private fun normalizeCueLine(line: String, separator: Char): String {
            val matches = cueTime.findAll(line).take(2).toList()
            if (matches.size < 2) return line
            val output = StringBuilder(line.length + 8)
            var cursor = 0
            for (match in matches) {
                output.append(line, cursor, match.range.first)
                output.append(formatTime(parseCue(match), separator))
                cursor = match.range.last + 1
            }
            output.append(line, cursor, line.length)
            return output.toString()
        }

        private fun parseCue(match: MatchResult): Long {
            val hours = match.groups[1]?.value?.toLongOrNull() ?: 0L
            val minutes = match.groupValues[2].toLongOrNull() ?: 0L
            val seconds = match.groupValues[3].toLongOrNull() ?: 0L
            val millis = match.groupValues[4].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            return ((hours * 60 + minutes) * 60 + seconds) * 1000 + millis
        }

        private fun formatTime(valueMs: Long, separator: Char): String {
            val total = valueMs.coerceAtLeast(0L)
            val hours = total / 3_600_000L
            val minutes = (total % 3_600_000L) / 60_000L
            val seconds = (total % 60_000L) / 1000L
            val millis = total % 1000L
            return String.format(Locale.US, "%02d:%02d:%02d%c%03d", hours, minutes, seconds, separator, millis)
        }
    }
}
