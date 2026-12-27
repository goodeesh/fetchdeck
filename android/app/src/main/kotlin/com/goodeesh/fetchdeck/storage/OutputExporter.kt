package com.goodeesh.fetchdeck.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException

/**
 * Exports completed staging files into Download/FetchDeck via MediaStore
 * (or a user-picked SAF tree URI) with zero legacy storage permissions.
 */
object OutputExporter {
    private const val SUBFOLDER = "FetchDeck"

    fun sanitizeFileName(raw: String, fallback: String = "download"): String {
        val cleaned = raw
            .replace(Regex("""[/\\:*?"<>|\u0000-\u001F]"""), "_")
            .trim()
            .trim('.')
        return if (cleaned.isEmpty()) fallback else cleaned.take(180)
    }

    fun guessMimeType(fileName: String, fallback: String? = null): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mapped = if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        } else {
            null
        }
        return mapped ?: fallback?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
    }

    fun exportFile(
        context: Context,
        source: File,
        desiredName: String,
        mimeType: String?,
        destinationTreeUri: String?,
        relativeSubdir: String? = null,
    ): String {
        val safeName = sanitizeFileName(desiredName, source.name.ifEmpty { "download" })
        val resolvedMime = guessMimeType(safeName, mimeType)

        if (!destinationTreeUri.isNullOrBlank()) {
            return exportToSafTree(
                context = context,
                source = source,
                treeUri = Uri.parse(destinationTreeUri),
                fileName = safeName,
                mimeType = resolvedMime,
                relativeSubdir = relativeSubdir,
            )
        }

        val resolver = context.contentResolver
        val relPath = buildString {
            append(Environment.DIRECTORY_DOWNLOADS)
            append("/")
            append(SUBFOLDER)
            if (!relativeSubdir.isNullOrBlank()) {
                val safeSub = relativeSubdir
                    .split('/')
                    .filter { it.isNotBlank() && it != "." && it != ".." }
                    .joinToString("/") { sanitizeFileName(it, "folder") }
                if (safeSub.isNotEmpty()) {
                    append("/")
                    append(safeSub)
                }
            }
            append("/")
        }

        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
            put(MediaStore.Downloads.RELATIVE_PATH, relPath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to create MediaStore entry for $safeName")

        try {
            resolver.openOutputStream(uri, "w")?.use { out ->
                source.inputStream().use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } ?: throw IOException("Could not open MediaStore output stream")

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri.toString()
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    fun exportDirectory(
        context: Context,
        rootDir: File,
        folderName: String,
        destinationTreeUri: String?,
        onlyRelativePaths: Set<String>? = null,
    ): String {
        val safeRoot = sanitizeFileName(folderName, "torrent")
        var firstUri: String? = null
        val files = rootDir.walkTopDown().filter { it.isFile }.toList()
        for (file in files) {
            val rel = file.relativeTo(rootDir).invariantSeparatorsPath
            if (onlyRelativePaths != null && rel !in onlyRelativePaths) continue
            val parentRel = file.parentFile?.relativeTo(rootDir)?.invariantSeparatorsPath
                ?.takeIf { it.isNotEmpty() && it != "." }
            val subDir = if (parentRel == null) safeRoot else "$safeRoot/$parentRel"
            val exported = exportFile(
                context = context,
                source = file,
                desiredName = file.name,
                mimeType = null,
                destinationTreeUri = destinationTreeUri,
                relativeSubdir = subDir,
            )
            if (firstUri == null) firstUri = exported
        }
        return firstUri ?: throw IOException("No completed files found in ${rootDir.name}")
    }

    private fun exportToSafTree(
        context: Context,
        source: File,
        treeUri: Uri,
        fileName: String,
        mimeType: String,
        relativeSubdir: String?,
    ): String {
        var dir = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("Selected folder is no longer accessible")

        if (!relativeSubdir.isNullOrBlank()) {
            for (part in relativeSubdir.split('/')) {
                if (part.isBlank() || part == "." || part == "..") continue
                val safePart = sanitizeFileName(part, "folder")
                dir = dir.findFile(safePart)
                    ?: dir.createDirectory(safePart)
                    ?: throw IOException("Cannot create subfolder $safePart")
            }
        }

        val target = dir.createFile(mimeType, fileName)
            ?: throw IOException("Cannot create file $fileName in selected folder")

        context.contentResolver.openOutputStream(target.uri, "w")?.use { out ->
            source.inputStream().use { input ->
                input.copyTo(out, bufferSize = 64 * 1024)
            }
        } ?: throw IOException("Cannot write to $fileName in selected folder")

        return target.uri.toString()
    }
}
