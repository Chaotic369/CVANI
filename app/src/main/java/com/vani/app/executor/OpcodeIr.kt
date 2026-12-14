package com.vani.app.executor

/**
 * One Gemini call plans the whole task as a single opcode line, and the phone runs it as a batch. (Ported idea: SelfPatch OpcodeIrEngine.)
 *
 *   K:TORCH_ON;K:VOLUME_SET|music|40;O:settings;E:battery
 *
 * Grammar, one op per ';':
 *   O:<app name or package>     open the app
 *   E:<label>                   tap the element with this label (found in the in-memory screen index)
 *   I:<text> / I0:<text>        type into the open field and press Enter / type only
 *   S:<u|d|l|r>                 scroll up / down / left / right
 *   K:<OP>[|a[|b]]              phone control, see [system]
 *   Q:<app>|<query>             search in an app (youtube, spotify, maps, web ...)
 *   U:<url>                     open a link
 *   B / H / R                   back / home / recents
 *   N                           nothing to do (not a phone command)
 *
 * Pure Kotlin: no Android here, so it is unit-tested on a JVM. There is NO wait op: the batch never sleeps. When a step needs the
 * screen of an app that was just opened, the runner waits only until that screen exists (event-driven), never a fixed time.
 */
object OpcodeIr {
    sealed interface Op {
        data class Open(val app: String) : Op
        data class Tap(val label: String) : Op
        data class Type(val text: String, val submit: Boolean) : Op
        data class Scroll(val dir: String) : Op
        /** A phone control, already mapped to the system_action key and value. */
        data class System(val key: String, val value: String) : Op
        data class Search(val target: String, val query: String) : Op
        data class Url(val url: String) : Op
        data class Global(val action: String) : Op
    }

    data class Program(val ops: List<Op>, val noop: Boolean, val bad: Int)

    fun parse(raw: String): Program {
        val line = raw.trim().trim('`').removePrefix("x(c=\"").removeSuffix("\")").trim()
        if (line.isEmpty() || line.equals("N", true) || line.equals("NONE", true) || line.equals("NOOP", true)) return Program(emptyList(), true, 0)
        val ops = ArrayList<Op>(); var bad = 0
        for (part in line.split(';')) {
            val p = part.trim(); if (p.isEmpty()) continue
            val head = p.substringBefore(':').trim().uppercase()
            val arg = if (p.contains(':')) p.substringAfter(':').trim() else ""
            val op: Op? = when (head) {
                "O" -> arg.takeIf { it.isNotEmpty() }?.let { Op.Open(it) }
                "E", "T" -> arg.takeIf { it.isNotEmpty() }?.let { Op.Tap(it) }
                "I" -> arg.takeIf { it.isNotEmpty() }?.let { Op.Type(it, true) }
                "I0" -> arg.takeIf { it.isNotEmpty() }?.let { Op.Type(it, false) }
                "S" -> when (arg.lowercase().take(1)) { "u" -> Op.Scroll("up"); "d" -> Op.Scroll("down"); "l" -> Op.Scroll("left"); "r" -> Op.Scroll("right"); else -> null }
                "K" -> system(arg)
                "Q" -> arg.split('|', limit = 2).let { a -> if (a.size == 2 && a[1].isNotBlank()) Op.Search(a[0].trim().lowercase(), a[1].trim()) else null }
                "U" -> arg.takeIf { it.startsWith("http", true) }?.let { Op.Url(it) }
                "B" -> Op.Global("back")
                "H" -> Op.Global("home")
                "R" -> Op.Global("recents")
                "N" -> null
                else -> null
            }
            if (op != null) ops += op else if (head != "N") bad++
        }
        return Program(ops, ops.isEmpty() && bad == 0, bad)
    }

