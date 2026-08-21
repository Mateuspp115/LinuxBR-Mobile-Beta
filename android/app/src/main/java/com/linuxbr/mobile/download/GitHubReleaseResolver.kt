package com.linuxbr.mobile.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

 data class ReleaseAsset(val name: String, val downloadUrl: String, val sizeBytes: Long)

class GitHubReleaseResolver {
    suspend fun latestAssets(repositoryUrl: String): List<ReleaseAsset> = withContext(Dispatchers.IO) {
        val parts = runCatching { URI(repositoryUrl).path.trim('/').split('/') }.getOrNull().orEmpty()
        if (parts.size < 2) return@withContext emptyList()
        val owner = parts.getOrNull(0) ?: return@withContext emptyList()
        val repo = parts.getOrNull(1) ?: return@withContext emptyList()
        val endpoint = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val connection = runCatching { URI(endpoint).toURL().openConnection() as HttpURLConnection }.getOrElse { return@withContext emptyList() }
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            if (connection.responseCode !in 200..299) return@withContext emptyList()
            val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val assets = json.optJSONArray("assets") ?: return@withContext emptyList()
            buildList {
                for (index in 0 until assets.length()) {
                    val item = assets.optJSONObject(index) ?: continue
                    val name = item.optString("name")
                    val url = item.optString("browser_download_url")
                    if (name.isNotBlank() && url.startsWith("https://")) add(ReleaseAsset(name, url, item.optLong("size", -1L)))
                }
            }
        } catch (_: Exception) {
            emptyList()
        } finally {
            connection.disconnect()
        }
    }

    fun chooseForAbi(assets: List<ReleaseAsset>, abi: String): ReleaseAsset? {
        val normalized = abi.lowercase()
        val matching = assets.filter { asset ->
            val name = asset.name.lowercase()
            when {
                normalized.contains("arm64") -> name.contains("arm64") || name.contains("aarch64") || name.contains("universal")
                normalized.contains("armeabi") -> name.contains("arm") && !name.contains("arm64")
                normalized.contains("86_64") -> name.contains("x86_64") || name.contains("amd64")
                normalized.contains("86") -> name.contains("x86") && !name.contains("x86_64")
                else -> false
            }
        }
        return matching.firstOrNull() ?: assets.firstOrNull()
    }
}
