package com.linuxbr.mobile.runtime

import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Paths
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

enum class RootfsArchiveFormat { TAR, TAR_GZ, TAR_XZ, ZIP, UNKNOWN }

data class RootfsExtractionProgress(
    val entryName: String,
    val extractedBytes: Long,
    val sourceBytes: Long,
)

data class RootfsExtractionResult(
    val extractedBytes: Long,
    val files: Int,
    val warnings: List<String>,
)

/**
 * Extrai rootfs em diretório controlado. Entradas absolutas ou com ".." são recusadas
 * para evitar Zip Slip/Tar path traversal. O limite evita arquivos compactados maliciosos.
 */
class RootfsArchiveExtractor(
    private val maxExtractedBytes: Long = 8L * 1024L * 1024L * 1024L,
) {
    companion object {
        fun detect(file: File): RootfsArchiveFormat {
            val byName = when {
                file.name.endsWith(".tar.gz", true) || file.name.endsWith(".tgz", true) -> RootfsArchiveFormat.TAR_GZ
                file.name.endsWith(".tar.xz", true) || file.name.endsWith(".txz", true) -> RootfsArchiveFormat.TAR_XZ
                file.name.endsWith(".tar", true) -> RootfsArchiveFormat.TAR
                file.name.endsWith(".zip", true) -> RootfsArchiveFormat.ZIP
                else -> RootfsArchiveFormat.UNKNOWN
            }
            if (byName != RootfsArchiveFormat.UNKNOWN) return byName
            val header = runCatching {
                FileInputStream(file).use { input -> ByteArray(512).also { input.read(it) } }
            }.getOrNull() ?: return RootfsArchiveFormat.UNKNOWN
            return when {
                header.size >= 2 && header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte() -> RootfsArchiveFormat.TAR_GZ
                header.size >= 6 && header.take(6).toByteArray().contentEquals(byteArrayOf(0xfd.toByte(), 0x37, 0x7a, 0x58, 0x5a, 0x00)) -> RootfsArchiveFormat.TAR_XZ
                header.size >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4b.toByte() -> RootfsArchiveFormat.ZIP
                header.size >= 262 && String(header, 257, 5, Charsets.US_ASCII) == "ustar" -> RootfsArchiveFormat.TAR
                else -> RootfsArchiveFormat.UNKNOWN
            }
        }
    }

    fun extract(source: File, destination: File, onProgress: (RootfsExtractionProgress) -> Unit = {}): RootfsExtractionResult {
        require(source.isFile && source.length() > 0L) { "Arquivo rootfs inválido" }
        require(detect(source) != RootfsArchiveFormat.UNKNOWN) { "Formato de rootfs não suportado" }
        if (!destination.exists() && !destination.mkdirs()) error("Não foi possível criar destino")

        return when (detect(source)) {
            RootfsArchiveFormat.ZIP -> FileInputStream(source).use { extractZip(it, source.length(), destination, onProgress) }
            RootfsArchiveFormat.TAR -> FileInputStream(source).use { extractTar(it, source.length(), destination, onProgress) }
            RootfsArchiveFormat.TAR_GZ -> FileInputStream(source).use { extractTar(GZIPInputStream(BufferedInputStream(it)), source.length(), destination, onProgress) }
            RootfsArchiveFormat.TAR_XZ -> FileInputStream(source).use { extractTar(XZCompressorInputStream(BufferedInputStream(it)), source.length(), destination, onProgress) }
            RootfsArchiveFormat.UNKNOWN -> error("Formato não suportado")
        }
    }

    private fun extractZip(input: InputStream, sourceBytes: Long, root: File, onProgress: (RootfsExtractionProgress) -> Unit): RootfsExtractionResult {
        var total = 0L
        var files = 0
        val warnings = mutableListOf<String>()
        ZipInputStream(BufferedInputStream(input)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val target = safeDestination(root, entry.name)
                if (entry.isDirectory) {
                    if (!target.exists() && !target.mkdirs()) error("Não foi possível criar ${entry.name}")
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { output ->
                        total = copyBounded(zip, output, total, entry.name, sourceBytes, onProgress)
                    }
                    files++
                }
                zip.closeEntry()
            }
        }
        warnings += "ZIP não preserva todos os metadados Unix; prefira tar.gz para rootfs completos."
        return RootfsExtractionResult(total, files, warnings)
    }

    private fun extractTar(input: InputStream, sourceBytes: Long, root: File, onProgress: (RootfsExtractionProgress) -> Unit): RootfsExtractionResult {
        val buffered = BufferedInputStream(input)
        var total = 0L
        var files = 0
        val warnings = mutableListOf<String>()
        while (true) {
            val header = readBlock(buffered) ?: break
            if (header.all { it.toInt() == 0 }) break
            val name = tarName(header)
            if (name.isBlank()) break
            val size = parseOctal(header, 124, 12)
            val type = header[156].toInt().toChar()
            val target = safeDestination(root, name)
            when (type) {
                '\u0000', '0', '7' -> {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { output ->
                        total = copyExactly(buffered, output, size, total, name, sourceBytes, onProgress)
                    }
                    applyMode(target, parseOctal(header, 100, 8).toInt())
                    files++
                }
                '5' -> if (!target.exists() && !target.mkdirs()) error("Não foi possível criar $name")
                '2' -> {
                    val linkTarget = tarString(header, 157, 100)
                    validateLink(root, target, name, linkTarget)
                    target.parentFile?.mkdirs()
                    runCatching { Files.createSymbolicLink(target.toPath(), Paths.get(linkTarget)) }.onFailure {
                        warnings += "Não foi possível restaurar symlink $name: ${it.message}"
                    }
                }
                '1' -> warnings += "Hard link $name não foi restaurado; reextraia de um tar compatível se necessário."
                'x', 'g' -> skipExactly(buffered, size)
                else -> {
                    warnings += "Entrada TAR ignorada: $name (tipo $type)"
                    skipExactly(buffered, size)
                }
            }
            val padding = (512L - (size % 512L)) % 512L
            if (padding > 0L) skipExactly(buffered, padding)
        }
        return RootfsExtractionResult(total, files, warnings)
    }

    private fun safeDestination(root: File, entryName: String): File {
        val normalized = entryName.replace('\\', '/')
        require(normalized.isNotBlank() && !normalized.startsWith('/') && normalized.split('/').none { it == ".." }) { "Entrada insegura: $entryName" }
        val rootPath = root.canonicalFile
        val target = File(rootPath, normalized).canonicalFile
        require(target.path == rootPath.path || target.path.startsWith(rootPath.path + File.separator)) { "Entrada fora do rootfs: $entryName" }
        return target
    }

    private fun validateLink(root: File, target: File, name: String, link: String) {
        require(link.isNotBlank()) { "Symlink inseguro: $name" }
        val rootPath = root.canonicalFile
        val resolved = if (link.startsWith('/')) File(rootPath, link.removePrefix("/")) else File(target.parentFile, link)
        val canonical = resolved.canonicalFile
        require(canonical.path == rootPath.path || canonical.path.startsWith(rootPath.path + File.separator)) { "Symlink fora do rootfs: $name" }
    }

    private fun copyBounded(input: InputStream, output: FileOutputStream, current: Long, name: String, sourceBytes: Long, progress: (RootfsExtractionProgress) -> Unit): Long {
        var total = current
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxExtractedBytes) { "Rootfs excede o limite de extração" }
            output.write(buffer, 0, count)
            progress(RootfsExtractionProgress(name, total, sourceBytes))
        }
        return total
    }

    private fun copyExactly(input: InputStream, output: FileOutputStream, expected: Long, current: Long, name: String, sourceBytes: Long, progress: (RootfsExtractionProgress) -> Unit): Long {
        var remaining = expected
        var total = current
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (remaining > 0L) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            require(count > 0) { "Arquivo TAR truncado em $name" }
            total += count
            require(total <= maxExtractedBytes) { "Rootfs excede o limite de extração" }
            output.write(buffer, 0, count)
            remaining -= count
            progress(RootfsExtractionProgress(name, total, sourceBytes))
        }
        return total
    }

    private fun skipExactly(input: InputStream, expected: Long) {
        var remaining = expected
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) remaining -= skipped else {
                require(input.read() >= 0) { "Arquivo TAR truncado" }
                remaining--
            }
        }
    }

    private fun readBlock(input: InputStream): ByteArray? {
        val block = ByteArray(512)
        var offset = 0
        while (offset < block.size) {
            val count = input.read(block, offset, block.size - offset)
            if (count < 0) return if (offset == 0) null else throw IllegalArgumentException("Cabeçalho TAR truncado")
            offset += count
        }
        return block
    }

    private fun tarName(header: ByteArray): String {
        val name = tarString(header, 0, 100)
        val prefix = tarString(header, 345, 155)
        return if (prefix.isBlank()) name else "$prefix/$name"
    }

    private fun tarString(bytes: ByteArray, offset: Int, size: Int): String {
        val end = (offset until offset + size).firstOrNull { bytes[it].toInt() == 0 } ?: offset + size
        return bytes.copyOfRange(offset, end).toString(Charsets.UTF_8).trim()
    }

    private fun parseOctal(bytes: ByteArray, offset: Int, size: Int): Long = tarString(bytes, offset, size).trim().trim('\u0000', ' ').ifBlank { "0" }.toLongOrNull(8) ?: 0L

    private fun applyMode(file: File, mode: Int) {
        file.setReadable(mode and 0b100_000_000 != 0, false)
        file.setWritable(mode and 0b010_000_000 != 0, false)
        file.setExecutable(mode and 0b001_000_000 != 0, false)
    }
}
