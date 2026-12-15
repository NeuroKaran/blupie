package com.blupie.app.platform.ai

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.OpenableColumns
import com.blupie.app.core.common.CoroutineDispatchers
import com.blupie.app.data.prefs.UserPreferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ModelFileInfo(
    val file: File,
    val displayName: String,
    val sizeBytes: Long,
    val isManagedInternalCopy: Boolean,
)

@Singleton
class AiModelLocator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefsStore: UserPreferencesDataStore,
    private val dispatchers: CoroutineDispatchers,
) {
    private val managedModelsDir: File
        get() = File(context.filesDir, "models")

    private val preferredNames = listOf(
        "gemma3-1b-it-int4.litertlm",
        "gemma-1b-it-int4.litertlm",
        "gemma3-1b-it-int4.literlm",
        "gemma-1b-it-int4.literlm",
    )

    suspend fun resolveAvailableModel(overrideSavedPath: String? = null): ModelFileInfo? =
        withContext(dispatchers.io) {
            val savedPath = overrideSavedPath ?: prefsStore.preferences.first().aiModelPath
            if (!savedPath.isNullOrBlank()) {
                val savedFile = File(savedPath)
                if (isValidReadableModel(savedFile)) {
                    return@withContext toInfo(savedFile)
                }
            }

            // 1. Check app internal models directory (always readable, zero permissions)
            scanDirectoryForModel(managedModelsDir)?.let { return@withContext it }

            // 2. Check app external files directory (/sdcard/Android/data/com.blupie.app/files/...)
            context.getExternalFilesDir(null)?.let { extDir ->
                scanDirectoryForModel(File(extDir, "models"))?.let { return@withContext it }
                scanDirectoryForModel(extDir)?.let { return@withContext it }
            }

            // 3. Check standard Download directories (only works if OS permits direct read)
            val downloadDirs = buildList {
                @Suppress("DEPRECATION")
                add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
                add(File("/sdcard/Download"))
                add(File("/storage/emulated/0/Download"))
                add(File("/data/local/tmp"))
            }
            for (dir in downloadDirs) {
                scanDirectoryForModel(dir)?.let { return@withContext it }
            }

            null
        }

    suspend fun importModelFromUri(
        uri: Uri,
        onProgress: (Float) -> Unit,
    ): Result<ModelFileInfo> = withContext(dispatchers.io) {
        runCatching {
            val (rawName, declaredSize) = queryUriMetadata(uri)
            val displayName = rawName ?: "gemma3-1b-it-int4.litertlm"
            val lower = displayName.lowercase()
            val hasValidExt = lower.endsWith(".litertlm") ||
                lower.endsWith(".literlm") ||
                lower.endsWith(".task")
            if (!hasValidExt && declaredSize in 1 until MIN_VALID_MODEL_BYTES) {
                throw IllegalArgumentException(
                    "Selected file ($displayName) does not look like a .litertlm model.",
                )
            }

            val normalizedName = when {
                lower.endsWith(".literlm") -> displayName.dropLast(8) + ".litertlm"
                else -> displayName
            }.replace(Regex("[^a-zA-Z0-9._-]"), "_")

            val targetDir = managedModelsDir
            if (!targetDir.exists()) {
                targetDir.mkdirs()
            }

            // Check internal storage space before copying ~557MB
            if (declaredSize > 0L) {
                val availableBytes = StatFs(targetDir.absolutePath).availableBytes
                val requiredBytes = declaredSize + STORAGE_SAFETY_HEADROOM_BYTES
                if (availableBytes < requiredBytes) {
                    val availMb = availableBytes / (1024 * 1024)
                    val needMb = requiredBytes / (1024 * 1024)
                    throw IllegalStateException(
                        "Not enough storage (${availMb}MB free, need ${needMb}MB to import $normalizedName).",
                    )
                }
            }

            val destFile = File(targetDir, normalizedName)
            val tempFile = File(targetDir, "$normalizedName.importing.tmp")
            if (tempFile.exists()) tempFile.delete()

            try {
                val input = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open the selected file.")
                var copiedBytes = 0L
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                input.use { stream ->
                    FileOutputStream(tempFile).use { out ->
                        while (true) {
                            val read = stream.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            copiedBytes += read
                            if (declaredSize > 0L) {
                                onProgress((copiedBytes.toFloat() / declaredSize.toFloat()).coerceIn(0f, 0.99f))
                            }
                        }
                        out.flush()
                    }
                }

                if (copiedBytes < MIN_VALID_MODEL_BYTES) {
                    throw IllegalArgumentException(
                        "File is too small (${copiedBytes / 1024}KB) to be a valid Gemma 1B model.",
                    )
                }

                // Clear older managed copies so we don't duplicate 557MB files in internal storage
                targetDir.listFiles()?.forEach { existing ->
                    if (existing != tempFile && existing != destFile) {
                        existing.delete()
                    }
                }
                if (destFile.exists()) destFile.delete()
                if (!tempFile.renameTo(destFile)) {
                    throw IllegalStateException("Failed to finalize model file in app storage.")
                }
                onProgress(1f)
            } finally {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }

            prefsStore.setAiModelPath(destFile.absolutePath)
            toInfo(destFile)
        }
    }

    suspend fun deleteManagedInternalModel(): Boolean = withContext(dispatchers.io) {
        var deletedAny = false
        managedModelsDir.listFiles()?.forEach { file ->
            if (file.delete()) deletedAny = true
        }
        prefsStore.setAiModelPath(null)
        deletedAny
    }

    private fun scanDirectoryForModel(dir: File): ModelFileInfo? {
        if (!dir.exists() || !dir.isDirectory) return null
        for (name in preferredNames) {
            val candidate = File(dir, name)
            if (isValidReadableModel(candidate)) {
                return toInfo(candidate)
            }
        }
        val anyLitert = dir.listFiles()
            ?.firstOrNull { file ->
                val lower = file.name.lowercase()
                (lower.endsWith(".litertlm") || lower.endsWith(".literlm")) &&
                    isValidReadableModel(file)
            }
        return anyLitert?.let(::toInfo)
    }

    private fun isValidReadableModel(file: File): Boolean =
        file.exists() && file.isFile && file.canRead() && file.length() >= MIN_VALID_MODEL_BYTES

    private fun toInfo(file: File): ModelFileInfo {
        val managed = runCatching {
            file.canonicalPath.startsWith(managedModelsDir.canonicalPath)
        }.getOrDefault(false)
        return ModelFileInfo(
            file = file,
            displayName = file.name,
            sizeBytes = file.length(),
            isManagedInternalCopy = managed,
        )
    }

    private fun queryUriMetadata(uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = -1L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) name = cursor.getString(nameIdx)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    companion object {
        private const val MIN_VALID_MODEL_BYTES = 10_000_000L // 10 MB minimum sanity floor
        private const val STORAGE_SAFETY_HEADROOM_BYTES = 100L * 1024L * 1024L // 100 MB safety buffer
        private const val COPY_BUFFER_BYTES = 256 * 1024 // 256 KB buffer keeps RAM flat
    }
}

