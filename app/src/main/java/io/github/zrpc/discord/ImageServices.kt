package io.github.zrpc.discord

import android.content.Context
import io.github.zrpc.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Anonymous public image hosts for gallery images, app icons and album art.
 * Uses the token-free client: the image host never sees anything about your
 * Discord account. Uploaded images are PUBLIC, the UI says so.
 *
 * A finished upload isn't enough: Discord's servers must be able to download the
 * picture too, and they often can't from some hosts. So every link is tried
 * through Discord first, and the next host is used when it doesn't load.
 */
class ImageHost(private val client: OkHttpClient, private val context: Context) {
    private val cache = context.getSharedPreferences("image_host_cache_v3", Context.MODE_PRIVATE)

    /** One upload service. [extra] are its form fields, [keep] is how long its links are reused. */
    private class Host(
        val name: String,
        val url: String,
        val field: String,
        val keep: Long,
        vararg val extra: Pair<String, String>,
    )

    // catbox is last and only for pictures you picked yourself: Discord fails to load most pictures from it.
    private val hosts = listOf(
        Host("atm.rip", "https://atm.rip/up", "file", 6 * 24 * HOUR, "expires" to "7d"),
        Host("qu.ax", "https://qu.ax/upload", "files[]", 6 * 24 * HOUR, "expiry" to "7"),
        Host(CATBOX, "https://catbox.moe/user/api.php", "fileToUpload", 7 * 24 * HOUR, "reqtype" to "fileupload"),
    )

    /** Picture -> value Discord accepted, for this app run. */
    private val ready = ConcurrentHashMap<String, String>()
    /** Links made this run ("host picture" -> link), so a retry doesn't upload again. */
    private val uploaded = ConcurrentHashMap<String, String>()
    /** Hosts that just failed go to the back of the line for a while. */
    private val failedAt = ConcurrentHashMap<String, Long>()

    /**
     * Uploads a picture and returns the image value for the presence, or null.
     * [toDiscord] turns a link into that value (see [AssetResolver]). With [orBroken]
     * a link Discord couldn't load yet is returned when nothing better exists.
     */
    suspend fun upload(
        bytes: ByteArray,
        mime: String = "image/png",
        fileName: String = "image.png",
        orBroken: Boolean = false,
        toDiscord: suspend (String) -> String?,
    ): String? {
        val key = sha256(bytes)
        ready[key]?.let { return it }
        return withContext(Dispatchers.IO) {
            val saved = cache.getString(key, null)?.takeIf { System.currentTimeMillis() < cache.getLong("$key.until", 0) }
            if (saved != null) {
                val value = toDiscord(saved)
                if (value != null && discordLoads(value)) {
                    AppLog.i(TAG, "Using saved link: $saved")
                    ready[key] = value
                    return@withContext value
                }
                AppLog.w(TAG, "Saved link $saved no longer works, uploading again")
                cache.edit().remove(key).remove("$key.until").apply()
            }
            var broken: String? = null
            val usable = hosts.filter { orBroken || it.name != CATBOX }
            for (host in usable.sortedBy { recentlyFailed(it) }) {
                val started = System.currentTimeMillis()
                val link = uploaded["${host.name} $key"] ?: try {
                    // Don't let one slow host hold up the cover.
                    withTimeoutOrNull(UPLOAD_TIMEOUT + bytes.size / MIN_BYTES_PER_MS) { send(host, bytes, mime, fileName) }
                        ?: throw IOException("too slow")
                } catch (e: CancellationException) {
                    throw e // Stop was pressed or the song changed: don't try the next host
                } catch (e: Exception) {
                    AppLog.w(TAG, "Upload to ${host.name} failed", e)
                    failedAt[host.name] = System.currentTimeMillis()
                    continue
                }
                uploaded["${host.name} $key"] = link
                AppLog.i(TAG, "Uploaded $mime, ${bytes.size / 1024} KB in ${System.currentTimeMillis() - started} ms: $link")
                val value = toDiscord(link) ?: continue
                if (discordLoads(value)) {
                    AppLog.i(TAG, "Discord can load it (${System.currentTimeMillis() - started} ms in total)")
                    failedAt.remove(host.name)
                    ready[key] = value
                    cache.edit().putString(key, link).putLong("$key.until", System.currentTimeMillis() + host.keep).apply()
                    return@withContext value
                }
                AppLog.w(TAG, "Discord can't load pictures from ${host.name} right now, trying the next host")
                failedAt[host.name] = System.currentTimeMillis()
                if (broken == null) broken = value
            }
            AppLog.w(TAG, "No image host worked for this picture")
            broken.takeIf { orBroken }
        }
    }

