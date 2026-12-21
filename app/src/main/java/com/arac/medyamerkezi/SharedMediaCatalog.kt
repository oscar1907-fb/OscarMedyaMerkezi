package com.arac.medyamerkezi

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class SharedMediaSource(
    val id: String,
    val name: String,
    val type: String,
    val url: String
)

object SharedMediaCatalog {

    const val CATALOG_URL =
        "https://raw.githubusercontent.com/bkmlojfiloyonetimi-gif/AracMedya-Yayin/main/media_catalog.json"

    private val allowedTypes = setOf("film", "series", "live", "radio")

    private fun cacheFile(context: Context): File =
        File(context.filesDir, "shared_media_catalog.json")

    fun readCached(context: Context): List<SharedMediaSource> {
        val file = cacheFile(context)
        if (!file.isFile) return emptyList()
        return parse(file.readText(Charsets.UTF_8))
    }

    fun fetchAndCache(context: Context): List<SharedMediaSource> {
        val connection = URL(CATALOG_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "AracMedyaMerkezi")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("Ortak kaynak kataloğu HTTP ${connection.responseCode} yanıtı verdi.")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val sources = parse(body)
            val file = cacheFile(context)
            val temporaryFile = File(file.parentFile, "${file.name}.tmp")
            val backupFile = File(file.parentFile, "${file.name}.bak")
            if (backupFile.exists()) {
                if (!file.exists()) {
                    if (!backupFile.renameTo(file)) {
                        temporaryFile.delete()
                        throw IllegalStateException("Önceki ortak kaynak kataloğu önbelleği geri yüklenemedi.")
                    }
                } else if (!backupFile.delete()) {
                    temporaryFile.delete()
                    throw IllegalStateException("Eski ortak kaynak kataloğu önbelleği temizlenemedi.")
                }
            }
            temporaryFile.writeText(body, Charsets.UTF_8)
            val hadCachedFile = file.exists()
            if (hadCachedFile && !file.renameTo(backupFile)) {
                temporaryFile.delete()
                throw IllegalStateException("Ortak kaynak kataloğu önbelleği yedeklenemedi.")
            }
            if (!temporaryFile.renameTo(file)) {
                if (hadCachedFile && !backupFile.renameTo(file)) {
                    throw IllegalStateException("Yeni katalog kaydedilemedi ve önceki katalog geri yüklenemedi.")
                }
                temporaryFile.delete()
                throw IllegalStateException("Ortak kaynak kataloğu önbelleğe kaydedilemedi.")
            }
            backupFile.delete()
            return sources
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(jsonText: String): List<SharedMediaSource> {
        val root = JSONObject(jsonText)
        require(root.optInt("version", 0) == 1) { "Ortak kaynak kataloğu sürümü desteklenmiyor." }
        val entries = root.optJSONArray("sources")
            ?: throw IllegalArgumentException("Ortak kaynak kataloğunda sources alanı bulunamadı.")
        val ids = HashSet<String>()
        val sources = ArrayList<SharedMediaSource>(entries.length())
        for (index in 0 until entries.length()) {
            val entry = entries.optJSONObject(index)
                ?: throw IllegalArgumentException("Ortak kaynak kataloğunda $index. kaynak nesne değil.")
            if (!entry.optBoolean("enabled", false)) continue
            val id = entry.optString("id").trim()
            val name = entry.optString("name").trim()
            val type = entry.optString("type").trim().lowercase(Locale.ROOT)
            val url = entry.optString("url").trim()
            require(id.isNotEmpty() && ids.add(id)) { "Ortak kaynak kataloğunda kaynak kimliği boş veya yinelenmiş." }
            require(name.isNotEmpty()) { "Ortak kaynak kataloğunda kaynak adı boş." }
            require(type in allowedTypes) { "Ortak kaynak kataloğunda desteklenmeyen tür: $type" }
            require(url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)) {
                "Ortak kaynak kataloğundaki '$name' bağlantısı HTTP(S) değil."
            }
            sources.add(SharedMediaSource(id, name, type, url))
        }
        return sources
    }
}
