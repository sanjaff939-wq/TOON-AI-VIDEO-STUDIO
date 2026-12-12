package com.example.production

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.nio.ByteBuffer

object LocalMp4ClipStitcher {

    /**
     * Combines one or more real local MP4 clips into a single continuous MP4 file using Android's
     * built-in MediaExtractor + MediaMuxer (no fake output).
     */
    fun combineMp4Clips(
        clipFiles: List<File>,
        outputFile: File,
    ): Result<File> = runCatching {
        val validClips = clipFiles.filter { it.exists() && it.length() > 0L }
        require(validClips.isNotEmpty()) { "No downloaded MP4 clips available to stitch." }
        outputFile.parentFile?.mkdirs()

        if (validClips.size == 1) {
            val single = validClips.first()
            if (single.absolutePath != outputFile.absolutePath) {
                single.copyTo(outputFile, overwrite = true)
            }
            require(outputFile.exists() && outputFile.length() > 0L) { "Failed to write output MP4." }
            return@runCatching outputFile
        }

        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var videoTrackIndex = -1
        var audioTrackIndex = -1
        var videoOffsetUs = 0L
        var audioOffsetUs = 0L
        val buffer = ByteBuffer.allocate(1024 * 1024)
        val bufferInfo = MediaCodec.BufferInfo()

        try {
            // Probe first valid clip to register video & audio tracks on MediaMuxer
            val firstExtractor = MediaExtractor()
            try {
                firstExtractor.setDataSource(validClips.first().absolutePath)
                for (i in 0 until firstExtractor.trackCount) {
                    val format = firstExtractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/") && videoTrackIndex == -1) {
                        videoTrackIndex = muxer.addTrack(format)
                    } else if (mime.startsWith("audio/") && audioTrackIndex == -1) {
                        audioTrackIndex = muxer.addTrack(format)
                    }
                }
            } finally {
                firstExtractor.release()
            }

            require(videoTrackIndex != -1) { "Downloaded MP4 clips do not contain a valid video track." }
            muxer.start()
            muxerStarted = true

            for (clip in validClips) {
                val extractor = MediaExtractor()
                var maxClipVideoPtsUs = 0L
                var maxClipAudioPtsUs = 0L
                try {
                    extractor.setDataSource(clip.absolutePath)
                    var srcVideoTrack = -1
                    var srcAudioTrack = -1
                    for (i in 0 until extractor.trackCount) {
                        val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("video/") && srcVideoTrack == -1) srcVideoTrack = i
                        else if (mime.startsWith("audio/") && srcAudioTrack == -1) srcAudioTrack = i
                    }

                    if (srcVideoTrack != -1) {
                        extractor.selectTrack(srcVideoTrack)
                        while (true) {
                            bufferInfo.offset = 0
                            bufferInfo.size = extractor.readSampleData(buffer, 0)
                            if (bufferInfo.size < 0) break
                            val sampleTime = extractor.sampleTime.coerceAtLeast(0L)
                            maxClipVideoPtsUs = maxOf(maxClipVideoPtsUs, sampleTime)
                            bufferInfo.presentationTimeUs = videoOffsetUs + sampleTime
                            bufferInfo.flags = extractor.sampleFlags
                            muxer.writeSampleData(videoTrackIndex, buffer, bufferInfo)
                            extractor.advance()
                        }
                        extractor.unselectTrack(srcVideoTrack)
                        videoOffsetUs += maxClipVideoPtsUs + 33_333L
                    }

                    if (srcAudioTrack != -1 && audioTrackIndex != -1) {
                        extractor.selectTrack(srcAudioTrack)
                        while (true) {
                            bufferInfo.offset = 0
                            bufferInfo.size = extractor.readSampleData(buffer, 0)
                            if (bufferInfo.size < 0) break
                            val sampleTime = extractor.sampleTime.coerceAtLeast(0L)
                            maxClipAudioPtsUs = maxOf(maxClipAudioPtsUs, sampleTime)
                            bufferInfo.presentationTimeUs = audioOffsetUs + sampleTime
                            bufferInfo.flags = extractor.sampleFlags
                            muxer.writeSampleData(audioTrackIndex, buffer, bufferInfo)
                            extractor.advance()
                        }
                        extractor.unselectTrack(srcAudioTrack)
                        audioOffsetUs += maxClipAudioPtsUs + 21_333L
                    }
                } finally {
                    extractor.release()
                }
            }
        } finally {
            if (muxerStarted) {
                runCatching { muxer.stop() }
            }
            muxer.release()
        }

        require(outputFile.exists() && outputFile.length() > 0L) { "Stitched MP4 file is empty." }
        outputFile
    }

    /**
     * Exports a real local MP4 file to the device Downloads/ToonAIStudio folder using MediaStore on Android 10+.
     */
    fun exportMp4ToDownloads(
        context: Context,
        sourceFilePath: String,
        displayFileName: String,
    ): Result<String> = runCatching {
        val source = File(sourceFilePath)
        require(source.exists() && source.length() > 0L) { "Generated MP4 file does not exist on device." }

        val cleanName = if (displayFileName.endsWith(".mp4", ignoreCase = true)) {
            displayFileName
        } else {
            "$displayFileName.mp4"
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, cleanName)
                put(MediaStore.Downloads.MIME_TYPE, "video/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ToonAIStudio")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Unable to create entry in Android Downloads.")
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Unable to write MP4 bytes to Downloads.")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Saved to Downloads/ToonAIStudio/$cleanName"
        } else {
            val appDownloads = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "ToonAIStudio",
            ).apply { mkdirs() }
            val dest = File(appDownloads, cleanName)
            source.copyTo(dest, overwrite = true)
            "Saved to ${dest.absolutePath}"
        }
    }
}
