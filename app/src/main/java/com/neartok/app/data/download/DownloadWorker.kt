package com.neartok.app.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.neartok.app.MainActivity
import com.neartok.app.core.model.DownloadKind
import com.neartok.app.core.model.DownloadRecord
import com.neartok.app.core.model.DownloadRequest
import com.neartok.app.data.feed.TikTokApi
import com.neartok.app.data.plugin.BipPluginEngine
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.OutputStream

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val json: Json,
    private val okHttpClient: OkHttpClient,
    private val api: TikTokApi,
    private val store: DownloadStore,
    private val pluginEngine: BipPluginEngine,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val request = inputData.getString(KEY_REQUEST)
            ?.let { raw ->
                runCatching {
                    json.decodeFromString(DownloadRequest.serializer(), raw)
                }.getOrNull()
            }
            ?: return Result.failure(workDataOf(KEY_ERROR to "Нет данных запроса"))

        runCatching { setForeground(createForegroundInfo(request, 0f)) }

        return try {
            val url = resolveUrl(request)
            if (url.isBlank()) error("Не удалось получить ссылку на файл")

            val meta = targetMeta(request.kind)
            val fileName = request.fileNameBase + meta.extension
            val target = createTarget(fileName, meta.mime, meta.relativePath)

            val size = try {
                when (request.kind) {
                    DownloadKind.VIDEO, DownloadKind.COVER -> downloadToTarget(request, url, target.output)
                    DownloadKind.AUDIO -> downloadAudio(request, url, target.output)
                    DownloadKind.SUBTITLES -> downloadSubtitles(request, url, target.output)
                }
            } finally {
                runCatching { target.output.close() }
            }

            target.finish()
            store.add(
                DownloadRecord(
                    id = request.id,
                    videoId = request.videoId,
                    title = request.title,
                    kind = request.kind,
                    uri = target.uri.toString(),
                    fileName = fileName,
                    sizeBytes = size,
                    completedAt = System.currentTimeMillis(),
                ),
            )
            DownloadProgressStore.remove(request.id)
            notifyFinished(request, success = true, message = fileName)
            Result.success(workDataOf(KEY_RESULT_URI to target.uri.toString()))
        } catch (cancel: CancellationException) {
            DownloadProgressStore.remove(request.id)
            throw cancel
        } catch (error: Throwable) {
            DownloadProgressStore.remove(request.id)
            notifyFinished(request, success = false, message = error.message ?: "Ошибка загрузки")
            Result.failure(workDataOf(KEY_ERROR to (error.message ?: "Ошибка загрузки")))
        }
    }

    private suspend fun resolveUrl(request: DownloadRequest): String {
        val url = if (request.directUrl.isNotBlank()) {
            request.directUrl
        } else {
            val detail = api.detail(request.videoId).getOrNull() ?: return ""
            when (request.kind) {
                DownloadKind.VIDEO -> detail.streamUrl
                DownloadKind.AUDIO -> detail.music.url.ifBlank { detail.streamUrl }
                DownloadKind.COVER -> request.coverUrl.ifBlank { detail.coverUrl }
                DownloadKind.SUBTITLES -> request.subtitlesUrl.ifBlank { detail.subtitlesUrl }
            }
        }
        return pluginEngine.overrideDownloadUrl(request.videoId, request.kind.name, url)
    }

    private suspend fun downloadToTarget(
        request: DownloadRequest,
        url: String,
        output: OutputStream,
    ): Long {
        val httpRequest = Request.Builder()
            .url(url)
            .header("Referer", "https://www.tiktok.com/")
            .get()
            .build()

        okHttpClient.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body ?: error("Пустой ответ сервера")
            val total = body.contentLength()
            var downloaded = 0L
            var lastUpdate = 0L

            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    if (isStopped) throw CancellationException("Загрузка отменена")
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    downloaded += read

                    val now = System.currentTimeMillis()
                    if (now - lastUpdate > 400L) {
                        val progress = if (total > 0L) downloaded.toFloat() / total else 0f
                        DownloadProgressStore.update(request.id, progress)
                        setProgress(workDataOf(KEY_PROGRESS to progress))
                        updateNotification(request, progress)
                        lastUpdate = now
                    }
                }
            }
            return downloaded
        }
    }

    private suspend fun downloadAudio(
        request: DownloadRequest,
        url: String,
        output: OutputStream,
    ): Long {
        val videoTemp = File(applicationContext.cacheDir, "nt_audio_${request.id}.mp4")
        val audioTemp = File(applicationContext.cacheDir, "nt_audio_${request.id}.m4a")
        return try {
            videoTemp.outputStream().use { tempOut ->
                downloadToTarget(request, url, tempOut)
            }
            if (!MediaTools.extractAudio(videoTemp, audioTemp)) {
                error("В видео нет аудиодорожки")
            }
            audioTemp.inputStream().use { input ->
                input.copyTo(output)
            }
            audioTemp.length()
        } finally {
            videoTemp.delete()
            audioTemp.delete()
        }
    }

    private suspend fun downloadSubtitles(
        request: DownloadRequest,
        url: String,
        output: OutputStream,
    ): Long {
        val httpRequest = Request.Builder()
            .url(url)
            .header("Referer", "https://www.tiktok.com/")
            .get()
            .build()

        val text = okHttpClient.newCall(httpRequest).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            response.body?.string() ?: error("Пустые субтитры")
        }
        val srt = if (text.trimStart().startsWith("WEBVTT")) MediaTools.vttToSrt(text) else text
        val bytes = srt.toByteArray(Charsets.UTF_8)
        output.write(bytes)
        return bytes.size.toLong()
    }

    // ------------------------------------------------------------------
    // Файлы и уведомления
    // ------------------------------------------------------------------

    private data class TargetMeta(
        val mime: String,
        val extension: String,
        val relativePath: String,
    )

    private fun targetMeta(kind: DownloadKind): TargetMeta = when (kind) {
        DownloadKind.VIDEO -> TargetMeta("video/mp4", ".mp4", "Movies/NearTok")
        DownloadKind.AUDIO -> TargetMeta("audio/mp4", ".m4a", "Music/NearTok")
        DownloadKind.COVER -> TargetMeta("image/jpeg", ".jpg", "Pictures/NearTok")
        DownloadKind.SUBTITLES -> TargetMeta("application/x-subrip", ".srt", "Download/NearTok")
    }

    private class Target(
        val uri: Uri,
        val output: OutputStream,
        private val resolver: ContentResolver,
        private val pending: Boolean,
    ) {
        fun finish() {
            runCatching { output.flush() }
            if (pending) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                runCatching { resolver.update(uri, values, null, null) }
            }
        }
    }

    private fun createTarget(fileName: String, mime: String, relativePath: String): Target {
        val resolver = applicationContext.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = when {
                mime.startsWith("audio/") -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                mime.startsWith("image/") -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                mime.startsWith("video/") -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val uri = resolver.insert(collection, values) ?: error("MediaStore отказал")
            val output = resolver.openOutputStream(uri) ?: error("Не удалось открыть файл")
            return Target(uri, output, resolver, pending = true)
        } else {
            val base = Environment.getExternalStoragePublicDirectory(
                when {
                    mime.startsWith("audio/") -> Environment.DIRECTORY_MUSIC
                    mime.startsWith("image/") -> Environment.DIRECTORY_PICTURES
                    mime.startsWith("video/") -> Environment.DIRECTORY_MOVIES
                    else -> Environment.DIRECTORY_DOWNLOADS
                },
            )
            val dir = File(base, "NearTok").apply { mkdirs() }
            val file = File(dir, fileName)
            return Target(Uri.fromFile(file), file.outputStream(), resolver, pending = false)
        }
    }

    private fun createForegroundInfo(request: DownloadRequest, progress: Float): ForegroundInfo {
        ensureChannel()
        val notification = buildNotification(request, progress, ongoing = true)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        request: DownloadRequest,
        progress: Float,
        ongoing: Boolean,
    ) = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle("NearTok • ${request.kind.title()}")
        .setContentText(request.title.ifBlank { request.fileNameBase }.take(64))
        .setProgress(100, (progress * 100).toInt(), progress <= 0f)
        .setOngoing(ongoing)
        .setOnlyAlertOnce(true)
        .setSilent(true)
        .setContentIntent(mainPendingIntent())
        .build()

    private fun updateNotification(request: DownloadRequest, progress: Float) {
        runCatching {
            NotificationManagerCompat.from(applicationContext)
                .notify(NOTIFICATION_ID, buildNotification(request, progress, ongoing = true))
        }
    }

    private fun notifyFinished(request: DownloadRequest, success: Boolean, message: String) {
        runCatching {
            ensureChannel()
            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(
                    if (success) android.R.drawable.stat_sys_download_done
                    else android.R.drawable.stat_notify_error,
                )
                .setContentTitle(
                    if (success) "NearTok • готово" else "NearTok • ошибка загрузки",
                )
                .setContentText(message.take(80))
                .setAutoCancel(true)
                .setContentIntent(mainPendingIntent())
                .build()
            NotificationManagerCompat.from(applicationContext)
                .notify(NOTIFICATION_ID + 1, notification)
        }
    }

    private fun mainPendingIntent(): PendingIntent {
        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Загрузки NearTok",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Видео, аудио и обложки"
                },
            )
        }
    }

    companion object {
        const val KEY_REQUEST = "download_request"
        const val KEY_PROGRESS = "download_progress"
        const val KEY_ERROR = "download_error"
        const val KEY_RESULT_URI = "download_uri"
        const val TAG = "neartok_download"
        private const val CHANNEL_ID = "neartok_downloads"
        private const val NOTIFICATION_ID = 4101
    }
}

private fun DownloadKind.title(): String = when (this) {
    DownloadKind.VIDEO -> "Видео"
    DownloadKind.AUDIO -> "Аудио"
    DownloadKind.COVER -> "Обложка"
    DownloadKind.SUBTITLES -> "Субтитры"
}
