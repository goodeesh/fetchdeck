package com.goodeesh.fetchdeck.engine

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object ChecksumUtil {
    fun digestStream(input: InputStream, algorithm: String): String {
        val normalized = when (algorithm.uppercase()) {
            "MD5" -> "MD5"
            "SHA1", "SHA-1" -> "SHA-1"
            "SHA256", "SHA-256" -> "SHA-256"
            else -> throw IllegalArgumentException("Unsupported checksum algorithm: $algorithm")
        }
        val md = MessageDigest.getInstance(normalized)
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            md.update(buffer, 0, read)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun digestFile(file: File, algorithm: String): String {
        return file.inputStream().use { digestStream(it, algorithm) }
    }

    fun digestUri(context: Context, uriString: String, algorithm: String): String {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "file" && uri.path != null) {
            digestFile(File(uri.path!!), algorithm)
        } else {
            context.contentResolver.openInputStream(uri)?.use { digestStream(it, algorithm) }
                ?: throw IllegalStateException("Could not open $uriString for checksum verification")
        }
    }
}
