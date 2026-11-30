package com.neartok.app.domain

import android.net.Uri
import com.neartok.app.core.model.AiFigure
import com.neartok.app.core.model.Comment
import com.neartok.app.core.model.DownloadRecord
import com.neartok.app.core.model.DownloadRequest
import com.neartok.app.core.model.FeedFilter
import com.neartok.app.core.model.RegionConfig
import com.neartok.app.core.model.VideoPost
import kotlinx.coroutines.flow.StateFlow
import java.io.File

interface FeedRepository {
    suspend fun loadFeed(filter: FeedFilter, region: RegionConfig): List<VideoPost>
    suspend fun loadComments(videoId: String): List<Comment>
}

interface DownloadRepository {
    val downloads: StateFlow<List<DownloadRecord>>
    val progress: StateFlow<Map<String, Float>>
    suspend fun enqueue(request: DownloadRequest): String
    suspend fun cancel(workId: String)
    suspend fun clearHistory()
}

interface AiFigureRepository {
    val figures: StateFlow<List<AiFigure>>
    suspend fun refresh()
    suspend fun importPackage(uri: Uri): Result<AiFigure>
    suspend fun exportPackage(id: String): Result<File>
    suspend fun delete(id: String)
    suspend fun sendToServer(figureId: String, videoFile: File, audioFile: File? = null): Result<String>
    fun fileFor(figureId: String, relativePath: String): File?
}
