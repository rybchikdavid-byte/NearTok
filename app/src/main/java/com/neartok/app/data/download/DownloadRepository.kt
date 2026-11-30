package com.neartok.app.data.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.neartok.app.core.model.DownloadRecord
import com.neartok.app.core.model.DownloadRequest
import com.neartok.app.domain.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadStore @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
) {
    private val file = File(context.filesDir, "downloads.json")
    private val lock = Any()
    private val serializer = ListSerializer(DownloadRecord.serializer())

    private val _records = MutableStateFlow(loadFromDisk())
    val records: StateFlow<List<DownloadRecord>> = _records.asStateFlow()

    fun add(record: DownloadRecord) = synchronized(lock) {
        val updated = (_records.value.filterNot { it.id == record.id } + record)
            .sortedByDescending { it.completedAt }
        _records.value = updated
        persist(updated)
    }

    fun remove(id: String) = synchronized(lock) {
        val updated = _records.value.filterNot { it.id == id }
        _records.value = updated
        persist(updated)
    }

    fun clear() = synchronized(lock) {
        _records.value = emptyList()
        persist(emptyList())
    }

    private fun loadFromDisk(): List<DownloadRecord> {
        if (!file.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, file.readText())
        }.getOrDefault(emptyList())
    }

    private fun persist(records: List<DownloadRecord>) {
        runCatching { file.writeText(json.encodeToString(serializer, records)) }
    }
}

object DownloadProgressStore {
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    fun update(id: String, value: Float) {
        _progress.value = _progress.value + (id to value.coerceIn(0f, 1f))
    }

    fun remove(id: String) {
        _progress.value = _progress.value - id
    }
}

@Singleton
class DefaultDownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workManager: WorkManager,
    private val json: Json,
    private val store: DownloadStore,
) : DownloadRepository {

    override val downloads: StateFlow<List<DownloadRecord>> = store.records
    override val progress: StateFlow<Map<String, Float>> = DownloadProgressStore.progress

    override suspend fun enqueue(request: DownloadRequest): String {
        val workId = "download_${request.id}"
        val input = workDataOf(
            DownloadWorker.KEY_REQUEST to json.encodeToString(DownloadRequest.serializer(), request),
        )
        val work = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(input)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .addTag(DownloadWorker.TAG)
            .build()

        workManager.enqueueUniqueWork(workId, ExistingWorkPolicy.REPLACE, work)
        DownloadProgressStore.update(request.id, 0f)
        return workId
    }

    override suspend fun cancel(workId: String) {
        workManager.cancelUniqueWork(workId)
        DownloadProgressStore.remove(workId.removePrefix("download_"))
    }

    override suspend fun clearHistory() {
        store.clear()
    }
}
