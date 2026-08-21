package com.linuxbr.mobile.data

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.File
import java.util.Locale

 data class RootfsInspection(
    val displayName: String,
    val sizeBytes: Long,
    val format: String,
    val architecture: String,
    val valid: Boolean,
    val warnings: List<String>,
)

class RootfsValidator(private val context: Context? = null) {
    fun inspectFile(file: File): RootfsInspection {
        val name = file.name
        val size = file.length()
        val header = runCatching {
            file.inputStream().use { input ->
                BufferedInputStream(input).use { stream ->
                    val bytes = ByteArray(256)
                    val count = stream.read(bytes)
                    String(bytes, 0, count.coerceAtLeast(0), Charsets.ISO_8859_1)
                }
            }
        }.getOrNull().orEmpty()
        return inspectMetadata(name, size, header)
    }

    fun inspect(uri: Uri): RootfsInspection {
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "rootfs-importado"
        val lower = name.lowercase(Locale.ROOT)
        val size = runCatching {
            requireNotNull(context).contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        val header = runCatching {
            requireNotNull(context).contentResolver.openInputStream(uri)?.use { input ->
                BufferedInputStream(input).use { stream ->
                    val bytes = ByteArray(256)
                    val count = stream.read(bytes)
                    String(bytes, 0, count.coerceAtLeast(0), Charsets.ISO_8859_1)
                }
            }
        }.getOrNull().orEmpty()
        return inspectMetadata(name, size, header)
    }

    private fun inspectMetadata(name: String, size: Long, header: String): RootfsInspection {
        val lower = name.lowercase(Locale.ROOT)
        val format = when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> "tar.gz"
            lower.endsWith(".tar.zst") -> "tar.zst"
            lower.endsWith(".tar") -> "tar"
            lower.endsWith(".zip") -> "zip"
            else -> "desconhecido"
        }
        val architecture = when {
            lower.contains("aarch64") || lower.contains("arm64") || header.contains("aarch64", true) -> "ARM64"
            lower.contains("x86_64") || lower.contains("amd64") -> "x86_64"
            lower.contains("armv7") || lower.contains("armhf") -> "ARM32"
            else -> "não identificada"
        }
        val warnings = buildList {
            if (format == "desconhecido") add("Formato não reconhecido; use tar, tar.gz, tar.zst ou zip.")
            if (architecture != "ARM64" && architecture != "não identificada") add("A arquitetura não é ARM64. Uma camada de compatibilidade pode ser necessária.")
            if (size == 0L) add("O arquivo está vazio.")
            if (size < 0L) add("Não foi possível obter o tamanho antes da leitura completa.")
            add("A validação de checksum depende de um hash fornecido pelo usuário ou pela fonte.")
        }
        return RootfsInspection(
            displayName = name,
            sizeBytes = size,
            format = format,
            architecture = architecture,
            valid = format != "desconhecido" && size != 0L,
            warnings = warnings,
        )
    }
}
