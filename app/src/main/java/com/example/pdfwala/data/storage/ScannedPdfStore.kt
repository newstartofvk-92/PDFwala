package com.example.pdfwala.data.storage

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.UUID

data class StoredPdfFile(
    val contentUri: String,
    val filename: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val pageCount: Int?,
    val mimeType: String = PDF_MIME_TYPE
) {
    companion object {
        const val PDF_MIME_TYPE = "application/pdf"
    }
}

data class StagedPdfFile(
    val stagedFilePath: String,
    val sizeBytes: Long,
    val pageCount: Int
)

class InsufficientStorageException(message: String, cause: Throwable? = null) : IOException(message, cause)
class InvalidScannedPdfException(message: String, cause: Throwable? = null) : IOException(message, cause)
class SourcePdfUnreadableException(message: String, cause: Throwable? = null) : IOException(message, cause)
class StagedPdfMissingException(message: String, cause: Throwable? = null) : IOException(message, cause)

interface ScannedPdfStore {
    suspend fun stageScannedPdf(
        sourceUri: Uri,
        reportedPageCount: Int? = null
    ): StagedPdfFile

    suspend fun promoteStagedToDurable(
        stagedFile: StagedPdfFile,
        desiredFilename: String? = null,
        existingFilenameCheck: (String) -> Boolean = { false }
    ): StoredPdfFile

    suspend fun rollbackDurableToStaging(
        contentUri: String,
        stagedFilePath: String
    ): Boolean

    suspend fun existsStagedFile(stagedFilePath: String): Boolean

    suspend fun deleteStagedFile(stagedFilePath: String)

    suspend fun pruneAbandonedStagingFiles(
        keepStagedFilePath: String? = null,
        maxAgeMillis: Long = DEFAULT_ABANDONED_STAGING_MAX_AGE_MS
    )

    suspend fun copyToDurableStorage(
        sourceUri: Uri,
        desiredFilename: String? = null,
        reportedPageCount: Int? = null,
        existingFilenameCheck: (String) -> Boolean = { false }
    ): StoredPdfFile

    suspend fun deleteDurableCopy(contentUri: String)

    suspend fun cleanupTemporaryUri(sourceUri: Uri)

    companion object {
        const val DEFAULT_ABANDONED_STAGING_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    }
}

