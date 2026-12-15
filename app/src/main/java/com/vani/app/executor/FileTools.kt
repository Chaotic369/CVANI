package com.vani.app.executor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File

/** Hands voice-tool arguments to [FileOps] and adds the Android parts: storage permission, open and share. */
class VaniShareProvider : FileProvider()

object FileTools {
    internal val APPS = mapOf("whatsapp" to "com.whatsapp", "telegram" to "org.telegram.messenger", "gmail" to "com.google.android.gm", "email" to "com.google.android.gm",
        "bluetooth" to "com.android.bluetooth", "drive" to "com.google.android.apps.docs", "instagram" to "com.instagram.android")

    private fun granted(c: Context) = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED

    @Volatile private var shared: FileOps? = null
    /** One FileOps for the whole app, so "undo" can undo what the last call did, and the file overlay hears every change. */
    private fun sharedOps(): FileOps {
        val root = Environment.getExternalStorageDirectory()
        return shared?.takeIf { it.root == root } ?: FileOps(root, File(root, ".VaniTrash")).also { it.onChange = FileManagerOverlay::onFileEvent; shared = it }
    }

    fun ops(c: Context): FileOps {
        if (!granted(c)) {
            if (Build.VERSION.SDK_INT >= 30) runCatching { c.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${c.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            throw StepFailure("FAILED: Vani needs All files access. I opened the page; ask the user to switch it on for Vani, then repeat the request.")
        }
        return sharedOps()
    }

    internal fun mime(f: File) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
    internal fun uri(c: Context, f: File) = FileProvider.getUriForFile(c, c.packageName + ".share", f)

    /** Same as [ops] but never opens a settings page: null when All files access is not granted (used by background jobs). */
    fun opsOrNull(c: Context): FileOps? {
        if (!granted(c)) return null
        return sharedOps()
    }

    /** Opens Android's share screen for [files] (optionally straight into one app, for example whatsapp). The caller then picks the person and taps Send. */
    fun shareFiles(c: Context, files: List<File>, appName: String): String {
        val t = files.filter { it.isFile }; if (t.isEmpty()) throw StepFailure("FAILED: no file to share.")
        val i = (if (t.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri(c, t[0])).setType(mime(t[0]))
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(t.map { uri(c, it) })).setType("*/*"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val pkg = APPS[appName.lowercase().trim()]
        if (pkg != null) i.setPackage(pkg)
        c.startActivity(if (pkg != null) i else Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "UNCONFIRMED: opened the share screen for ${t.size} file${if (t.size == 1) "" else "s"} (${t.joinToString { it.name }})${if (pkg != null) " in $appName" else ""}. Now pick the person on the screen and tap send, then check the screen."
    }

    /** Calls that only hand a file to another app: the overlay steps aside instead of showing them. */
    private val OTHER_APP = setOf("open", "share", "send")

    fun run(c: Context, op: String, a: (String) -> String): String {
        val o = op.lowercase().trim()
        try {
            when (o) {
                "manager", "open_manager", "file_manager", "files" -> { ops(c); return FileManagerOverlay.open(c, a("path")) }
                "close_manager", "close_files" -> { FileManagerOverlay.close(); return "VERIFIED: closed the file manager." }
            }
            val live = o !in OTHER_APP
            if (live) FileManagerOverlay.begin(c) { hintFolder(c, a("path")) }
            try { return exec(c, o, a) } finally { if (live) FileManagerOverlay.end() }
        } catch (e: FileFailure) { throw StepFailure(e.message ?: "FAILED") }
    }

    /** The folder the overlay should be showing while this call works (null = leave it where it is). */
    private fun hintFolder(c: Context, spec: String): String? = runCatching {
        val fo = ops(c)
        if (spec.isBlank()) return@runCatching null
        val f = fo.resolve(spec)
        fo.displayPath(if (f.isDirectory) f else f.parentFile ?: f)
    }.getOrNull()

    private fun exec(c: Context, op: String, a: (String) -> String): String {
        val fo = ops(c)
        val confirmed = a("confirmed").equals("true", true)
        val path = a("path"); val to = a("to"); val name = a("name"); val pattern = a("pattern")
        val days = a("older_days").toIntOrNull() ?: 0; val mb = a("min_mb").toDoubleOrNull() ?: 0.0
        val bulk = pattern.isNotBlank() || days > 0 || mb > 0.0
        fun dir() = if (path.isBlank()) fo.resolve("") else fo.resolve(path).let { if (it.isDirectory) it else it.parentFile!! }
        fun targets(): List<File> = if (bulk) fo.select(dir(), pattern, days, mb) else listOf(fo.resolve(path))
        fun gate(verb: String, t: List<File>): String? =
            if (t.isEmpty()) throw StepFailure("FAILED: no files match.")
            else if (t.size > 1 && !confirmed) "NOT DONE YET. CONFIRM first: $verb ${t.size} items (" + FileOps.human(t.sumOf { it.length() }) + "), for example " + t.take(4).joinToString { it.name } +
                ". Tell the user exactly this, and only after they say yes call again with confirmed=true. Deleted files stay in the trash and can be restored." else null
        return when (op) {
            "list", "ls" -> fo.list(fo.resolve(path).let { if (it.isDirectory) it else throw StepFailure("FAILED: not a folder.") }.also { FileManagerOverlay.nav(fo.displayPath(it), true) }, a("sort").ifBlank { "name" })
            "info" -> fo.resolve(path).let { f -> FileManagerOverlay.reveal(fo, f); fo.info(f) }
            "storage", "space" -> fo.storage()
            "biggest", "largest" -> fo.biggest(dir()).also { FileManagerOverlay.results(fo, "Biggest files", fo.biggestFiles(dir())) }
            "recent", "newest", "latest" -> fo.recent(dir()).also { FileManagerOverlay.results(fo, "Newest files", fo.recentFiles(dir())) }
            "find", "search" -> {
                val q = pattern.ifBlank { name.ifBlank { path } }
                val where = if (pattern.isBlank() && name.isBlank()) fo.resolve("") else dir()
                val plain = FileOps.typeExts(q) == null && '*' !in q && '?' !in q
                fun look(d: java.io.File) = if (plain) fo.search(d, q, days, mb, limit = 60) else fo.select(d, q, days, mb).sortedByDescending { it.lastModified() }.take(60)
                var l = look(where); var where2 = ""
                if (l.isEmpty() && where.canonicalFile != fo.root.canonicalFile) { l = look(fo.root); where2 = " (nothing in ${fo.displayPath(where)}, so I searched all storage)" }
                FileManagerOverlay.results(fo, if (l.isEmpty()) "Nothing found" else "${l.size}${if (l.size >= 60) "+" else ""} found · $q", l)
                if (l.isEmpty()) "No files found for \"$q\"." else "${l.size} found$where2: " + l.take(15).joinToString("; ") { fo.displayPath(it) + (if (it.isDirectory) "/" else " (" + FileOps.human(it.length()) + ")") } + if (l.size > 15) "; ...and ${l.size - 15} more" else ""
            }
            "read" -> fo.resolve(path).let { f -> FileManagerOverlay.reveal(fo, f); fo.readText(f) }
            "mkdir", "create_folder", "folder" -> fo.mkdir(fo.dirFor(path.ifBlank { "root" }, true), name.ifBlank { throw StepFailure("What should the folder be called?") })
            "create", "create_file", "write", "append" -> {
                val f = if (name.isNotBlank()) File(fo.dirFor(path.ifBlank { "root" }, true), name) else runCatching { fo.resolve(path) }.getOrNull() ?: throw StepFailure("FAILED: give a file name.")
                fo.write(f, a("text"), op == "append" || a("append").equals("true", true))
            }
            "rename" -> fo.rename(fo.resolve(path), name.ifBlank { throw StepFailure("What is the new name?") })
            "copy" -> { val t = targets(); gate("copy", t) ?: t.joinToString("\n") { fo.copy(it, fo.dirFor(to, true), name.takeIf { n -> n.isNotBlank() && t.size == 1 }) } }
            "move" -> { val t = targets(); gate("move", t) ?: t.joinToString("\n") { fo.move(it, fo.dirFor(to, true)) } }
            "delete", "remove" -> { val t = targets(); gate("delete", t) ?: t.joinToString("\n") { fo.delete(it) } }
            "trash" -> fo.listTrash()
            "restore" -> fo.restore(name.ifBlank { path })
            "empty_trash" -> if (confirmed) fo.emptyTrash() else "NOT DONE YET. This permanently deletes everything in the trash (${fo.listTrash()}). Ask the user, then call again with confirmed=true."
            "undo" -> fo.undoLast()
            "zip", "compress" -> { val t = targets(); fo.zip(t, File(t[0].parentFile, name.ifBlank { (if (t.size == 1) t[0].nameWithoutExtension else "archive") + ".zip" })) }
            "unzip", "extract" -> fo.unzip(fo.resolve(path), if (to.isBlank()) fo.resolve(path).parentFile!! else fo.dirFor(to, true))
            "duplicates" -> fo.duplicates(dir()).also { g -> if (g.isNotEmpty()) FileManagerOverlay.results(fo, "${g.size} duplicate groups", g.flatten()) }.let { g -> if (g.isEmpty()) "No duplicate files in ${fo.displayPath(dir())}." else "${g.size} groups of identical files, wasting " + FileOps.human(g.sumOf { it.drop(1).sumOf { f -> f.length() } }) + ": " + g.take(6).joinToString("; ") { it.joinToString(" = ") { f -> fo.displayPath(f) } } }
            "delete_duplicates" -> { val extra = fo.duplicates(dir()).flatMap { it.drop(1) }; gate("delete the extra copies of", extra) ?: extra.joinToString("\n") { fo.delete(it) } }
            "open" -> { val f = fo.resolve(path); FileManagerOverlay.close(); c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri(c, f), mime(f)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)); "UNCONFIRMED: asked Android to open ${f.name}." }
            "share", "send" -> {
                val t = targets().filter { it.isFile }; if (t.isEmpty()) throw StepFailure("FAILED: no file to share.")
                FileManagerOverlay.close()
                val i = (if (t.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uri(c, t[0])).setType(mime(t[0]))
                    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(t.map { uri(c, it) })).setType("*/*"))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                val pkg = APPS[a("app").lowercase().trim()]
                if (pkg != null) i.setPackage(pkg)
                c.startActivity(if (pkg != null) i else Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "UNCONFIRMED: opened the share screen for ${t.joinToString { it.name }}${if (pkg != null) " in ${a("app")}" else ""}. Now pick the person on the screen and tap send, then check the screen."
            }
            else -> throw StepFailure("files op must be open_manager, close_manager, list, info, storage, biggest, recent, find, read, mkdir, create, write, append, rename, copy, move, delete, trash, restore, empty_trash, undo, zip, unzip, duplicates, delete_duplicates, open or share.")
        }
    }
}
