package com.vani.app.executor

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import com.vani.app.VaniApp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The orb card grows into a setting, file or browser panel. In blackout the panel takes the orb's place. */
object MorphPanel {
    private val main = Handler(Looper.getMainLooper())
    private var view: View? = null
    private val closer = Runnable { close() }
    private var keepMs = 4000L

    private fun arg(a: JsonObject, k: String) = (a[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
    private fun kind(name: String) = when {
        name == "system_action" || name == "system_control" -> "setting"
        "file" in name || name == "organizer" -> "files"
        else -> null
    }

    /** Plain web searches open inside the panel. Returns false when there is no overlay to show it on. */
    fun browse(app: VaniApp, name: String, a: JsonObject): Boolean {
        val q = arg(a, "query")
        if (name != "web_search" || q.isBlank() || listOf("app", "site", "engine").any { arg(a, it).isNotBlank() }) return false
        if (!app.overlay.canMorph()) return false
        main.post {
            val web = WebView(app).apply {
                settings.javaScriptEnabled = true
                webViewClient = WebViewClient()
                loadUrl("https://www.google.com/search?q=" + android.net.Uri.encode(q))
                setOnTouchListener { _, _ -> stay(); false }
            }
            show(app, q, web, dp(app, 340), 30_000L)
        }
        return true
    }

    fun start(app: VaniApp, name: String, a: JsonObject) {
        val k = kind(name) ?: return
        main.post {
            val what = arg(a, "action").ifBlank { arg(a, "key") }.ifBlank { arg(a, "query") }.ifBlank { name }
            show(app, what.replace('_', ' '), label(app, "Working…"), LinearLayout.LayoutParams.WRAP_CONTENT, 12_000L)
        }
    }

    fun done(app: VaniApp, name: String, a: JsonObject, ok: Boolean, note: String) {
        val k = kind(name) ?: return
        main.post {
            val title = arg(a, "action").ifBlank { arg(a, "key") }.ifBlank { arg(a, "query") }.ifBlank { name }.replace('_', ' ')
            val body = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
            val paths = if (k == "files") Regex("(?m)^(.+?) \\([^)]*\\):").findAll(note).map { it.groupValues[1] }.take(5).toList() else emptyList()
            val state = arg(a, "state").ifBlank { arg(a, "value") }.lowercase()
            if (k == "setting" && ok && state in listOf("on", "off", "true", "false")) {
                body.addView(Switch(app).apply { text = title; textSize = 15f; setTextColor(ink(app)); isChecked = state == "on" || state == "true"; isEnabled = false })
            } else if (paths.isEmpty()) {
                body.addView(label(app, (if (ok) "✓ " else "✕ ") + note.removePrefix("VERIFIED: ").take(120)))
            }
            paths.forEach { p ->
                body.addView(label(app, "📄 " + p.substringAfterLast('/')).apply {
                    setPadding(0, dp(app, 10), 0, dp(app, 10))
                    setOnClickListener { stay(); runCatching { FileTools.run(app, "open") { key -> if (key == "path") p else "" } } }
                })
            }
            show(app, title, body, LinearLayout.LayoutParams.WRAP_CONTENT, if (paths.isEmpty()) 4000L else 20_000L)
        }
    }

    fun close() {
        main.removeCallbacks(closer)
        val v = view ?: return
        view = null
        VaniApp.get(v.context).overlay.morph(null)
        BlackoutOverlay.panelMode(false, false)
    }

    private fun show(app: VaniApp, title: String, body: View, height: Int, ms: Long) {
        close()
        val dark = BlackoutOverlay.black
        val box = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(app, 14), dp(app, 10), dp(app, 14), dp(app, 10))
            if (dark) background = GradientDrawable().apply { cornerRadius = dp(app, 20).toFloat(); setColor(Color.parseColor("#0C0D10")) }
        }
        box.addView(LinearLayout(app).apply {
            addView(label(app, title).apply { textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(label(app, "✕").apply { setPadding(dp(app, 12), 0, 0, 0); setOnClickListener { close() } })
        })
        box.addView(body, LinearLayout.LayoutParams(-1, height))
        view = box
        keepMs = ms
        BlackoutOverlay.panelMode(true, title.isNotBlank())
        app.overlay.morph(box)
        stay()
    }

    private fun stay() { main.removeCallbacks(closer); main.postDelayed(closer, keepMs) }
    private fun ink(c: Context) = if (BlackoutOverlay.black || (c.applicationContext as VaniApp).latestPrefs.overlayBg.lowercase() != "#ffffff")
        Color.parseColor("#F2F4F8") else Color.parseColor("#111827")
    private fun label(c: Context, s: String) = TextView(c).apply { text = s; textSize = 13f; setTextColor(ink(c)) }
    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
}