class LocalScannedPdfStore(
    private val context: Context,
    private val storageDirectoryProvider: () -> File = {
        File(context.applicationContext.filesDir, SCANNED_PDFS_DIR)
    },
    private val stagingDirectoryProvider: () -> File = {
        File(context.applicationContext.filesDir, SCANNED_STAGING_DIR)
    },
    private val uriForFile: (File) -> Uri = { file ->
        val appContext = context.applicationContext
        FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file
        )
    },
    private val availableBytesProvider: (File) -> Long = { dir ->
        try {
            StatFs(dir.absolutePath).availableBytes
        } catch (_: Throwable) {
            dir.usableSpace
        }
    },
    private val pdfPageCountValidator: (File) -> Int = ::defaultValidatePdfPageCount
) : ScannedPdfStore {

    override suspend fun stageScannedPdf(
        sourceUri: Uri,
        reportedPageCount: Int?
    ): StagedPdfFile = withContext(Dispatchers.IO) {
        val stagingDir = ensureDirectory(stagingDirectoryProvider())
        val queriedSourceSize = querySourceSize(sourceUri)
        if (queriedSourceSize != null && queriedSourceSize > 0L) {
            val requiredBytes = queriedSourceSize + STORAGE_SAFETY_BUFFER_BYTES
            val availableBytes = availableBytesProvider(stagingDir)
            if (availableBytes in 1 until requiredBytes) {
                throw InsufficientStorageException(
                    "Not enough storage space available to save the scanned PDF."
                )
            }
        }

        val tempFile = File.createTempFile("stage_tmp_", ".pdf.tmp", stagingDir)
        val stageFile = File(stagingDir, "stage_${System.currentTimeMillis()}_${UUID.randomUUID()}.pdf")
        var stageSucceeded = false

        try {
            val totalBytes = copyStreamWithPdfHeaderCheck(sourceUri, tempFile)
            if (totalBytes <= 0L) {
                throw InvalidScannedPdfException("The scanned PDF file is empty.")
            }

            // Structural PDF validation BEFORE atomic promotion to stageFile
            val validatedPageCount = validatePdfStructure(tempFile, reportedPageCount)

            if (!tempFile.renameTo(stageFile)) {
                copyFileSynced(tempFile, stageFile)
                tempFile.delete()
            }

            stageSucceeded = true
            StagedPdfFile(
                stagedFilePath = stageFile.canonicalPath,
                sizeBytes = stageFile.length().takeIf { it > 0L } ?: totalBytes,
                pageCount = validatedPageCount
            )
        } catch (e: IOException) {
            if (!stageSucceeded) {
                stageFile.delete()
            }
            if (isStorageFullError(e)) {
                throw InsufficientStorageException(
                    "Device storage is full. Free up space and retry saving.",
                    e
                )
            }
            throw e
        } catch (e: SecurityException) {
            if (!stageSucceeded) {
                stageFile.delete()
            }
            throw SourcePdfUnreadableException("Permission to read the scanned PDF was lost.", e)
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    override suspend fun promoteStagedToDurable(
        stagedFile: StagedPdfFile,
        desiredFilename: String?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile = withContext(Dispatchers.IO) {
        val stagingDir = ensureDirectory(stagingDirectoryProvider()).canonicalFile
        val targetDir = ensureDirectory(storageDirectoryProvider()).canonicalFile
        val sourceFile = resolveSafeFileInDir(stagedFile.stagedFilePath, stagingDir)
            ?: throw StagedPdfMissingException("Staged scanned PDF path is invalid.")

        if (!sourceFile.isFile || sourceFile.length() <= 0L) {
            throw StagedPdfMissingException("The staged scanned PDF is no longer available.")
        }

        val now = System.currentTimeMillis()
        val candidateName = desiredFilename?.takeIf { it.isNotBlank() }
            ?: ScannedPdfFilenameHelper.generateDefaultFilename(now)
        val uniqueFilename = ScannedPdfFilenameHelper.resolveUniqueFilename(candidateName) { name ->
            File(targetDir, name).exists() || existingFilenameCheck(name)
        }

        val finalFile = File(targetDir, uniqueFilename)
        var promoted = false

        try {
            if (!sourceFile.renameTo(finalFile)) {
                val requiredBytes = sourceFile.length() + STORAGE_SAFETY_BUFFER_BYTES
                val availableBytes = availableBytesProvider(targetDir)
                if (availableBytes in 1 until requiredBytes) {
                    throw InsufficientStorageException(
                        "Not enough storage space available to finalize the scanned PDF."
                    )
                }
                copyFileSynced(sourceFile, finalFile)
                sourceFile.delete()
            }

            promoted = true
            val durableUri = uriForFile(finalFile)
            StoredPdfFile(
                contentUri = durableUri.toString(),
                filename = uniqueFilename,
                sizeBytes = finalFile.length().takeIf { it > 0L } ?: stagedFile.sizeBytes,
                lastModifiedMillis = finalFile.lastModified().takeIf { it > 0L } ?: now,
                pageCount = stagedFile.pageCount,
                mimeType = StoredPdfFile.PDF_MIME_TYPE
            )
        } catch (e: IOException) {
            if (!promoted) {
                finalFile.delete()
            }
            if (isStorageFullError(e)) {
                throw InsufficientStorageException(
                    "Device storage is full. Free up space and retry saving.",
                    e
                )
            }
            throw e
        }
    }

    override suspend fun rollbackDurableToStaging(
        contentUri: String,
        stagedFilePath: String
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val targetDir = storageDirectoryProvider().canonicalFile
            val stagingDir = ensureDirectory(stagingDirectoryProvider()).canonicalFile
            val durableFile = resolveDurableFile(contentUri, targetDir)
            val stagingTarget = resolveSafeFileInDir(stagedFilePath, stagingDir)

            if (durableFile != null && durableFile.exists()) {
                if (stagingTarget != null && !stagingTarget.exists()) {
                    if (!durableFile.renameTo(stagingTarget)) {
                        runCatching {
                            copyFileSynced(durableFile, stagingTarget)
                        }
                        durableFile.delete()
                    }
                } else {
                    durableFile.delete()
                }
            }

            stagingTarget != null && stagingTarget.isFile && stagingTarget.length() > 0L
        }.getOrDefault(false)
    }

    override suspend fun existsStagedFile(stagedFilePath: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val stagingDir = stagingDirectoryProvider().canonicalFile
            val file = resolveSafeFileInDir(stagedFilePath, stagingDir) ?: return@withContext false
            file.isFile && file.length() > 0L
        }.getOrDefault(false)
    }

    override suspend fun deleteStagedFile(stagedFilePath: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val stagingDir = stagingDirectoryProvider().canonicalFile
                val file = resolveSafeFileInDir(stagedFilePath, stagingDir) ?: return@runCatching
                if (file.exists()) {
                    file.delete()
                }
            }
        }
    }

    override suspend fun pruneAbandonedStagingFiles(
        keepStagedFilePath: String?,
        maxAgeMillis: Long
    ) {
        withContext(Dispatchers.IO) {
            runCatching {
                val stagingDir = stagingDirectoryProvider().canonicalFile
                if (!stagingDir.isDirectory) return@runCatching
                val keepCanonical = keepStagedFilePath?.let {
                    resolveSafeFileInDir(it, stagingDir)?.canonicalPath
                }
                val cutoff = System.currentTimeMillis() - maxAgeMillis
                stagingDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.canonicalPath != keepCanonical && file.lastModified() < cutoff) {
                        file.delete()
                    }
                }
            }
        }
    }

    override suspend fun copyToDurableStorage(
        sourceUri: Uri,
        desiredFilename: String?,
        reportedPageCount: Int?,
        existingFilenameCheck: (String) -> Boolean
    ): StoredPdfFile {
        val staged = stageScannedPdf(sourceUri, reportedPageCount)
        return try {
            promoteStagedToDurable(
                stagedFile = staged,
                desiredFilename = desiredFilename,
                existingFilenameCheck = existingFilenameCheck
            )
        } catch (t: Throwable) {
            deleteStagedFile(staged.stagedFilePath)
            throw t
        }
    }

    override suspend fun deleteDurableCopy(contentUri: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                val targetDir = storageDirectoryProvider().canonicalFile
                val targetFile = resolveDurableFile(contentUri, targetDir) ?: return@runCatching
                if (targetFile.exists()) {
                    targetFile.delete()
                }
            }
        }
    }

    override suspend fun cleanupTemporaryUri(sourceUri: Uri) {
        withContext(Dispatchers.IO) {
            runCatching {
                when (sourceUri.scheme) {
                    "content" -> {
                        val durableAuthority = "${context.applicationContext.packageName}.fileprovider"
                        if (sourceUri.authority != durableAuthority) {
                            context.contentResolver.delete(sourceUri, null, null)
                        }
                    }
                    "file" -> {
                        val path = sourceUri.path ?: return@runCatching
                        val sourceFile = File(path).canonicalFile
                        val cacheRoot = context.applicationContext.cacheDir.canonicalFile
                        val durableRoot = storageDirectoryProvider().canonicalFile
                        val stagingRoot = stagingDirectoryProvider().canonicalFile
                        val isInCache = sourceFile.path.startsWith(cacheRoot.path + File.separator)
                        val isInDurableDir = sourceFile.path.startsWith(durableRoot.path + File.separator)
                        val isInStagingDir = sourceFile.path.startsWith(stagingRoot.path + File.separator)
                        if (isInCache && !isInDurableDir && !isInStagingDir && sourceFile.exists()) {
                            sourceFile.delete()
                        }
                    }
                }
            }
        }
    }

    private fun validatePdfStructure(file: File, reportedPageCount: Int?): Int {
        val actualPageCount = try {
            pdfPageCountValidator(file)
        } catch (e: InvalidScannedPdfException) {
            throw e
        } catch (e: SecurityException) {
            throw InvalidScannedPdfException("The scanned PDF is encrypted or cannot be rendered.", e)
        } catch (e: IOException) {
            throw InvalidScannedPdfException("The scanned PDF file is corrupted or incomplete.", e)
        } catch (t: Throwable) {
            throw InvalidScannedPdfException("Unable to validate the scanned PDF structure.", t)
        }

        if (actualPageCount <= 0) {
            throw InvalidScannedPdfException("The scanned PDF contains zero pages.")
        }

        if (reportedPageCount != null && reportedPageCount > 0 && actualPageCount != reportedPageCount) {
            throw InvalidScannedPdfException(
                "The scanned PDF page count ($actualPageCount) did not match the expected $reportedPageCount pages."
            )
        }

        return actualPageCount
    }

    private fun copyStreamWithPdfHeaderCheck(sourceUri: Uri, destination: File): Long {
        val inputStream = openSourceInputStream(sourceUri)
            ?: throw SourcePdfUnreadableException("Unable to open the scanned PDF file.")

        return inputStream.use { input ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                val headerBuffer = ByteArray(1024)
                var headerLength = 0
                var totalBytes = 0L

                while (true) {
                    val bytesRead = input.read(buffer)
                    if (bytesRead <= 0) break

                    if (headerLength < headerBuffer.size) {
                        val toCopy = minOf(bytesRead, headerBuffer.size - headerLength)
                        System.arraycopy(buffer, 0, headerBuffer, headerLength, toCopy)
                        headerLength += toCopy
                    }

                    output.write(buffer, 0, bytesRead)
                    totalBytes += bytesRead
                }

                output.flush()
                runCatching { output.fd.sync() }

                if (totalBytes > 0L && !hasPdfSignature(headerBuffer, headerLength)) {
                    throw InvalidScannedPdfException("The generated file is not a valid PDF document.")
                }

                totalBytes
            }
        }
    }

    private fun copyFileSynced(source: File, destination: File) {
        source.inputStream().use { input ->
            FileOutputStream(destination).use { output ->
                input.copyTo(output)
                output.flush()
                runCatching { output.fd.sync() }
            }
        }
    }

    private fun ensureDirectory(dir: File): File {
        if (!dir.exists() && !dir.mkdirs() && !dir.isDirectory) {
            throw IOException("Unable to prepare local storage directory.")
        }
        return dir
    }

    private fun resolveDurableFile(contentUri: String, targetDir: File): File? {
        val parsed = contentUri.toUri()
        val fileName = parsed.lastPathSegment?.takeIf { it.isNotBlank() } ?: return null
        return resolveSafeFileInDir(File(targetDir, fileName).path, targetDir)
    }

    private fun resolveSafeFileInDir(path: String, expectedDir: File): File? {
        val candidate = File(path).canonicalFile
        return if (candidate.parentFile == expectedDir.canonicalFile) candidate else null
    }

    private fun openSourceInputStream(sourceUri: Uri): InputStream? {
        val resolver = context.contentResolver
        return try {
            resolver.openInputStream(sourceUri)
                ?: resolver.openFileDescriptor(sourceUri, "r")?.let { pfd ->
                    ParcelFileDescriptor.AutoCloseInputStream(pfd)
                }
        } catch (e: IOException) {
            throw SourcePdfUnreadableException("Unable to read the scanned PDF file.", e)
        } catch (e: SecurityException) {
            throw SourcePdfUnreadableException("Permission to read the scanned PDF was denied.", e)
        }
    }

    private fun querySourceSize(sourceUri: Uri): Long? {
        if (sourceUri.scheme == "file") {
            val file = sourceUri.path?.let { File(it) }
            return file?.takeIf { it.exists() }?.length()
        }
        return runCatching {
            context.contentResolver.query(
                sourceUri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else null
                } else null
            }
        }.getOrNull()
    }

    private fun hasPdfSignature(buffer: ByteArray, length: Int): Boolean {
        if (length < 5) return false
        val headerString = String(buffer, 0, length, Charsets.ISO_8859_1)
        return headerString.contains("%PDF-")
    }

    private fun isStorageFullError(e: IOException): Boolean {
        if (e is InsufficientStorageException) return true
        val msg = e.message.orEmpty()
        return msg.contains("ENOSPC", ignoreCase = true) ||
            msg.contains("No space left", ignoreCase = true) ||
            msg.contains("Disk full", ignoreCase = true)
    }

    companion object {
        const val SCANNED_PDFS_DIR = "scanned_pdfs"
        const val SCANNED_STAGING_DIR = "scanned_staging"
        private const val STORAGE_SAFETY_BUFFER_BYTES = 64L * 1024L

        fun defaultValidatePdfPageCount(file: File): Int {
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count > 0) {
                        renderer.openPage(0).close()
                    }
                    count
                }
            }
        }
    }
}
