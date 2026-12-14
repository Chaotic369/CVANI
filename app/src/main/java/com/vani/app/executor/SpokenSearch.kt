package com.vani.app.executor

import android.net.Uri
import android.speech.tts.TextToSpeech
import android.text.Html
import com.vani.app.VaniApp
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** "search X": fetches a short answer in the background (no page is drawn) and speaks it. */
object SpokenSearch {
    private val RX = Regex("^(?:search(?: for)?\\s+(.+)|(.+?)\\s+search (?:karo|kar ke batao|karke batao)|(.*\\b(?:weather|mausam)\\b.*))$")
    private val OTHER = Regex("\\b(?:youtube|spotify|whatsapp|amazon|flipkart|play store|files?|pdf|contacts?|phone|gallery|apps?|messages?)\\b")
    private val http = OkHttpClient.Builder().callTimeout(2500, TimeUnit.MILLISECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TextToSpeech? = null
    private var job: Job? = null

    fun query(t: String): String? {
        val m = RX.matchEntire(t) ?: return null
        val q = m.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.trim() ?: return null
        return q.takeIf { !OTHER.containsMatchIn(it) }
    }

    fun stop() { job?.cancel(); tts?.stop() }

    fun answer(app: VaniApp, q: String) {
        job?.cancel()
        job = scope.launch {
            val text = withContext(Dispatchers.IO) { weather(q) ?: web(q) ?: wiki(q) }
                ?: "I could not find a short answer. Say google $q to see the results."
            app.overlay.updateLive(text.take(160))
            speak(app, text)
        }
    }

    private fun get(url: String): String? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Android)").build()).execute()
            .use { if (it.code == 200) it.body?.string() else null }
    }.getOrNull()

    private fun weather(q: String): String? {
        if (!Regex("\\b(?:weather|mausam)\\b").containsMatchIn(q)) return null
        // Tomorrow and forecasts go to web search: this source gives only current conditions.
        if (Regex("\\b(?:tomorrow|kal|week|forecast)\\b").containsMatchIn(q)) return null
        val place = q.replace(Regex("\\b(?:what|whats|what's|is|the|weather|mausam|in|of|at|today|now|aaj|ka|ki|kaisa|hai|batao|tell|me|like)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return get("https://wttr.in/" + Uri.encode(place) + "?m&format=" + Uri.encode("%l: %C, %t, feels like %f"))
    }

    private fun web(q: String): String? {
        val page = get("https://html.duckduckgo.com/html/?q=" + Uri.encode(q)) ?: return null
        val hit = Regex("class=\"result__snippet\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL).find(page) ?: return null
        return Html.fromHtml(hit.groupValues[1], Html.FROM_HTML_MODE_LEGACY).toString().trim().take(300).ifBlank { null }
    }

    private fun wiki(q: String): String? = runCatching {
        val body = get("https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=1&prop=extracts&exintro=1&explaintext=1&exsentences=2&gsrsearch=" + Uri.encode(q))!!
        val pages = JSONObject(body).getJSONObject("query").getJSONObject("pages")
        pages.getJSONObject(pages.keys().next()).getString("extract").trim().ifBlank { null }
    }.getOrNull()

    private fun speak(app: VaniApp, text: String) {
        fun say() { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "answer") }
        if (tts != null) say()
        else tts = TextToSpeech(app) { if (it == TextToSpeech.SUCCESS) say() else tts = null }
    }
}
