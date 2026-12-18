package com.example.safetyfirst.feeds

import android.content.Context
import android.util.Log
import com.example.safetyfirst.threat.BlocklistIndex
import com.example.safetyfirst.threat.ThreatEngine
import com.example.safetyfirst.ui.AppPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** What the app knows about one feed, shown on the Settings screen. */
data class FeedStatus(
    val source: FeedSource,
    val enabled: Boolean,
    val domainCount: Int,
    val lastChecked: Long,
    val lastChanged: Long,
    val error: String?,
)

/**
 * Downloads feeds straight from their publishers and turns them into BlocklistIndex files.
 *
 * Every check is a conditional GET (If-None-Match / If-Modified-Since). If the publisher
 * hasn't released a new version the server answers "304 Not Modified" with no body, so
 * checking often is cheap and we only download when a list is actually published.
 */
object FeedRepository {
    private const val TAG = "FeedRepository"
    private const val META = "feed_meta"
    private val mutex = Mutex()

    private val _status = MutableStateFlow<List<FeedStatus>>(emptyList())
    val status: StateFlow<List<FeedStatus>> = _status.asStateFlow()

    private val _updating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = _updating.asStateFlow()

    private fun dir(context: Context) = File(context.filesDir, "feeds").apply { mkdirs() }
    private fun indexFile(context: Context, id: String) = File(dir(context), "$id.idx")
    private fun meta(context: Context) = context.getSharedPreferences(META, Context.MODE_PRIVATE)

    /** Loads whatever indexes are already on disk into the engine. Fast; no network. */
    fun loadCached(context: Context) {
        val indexes = HashMap<String, BlocklistIndex>()
        for (src in FeedSource.ALL) {
            if (!AppPrefs.isFeedEnabled(context, src.id)) continue
            val f = indexFile(context, src.id)
            if (!f.exists()) continue
            try {
                indexes[src.id] = BlocklistIndex.readFrom(f)
            } catch (e: Exception) {
                Log.w(TAG, "Corrupt index for ${src.id}, will re-download", e)
                f.delete()
                meta(context).edit().remove("${src.id}.etag").remove("${src.id}.lastmod").apply()
            }
        }
        ThreatEngine.setFeeds(indexes)
        publishStatus(context)
    }

    /**
     * Checks every enabled feed and downloads the ones that changed.
     * @return true if every enabled feed was checked without error.
     */
    suspend fun refresh(context: Context, force: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            _updating.value = true
            var ok = true
            try {
                for (src in FeedSource.ALL) {
                    if (!AppPrefs.isFeedEnabled(context, src.id)) continue
                    ok = refreshOne(context, src, force) && ok
                }
                loadCached(context)
            } finally {
                _updating.value = false
            }
            ok
        }
    }

    private fun refreshOne(context: Context, src: FeedSource, force: Boolean): Boolean {
        val m = meta(context)
        val idx = indexFile(context, src.id)
        val conn = URL(src.url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "SafetyFirst/1.0 (Android; +https://github.com/Vetra-Nyx/mobile-threat-blocker)")
            if (!force && idx.exists()) {
                m.getString("${src.id}.etag", null)?.let { conn.setRequestProperty("If-None-Match", it) }
                m.getString("${src.id}.lastmod", null)?.let { conn.setRequestProperty("If-Modified-Since", it) }
            }
            val now = System.currentTimeMillis()
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> {
                    Log.d(TAG, "${src.id}: not modified")
                    m.edit().putLong("${src.id}.checked", now).remove("${src.id}.error").apply()
                }
                HttpURLConnection.HTTP_OK -> {
                    val domains = conn.inputStream.bufferedReader().useLines { FeedParser.parse(it) }
                    // A feed that suddenly comes back nearly empty is more likely broken than clean.
                    if (domains.size < 10) error("Feed returned only ${domains.size} domains")
                    val index = BlocklistIndex.of(domains)
                    index.writeTo(idx)
                    m.edit()
                        .putString("${src.id}.etag", conn.getHeaderField("ETag"))
                        .putString("${src.id}.lastmod", conn.getHeaderField("Last-Modified"))
                        .putInt("${src.id}.count", index.size)
                        .putLong("${src.id}.checked", now)
                        .putLong("${src.id}.changed", now)
                        .remove("${src.id}.error")
                        .apply()
                    Log.i(TAG, "${src.id}: ${index.size} domains")
                }
                else -> error("HTTP $code")
            }
            return true
        } catch (e: Exception) {
            Log.w(TAG, "${src.id}: refresh failed", e)
            m.edit().putString("${src.id}.error", e.message ?: e.javaClass.simpleName).apply()
            return false
        } finally {
            conn.disconnect()
        }
    }

    fun hasAnyData(context: Context) = FeedSource.ALL.any { indexFile(context, it.id).exists() }

    fun publishStatus(context: Context) {
        val m = meta(context)
        _status.value = FeedSource.ALL.map { src ->
            FeedStatus(
                source = src,
                enabled = AppPrefs.isFeedEnabled(context, src.id),
                domainCount = if (indexFile(context, src.id).exists()) m.getInt("${src.id}.count", 0) else 0,
                lastChecked = m.getLong("${src.id}.checked", 0),
                lastChanged = m.getLong("${src.id}.changed", 0),
                error = m.getString("${src.id}.error", null),
            )
        }
    }
}
