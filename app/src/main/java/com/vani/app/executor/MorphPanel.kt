package com.vani.app.executor

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.*
import com.vani.app.VaniApp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.coroutines.launch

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
        main.post { MiniBrowser.load(app, MiniBrowser.google(q)) }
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
            val key = arg(a, "key").ifBlank { arg(a, "action") }.lowercase()
            val on = if (k == "setting") state(app, key) ?: fromText(arg(a, "value"), note) else null
            if (k == "setting" && ok && key in TOGGLES && on != null) {
                body.addView(toggleRow(app, key, title, on))
            } else if (k == "setting") {
                body.addView(LinearLayout(app).apply {
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    addView(iconView(app, key).apply { background = round(Color.parseColor("#59808691"), dp(app, 22).toFloat()) }, LinearLayout.LayoutParams(dp(app, 44), dp(app, 44)))
                    addView(label(app, (if (ok) "" else "✕ ") + note.removePrefix("VERIFIED: ").take(90)), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(app, 12) })
                })
            } else if (paths.isEmpty()) {
                body.addView(label(app, (if (ok) "✓ " else "✕ ") + note.removePrefix("VERIFIED: ").take(120)))
            }
            paths.forEach { p ->
                body.addView(label(app, "📄 " + p.substringAfterLast('/')).apply {
                    setPadding(0, dp(app, 10), 0, dp(app, 10))
                    setOnClickListener { stay(); runCatching { FileTools.run(app, "open") { key -> if (key == "path") p else "" } } }
                })
            }
            show(app, if (body.childCount == 1 && k == "setting" && key in TOGGLES && on != null) "" else title, body, LinearLayout.LayoutParams.WRAP_CONTENT, if (k == "setting") 8000L else 20_000L)
        }
    }

    fun close() {
        main.removeCallbacks(closer)
        val v = view ?: return
        view = null
        VaniApp.get(v.context).overlay.morph(null)
        BlackoutOverlay.panelMode(false, false)
    }

    fun show(app: VaniApp, title: String, body: View, height: Int, ms: Long) {
        close()
        val dark = BlackoutOverlay.black
        val box = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(app, 14), dp(app, 10), dp(app, 14), dp(app, 10))
            if (dark || !app.overlay.hasCard()) background = GradientDrawable().apply { cornerRadius = dp(app, 26).toFloat(); setColor(Color.parseColor(if (ink(app) == Color.parseColor("#111827")) "#FFFFFF" else "#15171C")); setStroke(dp(app, 1), Color.parseColor("#22FFFFFF")) }
        }
        if (title.isNotBlank()) box.addView(label(app, title.replaceFirstChar { it.uppercase() }).apply {
            textSize = 15f; setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, 0, 0, dp(app, 8))
        })
        box.addView(body, LinearLayout.LayoutParams(-1, height))
        box.alpha = 0f; box.scaleX = 0.92f; box.scaleY = 0.92f; box.translationY = -dp(app, 10).toFloat()
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(260L)
            .setInterpolator(android.view.animation.OvershootInterpolator(1.1f)).start()
        view = box
        keepMs = ms
        BlackoutOverlay.panelMode(true, true)
        app.overlay.morph(box)
        stay()
    }

    private val TOGGLES = setOf("wifi", "bluetooth", "airplane", "hotspot", "flashlight", "torch", "dnd", "rotation")

    /** The phone's real state where Android lets an app read it, otherwise null. */
    private fun state(c: Context, key: String): Boolean? = runCatching {
        val cr = c.contentResolver
        when (key) {
            "wifi" -> c.getSystemService(android.net.wifi.WifiManager::class.java).isWifiEnabled
            "bluetooth" -> android.provider.Settings.Global.getInt(cr, "bluetooth_on") != 0
            "airplane" -> android.provider.Settings.Global.getInt(cr, "airplane_mode_on") != 0
            "rotation" -> android.provider.Settings.System.getInt(cr, "accelerometer_rotation") != 0
            "dnd" -> c.getSystemService(android.app.NotificationManager::class.java).currentInterruptionFilter > 1
            else -> null
        }
    }.getOrNull()

    private fun fromText(value: String, note: String): Boolean? {
        val t = if (value.lowercase() in listOf("on", "off", "true", "false")) value.lowercase() else note.lowercase()
        return when {
            t == "true" || Regex("\\bon\\b").containsMatchIn(t) -> true
            t == "false" || Regex("\\boff\\b").containsMatchIn(t) -> false
            else -> null
        }
    }

    // Material icon shapes on a 24 x 24 grid.
    private val ICONS = mapOf(
        "wifi" to "M1 9l2 2c4.97-4.97 13.03-4.97 18 0l2-2C16.93 2.93 7.08 2.93 1 9zm8 8l3 3 3-3c-1.65-1.66-4.34-1.66-6 0zm-4-4l2 2c2.76-2.76 7.24-2.76 10 0l2-2C15.14 9.14 8.87 9.14 5 13z",
        "bluetooth" to "M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29 4.3-4.29zM13 5.83l1.88 1.88L13 9.59V5.83zm1.88 10.46L13 18.17v-3.76l1.88 1.88z",
        "airplane" to "M21 16v-2l-8-5V3.5c0-.83-.67-1.5-1.5-1.5S10 2.67 10 3.5V9l-8 5v2l8-2.5V19l-2 1.5V22l3.5-1 3.5 1v-1.5L13 19v-5.5l8 2.5z",
        "hotspot" to "M12 11c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm6 2c0-3.31-2.69-6-6-6s-6 2.69-6 6c0 2.22 1.21 4.15 3 5.19l1-1.74c-1.19-.7-2-1.97-2-3.45 0-2.21 1.79-4 4-4s4 1.79 4 4c0 1.48-.81 2.75-2 3.45l1 1.74c1.79-1.04 3-2.97 3-5.19zM12 3C6.48 3 2 7.48 2 13c0 3.7 2.01 6.92 4.99 8.65l1-1.73C5.61 18.53 4 15.96 4 13c0-4.42 3.58-8 8-8s8 3.58 8 8c0 2.96-1.61 5.53-4 6.92l1 1.73c2.99-1.73 5-4.95 5-8.65 0-5.52-4.48-10-10-10z",
        "flashlight" to "M6 2h12v3H6zM6 7v1l2 3v11h8V11l2-3V7H6zm6 8.5c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5z",
        "dnd" to "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm5 11H7v-2h10v2z",
        "rotation" to "M12 6v3l4-4-4-4v3c-4.42 0-8 3.58-8 8 0 1.57.46 3.03 1.24 4.26L6.7 14.8c-.45-.83-.7-1.79-.7-2.8 0-3.31 2.69-6 6-6zm6.76 1.74L17.3 9.2c.44.84.7 1.79.7 2.8 0 3.31-2.69 6-6 6v-3l-4 4 4 4v-3c4.42 0 8-3.58 8-8 0-1.57-.46-3.03-1.24-4.26z",
        "brightness" to "M20 8.69V4h-4.69L12 .69 8.69 4H4v4.69L.69 12 4 15.31V20h4.69L12 23.31 15.31 20H20v-4.69L23.31 12 20 8.69zM12 18c-3.31 0-6-2.69-6-6s2.69-6 6-6 6 2.69 6 6-2.69 6-6 6zm0-10c-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4-1.79-4-4-4z",
        "volume" to "M3 9v6h4l5 5V4L7 9H3zm13.5 3c0-1.77-1.02-3.29-2.5-4.03v8.05c1.48-.73 2.5-2.25 2.5-4.02z",
        "media" to "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z",
        "other" to "M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z",
    )

    private fun iconView(c: Context, key: String): ImageView {
        val name = if (key == "torch") "flashlight" else key
        val path = androidx.core.graphics.PathParser.createPathFromPathData(ICONS[name] ?: ICONS.getValue("other"))
        val shape = android.graphics.drawable.ShapeDrawable(android.graphics.drawable.shapes.PathShape(path, 24f, 24f))
        shape.paint.color = Color.WHITE
        shape.paint.isAntiAlias = true
        return ImageView(c).apply { setImageDrawable(shape); setPadding(dp(c, 11), dp(c, 11), dp(c, 11), dp(c, 11)); scaleType = ImageView.ScaleType.FIT_XY }
    }

    private fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = r }

    /** Icon, name, On/Off and a switch. Tapping anywhere on the row changes the real setting. */
    private fun toggleRow(app: VaniApp, key: String, title: String, start: Boolean): View {
        var on = start
        val accent = runCatching { Color.parseColor(app.latestPrefs.accent) }.getOrDefault(Color.parseColor("#7C5CFF"))
            .let { if (androidx.core.graphics.ColorUtils.calculateLuminance(it) < 0.08) Color.parseColor("#3B82F6") else it }
        val grey = Color.parseColor("#59808691")
        val icon = iconView(app, key)
        val sub = label(app, "").apply { textSize = 12f; alpha = 0.65f }
        val track = FrameLayout(app)
        val thumb = View(app).apply { background = round(Color.WHITE, dp(app, 13).toFloat()); elevation = dp(app, 2).toFloat() }
        track.addView(thumb, FrameLayout.LayoutParams(dp(app, 26), dp(app, 26)).apply { leftMargin = dp(app, 3); topMargin = dp(app, 3) })
        fun paint() {
            sub.text = if (on) "On" else "Off"; sub.setTextColor(if (on) accent else ink(app)); sub.alpha = if (on) 1f else 0.55f
            icon.background = round(if (on) accent else grey, dp(app, 22).toFloat())
            track.background = round(if (on) accent else grey, dp(app, 16).toFloat())
            thumb.animate().translationX(if (on) dp(app, 22).toFloat() else 0f).setDuration(160L).start()
        }
        paint()
        val names = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(app, title.replaceFirstChar { it.uppercase() }).apply { textSize = 16f; setTypeface(typeface, android.graphics.Typeface.BOLD) })
            addView(sub)
        }
        return LinearLayout(app).apply {
            gravity = android.view.Gravity.CENTER_VERTICAL
            background = round(if (ink(app) == Color.parseColor("#111827")) Color.parseColor("#0D111827") else Color.parseColor("#14FFFFFF"), dp(app, 22).toFloat())
            setPadding(dp(app, 12), dp(app, 12), dp(app, 12), dp(app, 12))
            setOnTouchListener { v, e ->
                val s = if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) 0.97f else 1f
                v.animate().scaleX(s).scaleY(s).setDuration(90L).start(); false
            }
            addView(icon, LinearLayout.LayoutParams(dp(app, 44), dp(app, 44)))
            addView(names, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(app, 12) })
            addView(track, LinearLayout.LayoutParams(dp(app, 54), dp(app, 32)))
            setOnClickListener {
                isEnabled = false; on = !on; paint(); stay()
                app.live.scope.launch {
                    app.live.runLocalTool("system_action", kotlinx.serialization.json.buildJsonObject {
                        put("key", kotlinx.serialization.json.JsonPrimitive(key))
                        put("value", kotlinx.serialization.json.JsonPrimitive(if (on) "on" else "off"))
                    })
                }
            }
        }
    }

    fun stay() { main.removeCallbacks(closer); main.postDelayed(closer, keepMs) }
    private fun ink(c: Context) = if (BlackoutOverlay.black || (c.applicationContext as VaniApp).latestPrefs.overlayBg.lowercase() != "#ffffff")
        Color.parseColor("#F2F4F8") else Color.parseColor("#111827")
    private fun label(c: Context, s: String) = TextView(c).apply { text = s; textSize = 13f; setTextColor(ink(c)) }
    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()
}
