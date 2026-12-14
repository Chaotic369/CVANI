package com.vani.app.assistant

import android.content.Context
import com.vani.app.executor.IntentBypass
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** "play X": cache, then YouTube's internal (unofficial) search, then open the video. */
object SongPlay {
    private val RX = Regex(
        "^(?:play\\s+(?:the\\s+)?(?:song\\s+)?(.+?)(?:\\s+on\\s+youtube)?|(.+?)\\s+(?:song|gaana|gana)\\s+(?:bajao|chalao|play karo))$",
        RegexOption.IGNORE_CASE,
    )
    // Not a song name: media controls, other apps, multi-step requests.
    private val SKIP = Regex(
        "^(?:it|this|that|music|song|a song|video|the video|next|previous|again|pause|game|recording)$" +
            "|\\b(?:spotify|gaana app|wynk|jiosaavn|youtube music|gallery|recording|then)\\b" +
            "|\\band (?:open|send|share|turn|set|call)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val ID = Regex("\"videoRenderer\":\\{\"videoId\":\"([A-Za-z0-9_-]{11})\"")

    private val http = OkHttpClient.Builder().callTimeout(2, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingKey = ""
    private var pending: Deferred<String?>? = null

    fun query(said: String): String? {
        val m = RX.matchEntire(Roman.of(said).trim().trimEnd('.', '!', '?', ',', '।').trim()) ?: return null
        val q = m.groupValues[1].ifBlank { m.groupValues[2] }.trim().lowercase()
        return q.takeIf { it.isNotEmpty() && !SKIP.containsMatchIn(it) }
    }

    /** Opens the TLS connection early, so the real search skips the handshake. */
    fun warm() {
        scope.launch {
            runCatching { http.newCall(Request.Builder().url("https://www.youtube.com/generate_204").build()).execute().close() }
        }
    }

    /** Call with partial speech: searches in the background but never plays. */
    @Synchronized
    fun prefetch(ctx: Context, said: String) {
        val q = query(said) ?: return
        if (q.length < 4 || cached(ctx, q) != null) return
        lookup(ctx, q)
    }

    /** Call with the final speech result. */
    suspend fun play(ctx: Context, q: String): Boolean {
        val id = cached(ctx, q) ?: lookup(ctx, q).await()
        val url = if (id != null) "https://www.youtube.com/watch?v=$id"
        else "https://www.youtube.com/results?search_query=" + android.net.Uri.encode(q)
        val pkg = listOf("app.morphe.android.youtube", "com.google.android.youtube")
            .firstOrNull { ctx.packageManager.getLaunchIntentForPackage(it) != null }
        return withContext(Dispatchers.Main) { IntentBypass.openUrl(ctx, url, pkg) }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("song_ids", Context.MODE_PRIVATE)
    private fun cached(ctx: Context, q: String) = prefs(ctx).getString(q, null)

    @Synchronized
    private fun lookup(ctx: Context, q: String): Deferred<String?> {
        pending?.let { if (pendingKey == q && !(it.isCompleted && cached(ctx, q) == null)) return it }
        pendingKey = q
        return scope.async {
            runCatching { search(q) }.getOrNull()?.also { prefs(ctx).edit().putString(q, it).apply() }
        }.also { pending = it }
    }

    private fun search(q: String): String? {
        val client = JSONObject().put("clientName", "WEB").put("clientVersion", "2.20261201.00.00")
            .put("hl", "en").put("gl", "IN")
        val body = JSONObject().put("context", JSONObject().put("client", client))
            .put("query", q).put("params", "EgIQAQ==") // videos only
        val req = Request.Builder().url("https://www.youtube.com/youtubei/v1/search?prettyPrint=false")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) null else ID.find(r.body?.string().orEmpty())?.groupValues?.get(1)
        }
    }
}
