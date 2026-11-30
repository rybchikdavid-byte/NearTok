package com.neartok.app.data.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

object MediaTools {

    /**
     * Достаёт первую аудиодорожку из MP4 и сохраняет её в M4A (AAC) без перекодирования.
     * Android не содержит MP3-энкодера, поэтому честный формат — M4A.
     */
    fun extractAudio(input: File, output: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(input.absolutePath)
            var audioTrack = -1
            var format: MediaFormat? = null
            for (index in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(index)
                val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrack = index
                    format = candidate
                    break
                }
            }
            if (audioTrack < 0 || format == null) return false

            extractor.selectTrack(audioTrack)
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val trackIndex = muxer.addTrack(format)
            muxer.start()

            val maxSize = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocate(maxSize.coerceAtLeast(64 * 1024))
            val info = MediaCodec.BufferInfo()

            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                info.offset = 0
                info.size = size
                info.presentationTimeUs = extractor.sampleTime
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                muxer.writeSampleData(trackIndex, buffer, info)
                if (!extractor.advance()) break
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    /** WEBVTT -> SRT. Если на входе уже SRT, вернёт его без изменений. */
    fun vttToSrt(vtt: String): String {
        val normalized = vtt.replace("\r\n", "\n").replace('\r', '\n')
        if (!normalized.trimStart().startsWith("WEBVTT")) return normalized

        val blocks = mutableListOf<List<String>>()
        val current = mutableListOf<String>()
        normalized.lines().forEach { line ->
            if (line.isBlank()) {
                if (current.isNotEmpty()) {
                    blocks += current.toList()
                    current.clear()
                }
            } else {
                current += line
            }
        }
        if (current.isNotEmpty()) blocks += current.toList()

        val out = StringBuilder()
        var index = 1
        blocks.forEach { block ->
            val first = block.firstOrNull().orEmpty()
            if (first.startsWith("WEBVTT") || first.startsWith("NOTE") || first.startsWith("STYLE")) {
                return@forEach
            }
            val timeIndex = block.indexOfFirst { it.contains("-->") }
            if (timeIndex < 0) return@forEach

            val timing = block[timeIndex]
                .replace(Regex("\\s+(align|position|line|size|region):\\S+"), "")
                .replace('.', ',')
                .trim()
            val text = block.drop(timeIndex + 1).joinToString("\n")
            if (text.isBlank()) return@forEach

            out.append(index++).append('\n')
                .append(timing).append('\n')
                .append(text).append("\n\n")
        }
        return out.toString().trimEnd() + "\n"
    }
}
