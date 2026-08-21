package com.linuxbr.mobile.download

import android.content.Context
import com.linuxbr.mobile.data.RemoteComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

sealed interface DownloadResult {
    data class Success(val file: File) : DownloadResult
    data class NeedsRepository(val url: String) : DownloadResult
    data class Failure(val message: String) : DownloadResult
}

data class DownloadProgress(
    val componentId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
) {
    val fraction: Float
        get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

class DownloadManager(context: Context) {
    private val root = File(context.filesDir, "linuxbr-components").apply { mkdirs() }

    companion object {
        fun isAllowedHttpsUrl(value: String): Boolean = runCatching {
            val uri = URI(value.trim())
            uri.scheme == "https" && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    suspend fun download(
        component: RemoteComponent,
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val url = component.downloadUrl ?: return@withContext DownloadResult.NeedsRepository(component.repositoryUrl)
        val uri = runCatching { URI(url) }.getOrNull()
            ?: return@withContext DownloadResult.Failure("URL inválida")
        if (!isAllowedHttpsUrl(url)) return@withContext DownloadResult.Failure("A fonte precisa usar HTTPS")

        val target = File(root, "${component.id}.download")
        val temp = File(root, "${component.id}.part")
        val connection = runCatching { uri.toURL().openConnection() as HttpURLConnection }.getOrElse {
            return@withContext DownloadResult.Failure("Não foi possível abrir a fonte: ${it.message}")
        }
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.instanceFollowRedirects = true
            connection.connect()
            if (connection.responseCode !in 200..299) {
                return@withContext DownloadResult.Failure("Fonte retornou HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong
            connection.inputStream.use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var received = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        received += read
                        onProgress(DownloadProgress(component.id, received, total))
                    }
                }
            }
            if (temp.length() <= 0L) return@withContext DownloadResult.Failure("Arquivo vazio")
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) return@withContext DownloadResult.Failure("Não foi possível finalizar o arquivo")
            DownloadResult.Success(target)
        } catch (error: Exception) {
            temp.delete()
            DownloadResult.Failure(error.message ?: "Falha no download")
        } finally {
            connection.disconnect()
        }
    }

    fun installedFiles(): List<File> = root.listFiles()?.filter(File::isFile).orEmpty()
}