    private fun recentlyFailed(host: Host) = System.currentTimeMillis() - (failedAt[host.name] ?: 0) < FAILED_FOR

    private suspend fun send(host: Host, bytes: ByteArray, mime: String, fileName: String): String {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
        host.extra.forEach { (name, value) -> form.addFormDataPart(name, value) }
        form.addFormDataPart(host.field, fileName, bytes.toRequestBody(mime.toMediaType()))
        val req = Request.Builder().url(host.url).header("User-Agent", "Zrpc").post(form.build()).build()
        val reply = client.newCall(req).await().bodyOrThrow().trim()
        // Some hosts answer with the bare link, others with JSON.
        val link = if (reply.startsWith("{")) JSON_URL.find(reply)?.groupValues?.get(1)?.replace("\\/", "/") else reply
        require(link != null && link.startsWith("https://") && link.none { it.isWhitespace() }) { "unexpected upload response" }
        return link
    }

    /**
     * Asks Discord's image server for the picture the way Discord apps do. Full size
     * and thumbnail are fetched separately on Discord's side, so both must load.
     */
    private suspend fun discordLoads(value: String): Boolean {
        val url = "https://media.discordapp.net/" + value.removePrefix("mp:")
        return coroutineScope {
            val full = async { isImage(url) }
            val thumb = async { isImage("$url?width=160&height=160") }
            full.await() && thumb.await()
        }
    }

    private suspend fun isImage(url: String): Boolean {
        repeat(CHECKS) { attempt ->
            if (attempt > 0) delay(CHECK_GAP)
            try {
                val ok = client.newCall(Request.Builder().url(url).header("User-Agent", "Zrpc").build()).await().use {
                    it.isSuccessful && it.header("Content-Type").orEmpty().startsWith("image/") && it.body?.source()?.request(1) == true
                }
                if (ok) return true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.d(TAG, "Discord check failed: ${e.javaClass.simpleName}")
            }
        }
        return false
    }

    private companion object {
        const val TAG = "ImageHost"
        const val HOUR = 60L * 60 * 1000
        const val FAILED_FOR = 10L * 60 * 1000
        const val CHECKS = 2
        const val UPLOAD_TIMEOUT = 8_000L
        const val MIN_BYTES_PER_MS = 50
        const val CATBOX = "catbox"
        const val CHECK_GAP = 700L
        val JSON_URL = Regex(""""url"\s*:\s*"([^"]+)"""")
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
}

/** Finds an app's public icon URL from its Play Store page (no token involved, cached). */
class PlayStoreIcons(private val client: OkHttpClient, context: Context) {
    private val cache = context.getSharedPreferences("playstore_icon_cache", Context.MODE_PRIVATE)
    private val ogImage = Regex("""<meta[^>]+property="og:image"[^>]+content="([^"]+)"""")

    suspend fun iconUrl(packageName: String): String? {
        cache.getString(packageName, null)?.let { return it.ifEmpty { null } }
        return withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("https://play.google.com/store/apps/details?id=$packageName&hl=en")
                    .build()
                val html = client.newCall(req).await().bodyOrThrow()
                ogImage.find(html)?.groupValues?.get(1)?.replace("&amp;", "&")
            }.getOrNull().also { cache.edit().putString(packageName, it ?: "").apply() }
        }
    }
}