    /** K:<OP>|a|b to the system_action key and value the phone already understands. Null = unknown op. */
    fun system(arg: String): Op.System? {
        val f = arg.split('|').map { it.trim() }
        val op = f.firstOrNull()?.uppercase()?.replace(' ', '_') ?: return null
        val a = f.getOrNull(1).orEmpty().lowercase()
        val b = f.getOrNull(2).orEmpty().lowercase()
        fun on(key: String, v: Boolean) = Op.System(key, if (v) "on" else "off")
        return when (op) {
            "TORCH_ON", "FLASH_ON", "FLASHLIGHT_ON" -> on("flashlight", true)
            "TORCH_OFF", "FLASH_OFF", "FLASHLIGHT_OFF" -> on("flashlight", false)
            "TORCH_TOGGLE", "TORCH" -> Op.System("flashlight", "toggle")
            "WIFI_ON" -> on("wifi", true); "WIFI_OFF" -> on("wifi", false)
            "BT_ON", "BLUETOOTH_ON" -> on("bluetooth", true); "BT_OFF", "BLUETOOTH_OFF" -> on("bluetooth", false)
            "AIRPLANE_ON" -> on("airplane", true); "AIRPLANE_OFF" -> on("airplane", false)
            "NFC_ON" -> on("nfc", true); "NFC_OFF" -> on("nfc", false)
            "LOCATION_ON", "GPS_ON" -> on("location", true); "LOCATION_OFF", "GPS_OFF" -> on("location", false)
            "HOTSPOT_ON" -> on("hotspot", true); "HOTSPOT_OFF" -> on("hotspot", false)
            "DND_ON" -> on("dnd", true); "DND_OFF" -> on("dnd", false)
            "BATTERY_SAVER_ON" -> on("battery_saver", true); "BATTERY_SAVER_OFF" -> on("battery_saver", false)
            "DARK_ON" -> on("dark_mode", true); "DARK_OFF" -> on("dark_mode", false)
            "MUTE" -> on("mute", true); "UNMUTE" -> on("mute", false)
            "VOLUME_UP" -> Op.System("volume", (a.ifEmpty { "music" }) + ":up")
            "VOLUME_DOWN" -> Op.System("volume", (a.ifEmpty { "music" }) + ":down")
            "VOLUME_MAX" -> Op.System("volume", (a.ifEmpty { "music" }) + ":max")
            "VOLUME_SET" -> if (b.isNotEmpty()) Op.System("volume", "$a:${b.trimEnd('%')}%") else if (a.isNotEmpty()) Op.System("volume", "music:${a.trimEnd('%')}%") else null
            "BRIGHTNESS_SET" -> a.trimEnd('%').toIntOrNull()?.let { Op.System("brightness", it.coerceIn(0, 100).toString()) }
            "BRIGHTNESS_UP" -> Op.System("brightness", "up")
            "BRIGHTNESS_DOWN" -> Op.System("brightness", "down")
            "BRIGHTNESS_MAX" -> Op.System("brightness", "max")
            "BRIGHTNESS_MIN" -> Op.System("brightness", "min")
            "BRIGHTNESS_AUTO" -> Op.System("brightness", "auto")
            else -> null
        }
    }

    /** True when the line is worth running at all: at least one op and nothing it did not understand. A half-understood plan is never run. */
    fun runnable(p: Program): Boolean = !p.noop && p.ops.isNotEmpty() && p.bad == 0

    /** Spoken words that look like a phone task. A sentence with none of them is a question or chat: no planner call is made. */
    private val TASKY = Regex("(?i)\\b(open|launch|start|turn|switch|set|enable|disable|increase|decrease|raise|lower|volume|brightness|mute|unmute|torch|flash|wifi|bluetooth|airplane|hotspot|scroll|swipe|tap|click|press|go|back|home|search|play|show|find|close|put|make|kholo|chalu|band|badhao|kam)\\b")
    fun looksLikeTask(spoken: String): Boolean = spoken.isNotBlank() && TASKY.containsMatchIn(spoken)

    /** System prompt for the single planning call. [apps] are the installed app labels (the only ones O: may name). */
    fun systemPrompt(apps: List<String>): String =
        "You turn one spoken phone command (English, Hindi or Hinglish) into ONE line of opcodes for an Android phone. Output ONLY the line, no words, no quotes, no markdown.\n" +
        "Ops separated by ';': O:<app name> open app | E:<visible label> tap that label | I:<text> type then Enter | I0:<text> type only | S:<u|d|l|r> scroll | " +
        "K:<OP>[|a[|b]] phone control: TORCH_ON TORCH_OFF WIFI_ON WIFI_OFF BT_ON BT_OFF AIRPLANE_ON AIRPLANE_OFF HOTSPOT_ON HOTSPOT_OFF DND_ON DND_OFF LOCATION_ON LOCATION_OFF " +
        "MUTE UNMUTE VOLUME_UP VOLUME_DOWN VOLUME_MAX VOLUME_SET|music|40 BRIGHTNESS_SET|60 BRIGHTNESS_UP BRIGHTNESS_DOWN | Q:<youtube|spotify|maps|web>|<query> search | U:<url> | B back | H home | R recents | N not a phone command.\n" +
        "Do every part of the command in order, in one line. Never type passwords. Never pay, send money or delete. If any part is not a phone action output N.\n" +
        "Installed apps for O: ${apps.take(150).joinToString(", ")}.\n" +
        "Example: \"torch on, volume 40 and open settings battery\" -> K:TORCH_ON;K:VOLUME_SET|music|40;O:Settings;E:Battery"
}
