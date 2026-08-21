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
        val bytes = runCatching {
            file.inputStream().use { input ->
                BufferedInputStream(input).use { stream ->
                    ByteArray(512).also { stream.read(it) }
                }
            }
        }.getOrNull() ?: ByteArray(0)
        return inspectMetadata(name, size, bytes)
    }

    fun inspect(uri: Uri): RootfsInspection {
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "rootfs-importado"
        val size = runCatching {
            requireNotNull(context).contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L
        val bytes = runCatching {
            requireNotNull(context).contentResolver.openInputStream(uri)?.use { input ->
                BufferedInputStream(input).use { stream ->
                    ByteArray(512).also { stream.read(it) }
                }
            }
        }.getOrNull() ?: ByteArray(0)
        return inspectMetadata(name, size, bytes)
    }

    private fun inspectMetadata(name: String, size: Long, bytes: ByteArray): RootfsInspection {
        val lower = name.lowercase(Locale.ROOT)
        val header = String(bytes, Charsets.ISO_8859_1)
        val format = when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> "tar.gz"
            lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> "tar.xz"
            lower.endsWith(".tar.zst") -> "tar.zst não suportado"
            lower.endsWith(".tar") -> "tar"
            lower.endsWith(".zip") -> "zip"
            bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte() -> "tar.gz"
            bytes.size >= 6 && bytes.take(6).toByteArray().contentEquals(byteArrayOf(0xfd.toByte(), 0x37, 0x7a, 0x58, 0x5a, 0x00)) -> "tar.xz"
            bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte() -> "zip"
            bytes.size >= 262 && String(bytes, 257, 5, Charsets.US_ASCII) == "ustar" -> "tar"
            else -> "desconhecido"
        }
        val architecture = when {
            lower.contains("aarch64") || lower.contains("arm64") || header.contains("aarch64", true) -> "ARM64"
            lower.contains("x86_64") || lower.contains("amd64") -> "x86_64"
            lower.contains("armv7") || lower.contains("armhf") -> "ARM32"
            else -> "não identificada"
        }
        val warnings = buildList {
            if (format == "desconhecido") add("Formato não reconhecido; use tar, tar.gz, tar.xz ou zip.")
            if (format == "tar.zst não suportado") add("tar.zst ainda não é suportado pelo extrator; use tar.gz ou tar.xz.")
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
            valid = format !in setOf("desconhecido", "tar.zst não suportado") && size != 0L,
            warnings = warnings,
        )
    }
}
