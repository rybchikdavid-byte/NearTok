package com.neartok.app.data.figures

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.neartok.app.core.model.AiFigure
import com.neartok.app.core.util.isSafeZipEntry
import com.neartok.app.core.util.safeResolve
import com.neartok.app.data.prefs.CustomizationStore
import com.neartok.app.domain.AiFigureRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class FigureDescriptor(
    val name: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
)

/**
 * Каталог «Фигур для ИИ»: пакеты ZIP с figure.json, превью, моделью,
 * голосовым профилем, конфигом и референсами.
 */
@Singleton
class DefaultAiFigureRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val json: Json,
    private val okHttpClient: OkHttpClient,
    private val customizationStore: CustomizationStore,
) : AiFigureRepository {

    private val root = File(context.filesDir, "figures").apply { mkdirs() }
    private val catalogFile = File(root, "catalog.json")
    private val serializer = ListSerializer(AiFigure.serializer())
    private val lock = Any()

    private val _figures = MutableStateFlow(loadCatalog())
    override val figures: StateFlow<List<AiFigure>> = _figures.asStateFlow()

    override suspend fun refresh() = withContext(Dispatchers.IO) {
        val existing = loadCatalog().filter { File(root, it.id).isDirectory }
        synchronized(lock) {
            _figures.value = existing
            persist(existing)
        }
    }

    override suspend fun importPackage(uri: Uri): Result<AiFigure> = withContext(Dispatchers.IO) {
        runCatching {
            val temp = File(context.cacheDir, "figure_import_${System.currentTimeMillis()}.zip")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: error("Не удалось открыть пакет фигуры")

                if (temp.length() > MAX_PACKAGE_BYTES) error("Пакет больше 256 МБ")
                importZip(temp)
            } finally {
                temp.delete()
            }
        }
    }

    override suspend fun exportPackage(id: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val figure = _figures.value.firstOrNull { it.id == id }
                ?: error("Фигура не найдена")
            val dir = File(root, id)
            if (!dir.isDirectory) error("Файлы фигуры отсутствуют")

            val exportDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir,
                "NearTok/figures",
            ).apply { mkdirs() }
            val safeName = figure.name.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(40)
            val out = File(exportDir, "${safeName}_${id}.zip")

            ZipOutputStream(out.outputStream().buffered()).use { zip ->
                val descriptor = FigureDescriptor(figure.name, figure.description, figure.tags)
                zip.putNextEntry(ZipEntry("figure.json"))
                zip.write(json.encodeToString(FigureDescriptor.serializer(), descriptor).toByteArray())
                zip.closeEntry()

                dir.walkTopDown()
                    .filter { it.isFile && it.name != "catalog.json" }
                    .forEach { file ->
                        val name = file.relativeTo(dir).invariantSeparatorsPath
                        zip.putNextEntry(ZipEntry(name))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
            }
            out
        }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        File(root, id).deleteRecursively()
        synchronized(lock) {
            val updated = _figures.value.filterNot { it.id == id }
            _figures.value = updated
            persist(updated)
        }
    }

    override suspend fun sendToServer(
        figureId: String,
        videoFile: File,
        audioFile: File?,
    ): Result<String> = withContext(Dispatchers.IO) {
        val config = customizationStore.config.value
        val endpoint = config.aiEndpoint.trim()
        if (endpoint.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Укажите endpoint ИИ-сервера в настройках NearTok"),
            )
        }
        val figure = _figures.value.firstOrNull { it.id == figureId }
            ?: return@withContext Result.failure(IllegalArgumentException("Фигура не найдена"))
        if (!videoFile.isFile) {
            return@withContext Result.failure(IllegalArgumentException("Видео для отправки не найдено"))
        }

        runCatching {
            val dir = File(root, figure.id)
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("figure", json.encodeToString(AiFigure.serializer(), figure))

            if (figure.configFile.isNotBlank()) {
                val configFile = File(dir, figure.configFile)
                if (configFile.isFile) {
                    multipart.addFormDataPart("config", configFile.readText())
                }
            }

            multipart.addFormDataPart(
                "video",
                videoFile.name,
                videoFile.asRequestBody("video/mp4".toMediaType()),
            )
            audioFile?.takeIf { it.isFile }?.let { audio ->
                multipart.addFormDataPart(
                    "audio",
                    audio.name,
                    audio.asRequestBody("audio/mp4".toMediaType()),
                )
            }

            listOf(
                "preview" to figure.previewFile,
                "model" to figure.modelFile,
                "voice" to figure.voiceFile,
            ).forEach { (field, relative) ->
                if (relative.isNotBlank()) {
                    val file = File(dir, relative)
                    if (file.isFile) {
                        multipart.addFormDataPart(
                            field,
                            file.name,
                            file.asRequestBody("application/octet-stream".toMediaType()),
                        )
                    }
                }
            }

            figure.referenceFiles.forEach { relative ->
                val file = File(dir, relative)
                if (file.isFile) {
                    multipart.addFormDataPart(
                        "reference",
                        file.name,
                        file.asRequestBody("application/octet-stream".toMediaType()),
                    )
                }
            }

            val request = Request.Builder()
                .url(endpoint)
                .apply {
                    if (config.aiApiKey.isNotBlank()) {
                        header("Authorization", "Bearer ${config.aiApiKey}")
                    }
                }
                .post(multipart.build())
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${text.take(300)}")
                }
                text
            }
        }
    }

    // ------------------------------------------------------------------
    // ZIP
    // ------------------------------------------------------------------

    private fun importZip(zipFile: File): AiFigure {
        val id = UUID.randomUUID().toString().replace("-", "").take(10)
        val staging = File(root, ".staging_$id")
        try {
            var descriptor = FigureDescriptor()
            ZipFile(zipFile).use { zip ->
                val entries = zip.entries().asSequence().toList()
                if (entries.size > MAX_ENTRIES) error("Слишком много файлов в пакете")

                var total = 0L
                entries.forEach { entry ->
                    if (!isSafeZipEntry(entry.name)) error("Небезопасный путь: ${entry.name}")
                    if (!entry.isDirectory) total += entry.size.coerceAtLeast(0L)
                }
                if (total > MAX_UNPACKED_BYTES) error("Распакованный размер больше 512 МБ")

                staging.mkdirs()
                entries.forEach { entry ->
                    val target = safeResolve(staging, entry.name)
                    if (entry.isDirectory) {
                        target.mkdirs()
                        return@forEach
                    }
                    target.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                val descriptorFile = File(staging, "figure.json")
                if (descriptorFile.isFile) {
                    descriptor = runCatching {
                        json.decodeFromString(FigureDescriptor.serializer(), descriptorFile.readText())
                    }.getOrDefault(FigureDescriptor())
                }
            }

            val dir = File(root, id)
            if (!staging.renameTo(dir)) {
                staging.copyRecursively(dir, overwrite = true)
                staging.deleteRecursively()
            }

            val figure = AiFigure(
                id = id,
                name = descriptor.name.ifBlank { zipFile.nameWithoutExtension },
                description = descriptor.description,
                tags = descriptor.tags,
                previewFile = findPreview(dir),
                modelFile = findByExtension(dir, MODEL_EXTENSIONS),
                voiceFile = findByExtension(dir, VOICE_EXTENSIONS),
                configFile = if (File(dir, "config.json").isFile) "config.json" else "",
                referenceFiles = findReferences(dir),
                importedFrom = zipFile.name,
            )
            addToCatalog(figure)
            return figure
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }

    private fun findPreview(dir: File): String {
        val explicit = listOf("preview.png", "preview.jpg", "preview.jpeg", "preview.webp")
            .map { File(dir, it) }
            .firstOrNull { it.isFile }
        if (explicit != null) return explicit.name
        return dir.walkTopDown()
            .maxDepth(2)
            .filter {
                it.isFile &&
                    it.extension.lowercase() in IMAGE_EXTENSIONS &&
                    !it.relativeTo(dir).invariantSeparatorsPath.startsWith("refs/")
            }
            .firstOrNull()
            ?.relativeTo(dir)
            ?.invariantSeparatorsPath
            .orEmpty()
    }

    private fun findByExtension(dir: File, extensions: Set<String>): String =
        dir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in extensions }
            .firstOrNull()
            ?.relativeTo(dir)
            ?.invariantSeparatorsPath
            .orEmpty()

    private fun findReferences(dir: File): List<String> {
        val refs = File(dir, "refs")
        if (!refs.isDirectory) return emptyList()
        return refs.listFiles()
            ?.filter { it.isFile }
            ?.map { "refs/${it.name}" }
            .orEmpty()
    }

    override fun fileFor(figureId: String, relativePath: String): File? {
        if (relativePath.isBlank()) return null
        val file = File(File(root, figureId), relativePath)
        return file.takeIf { it.isFile }
    }

    private fun addToCatalog(figure: AiFigure) = synchronized(lock) {
        val updated = (_figures.value.filterNot { it.id == figure.id } + figure)
            .sortedByDescending { it.createdAt }
        _figures.value = updated
        persist(updated)
    }

    private fun loadCatalog(): List<AiFigure> {
        if (!catalogFile.isFile) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, catalogFile.readText())
        }.getOrDefault(emptyList())
    }

    private fun persist(figures: List<AiFigure>) {
        runCatching { catalogFile.writeText(json.encodeToString(serializer, figures)) }
    }

    private companion object {
        const val MAX_PACKAGE_BYTES = 256L * 1024 * 1024
        const val MAX_UNPACKED_BYTES = 512L * 1024 * 1024
        const val MAX_ENTRIES = 2_000

        val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")
        val MODEL_EXTENSIONS = setOf("glb", "gltf", "obj", "fbx", "vrm", "stl")
        val VOICE_EXTENSIONS = setOf("wav", "mp3", "m4a", "ogg", "flac")
    }
}
