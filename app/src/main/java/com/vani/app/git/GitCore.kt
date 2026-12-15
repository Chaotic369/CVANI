package com.vani.app.git

import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class GitResult(val ok: Boolean, val say: String, val details: String = "")

/** The one place that decides: local git (JGit) or the GitHub API. */
object GitRouter {
    enum class Route { JGIT, API, UNKNOWN }
    private val local = setOf("clone", "init", "set_remote", "status", "add", "commit", "log", "diff", "branches", "create_branch",
        "switch_branch", "delete_branch", "merge", "fetch", "pull", "push", "force_push", "reset_hard", "restore", "zip_import", "zip_export")
    private val api = setOf("repos", "create_repo", "rename_repo", "delete_repo", "visibility", "workflows", "run_workflow")
    fun route(action: String) = when (action) { in local -> Route.JGIT; in api -> Route.API; else -> Route.UNKNOWN }
}

object RepoNames {
    private val digits = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    fun norm(s: String): String {
        var t = s.lowercase()
        digits.forEachIndexed { i, w -> t = t.replace(Regex("\\b$w\\b"), "$i") }
        return t.filter { it.isLetterOrDigit() }
    }

    /** Exact matches win; otherwise every partial match is returned so the user can choose. */
    fun match(spoken: String, all: Collection<String>): List<String> {
        val q = norm(spoken)
        if (q.isEmpty()) return emptyList()
        val exact = all.filter { norm(it.substringAfterLast('/')) == q }
        return exact.ifEmpty { all.filter { norm(it.substringAfterLast('/')).contains(q) } }
    }
}

class GitCore(private val root: File, private val exportDir: File, private val token: () -> String) {
    init { root.mkdirs() }

    private val secretName = Regex("(?i).*\\.(jks|p12|keystore)$|(^|.*/)\\.env$")
    private val secretText = Regex("ghp_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}")

    fun dir(repo: String): File {
        require(repo.matches(Regex("[A-Za-z0-9._-]+")) && repo != "." && repo != "..") { "Invalid repository name." }
        return File(root, repo)
    }

    fun locals(): List<String> = root.listFiles()?.filter { File(it, ".git").isDirectory }?.map { it.name }.orEmpty()
    private fun creds() = UsernamePasswordCredentialsProvider("x-access-token", token())
    private fun ok(say: String, details: String = "") = GitResult(true, say, details)
    private fun no(say: String, details: String = "") = GitResult(false, say, details)
    private fun ask(what: String) = no("CONFIRM: $what Say yes to go ahead.")

    fun run(action: String, repo: String, branch: String = "", message: String = "", path: String = "", url: String = "", confirmed: Boolean = false): GitResult = try {
        val d = dir(repo)
        when {
            action == "clone" -> if (d.exists()) no("$repo is already on the phone.") else {
                Git.cloneRepository().setURI(url).setDirectory(d).setCredentialsProvider(creds()).call().close()
                ok("Cloned $repo.")
            }
            action == "init" -> { Git.init().setDirectory(d).setInitialBranch("main").call().close(); ok("Created local repository $repo.") }
            !File(d, ".git").isDirectory -> no("$repo is not on the phone yet. Clone it first.")
            else -> Git.open(d).use { open(it, d, action, repo, branch, message, path, url, confirmed) }
        }
    } catch (e: Exception) {
        no("Git failed: ${(e.message ?: e.javaClass.simpleName).take(160)}")
    }

    private fun open(git: Git, d: File, action: String, repo: String, branch: String, message: String, path: String, url: String, confirmed: Boolean): GitResult {
        val r = git.repository
        val current = r.branch
        val target = branch.ifBlank { current }
        return when (action) {
            "set_remote" -> { git.remoteAdd().setName("origin").setUri(URIish(url)).call(); ok("Linked $repo to GitHub.") }
            "status" -> git.status().call().let { s ->
                val list = s.added.map { "added $it" } + (s.changed + s.modified).map { "changed $it" } +
                    (s.removed + s.missing).map { "deleted $it" } + s.untracked.map { "new $it" } + s.conflicting.map { "conflict $it" }
                ok("$repo on $current: ${if (list.isEmpty()) "clean" else "${list.size} changes"}.", list.take(30).joinToString("\n"))
            }
            "add", "commit" -> commit(git, d, action, repo, current, message, confirmed)
            "log" -> ok("Latest commits on $current.", git.log().setMaxCount(5).call().joinToString("\n") { "${it.name.take(7)} ${it.shortMessage}" })
            "diff" -> ByteArrayOutputStream().let { out ->
                git.diff().setOutputStream(out).call()
                ok(if (out.size() == 0) "No unstaged changes." else "Diff is ready.", out.toString("UTF-8").take(3000))
            }
            "branches" -> ok("You are on $current.", git.branchList().call().joinToString { Repository.shortenRefName(it.name) })
            "create_branch" -> { git.checkout().setCreateBranch(true).setName(branch).call(); ok("Created and switched to $branch.") }
            "switch_branch" -> {
                val remoteOnly = r.resolve("refs/heads/$branch") == null && r.resolve("refs/remotes/origin/$branch") != null
                val c = git.checkout().setName(branch).setCreateBranch(remoteOnly)
                if (remoteOnly) c.setStartPoint("origin/$branch")
                c.call()
                ok("Switched to $branch.")
            }
            "delete_branch" -> if (!confirmed) ask("this deletes branch $branch from $repo on the phone.") else {
                git.branchDelete().setBranchNames(branch).setForce(true).call(); ok("Deleted branch $branch.")
            }
            "merge" -> r.resolve(branch)?.let { id ->
                val m = git.merge().include(id).call()
                if (m.mergeStatus.isSuccessful) ok("Merged $branch into $current.")
                else no("Merge stopped. Nothing was auto-resolved.", m.conflicts?.keys?.joinToString("\n") ?: m.mergeStatus.toString())
            } ?: no("I can't find branch $branch.")
            "fetch" -> { git.fetch().setCredentialsProvider(creds()).call(); ok("Fetched $repo.") }
            "pull" -> git.pull().setCredentialsProvider(creds()).call().let { p ->
                if (p.isSuccessful) ok("Pulled $repo.")
                else no("Pull stopped with conflicts.", p.mergeResult?.conflicts?.keys?.joinToString("\n").orEmpty())
            }
            "push", "force_push" -> push(git, repo, target, action == "force_push", confirmed)
            "reset_hard" -> if (!confirmed) ask("this throws away all uncommitted changes in $repo.") else {
                git.reset().setMode(ResetCommand.ResetType.HARD).call(); ok("Reset $repo.")
            }
            "restore" -> if (path.isBlank()) no("Which file?") else if (!confirmed) ask("this discards your changes to $path.") else {
                git.checkout().addPath(path).call(); ok("Restored $path.")
            }
            "zip_import" -> importZip(File(path), d, confirmed)
            "zip_export" -> exportZip(d, File(exportDir, "$repo.zip"))
            else -> no("I don't know the git action $action.")
        }
    }

    private fun commit(git: Git, d: File, action: String, repo: String, branch: String, message: String, confirmed: Boolean): GitResult {
        val s = git.status().call()
        if (s.conflicting.isNotEmpty()) return no("Resolve the conflicts first.", s.conflicting.joinToString("\n"))
        val files = s.untracked + s.modified + s.added + s.changed
        val secrets = files.filter { p ->
            val f = File(d, p)
            secretName.matches(p) || (f.isFile && f.length() < 2_000_000 && secretText.containsMatchIn(f.readText()))
        }
        if (secrets.isNotEmpty()) return no("Refused: these files look secret.", secrets.joinToString("\n"))
        val big = files.filter { File(d, it).length() > 90L * 1024 * 1024 }
        if (big.isNotEmpty() && !confirmed) return ask("${big.size} file is over 90 MB.")
        if (action == "commit" && message.isBlank()) return no("What should the commit message be?")
        git.add().addFilepattern(".").call()
        git.add().setUpdate(true).addFilepattern(".").call()
        if (action == "add") return ok("Staged the changes in $repo.")
        val after = git.status().call()
        val n = after.added.size + after.changed.size + after.removed.size
        if (n == 0) return ok("Nothing to commit in $repo.")
        val c = git.commit().setMessage(message)
        if (git.repository.config.getString("user", null, "email") == null) c.setAuthor("Vani user", "vani@localhost").setCommitter("Vani user", "vani@localhost")
        c.call()
        return ok("Committed $n files on $branch.")
    }

    private fun push(git: Git, repo: String, branch: String, force: Boolean, confirmed: Boolean): GitResult {
        val known = File(root, ".pushed")
        val first = !known.exists() || repo !in known.readLines()
        if (force && !confirmed) return ask("force push overwrites $branch of $repo on GitHub.")
        if (first && !confirmed) return ask("this is my first push to $repo.")
        val results = git.push().setCredentialsProvider(creds()).setForce(force)
            .setRefSpecs(RefSpec("refs/heads/$branch:refs/heads/$branch")).call()
        val bad = results.flatMap { it.remoteUpdates }
            .filter { it.status != RemoteRefUpdate.Status.OK && it.status != RemoteRefUpdate.Status.UP_TO_DATE }
        if (bad.isNotEmpty()) return no("Push rejected: ${bad[0].status}.", bad[0].message.orEmpty())
        if (first) known.appendText("$repo\n")
        return ok("Pushed $repo to $branch.")
    }

    private fun importZip(zip: File, d: File, confirmed: Boolean): GitResult {
        if (!zip.isFile) return no("I can't find that zip file.")
        ZipFile(zip).use { z ->
            val entries = z.entries().toList().filter { !it.isDirectory }
            if (entries.size > 5000 || entries.sumOf { it.size.coerceAtLeast(0) } > 500L * 1024 * 1024) return no("That zip is too large.")
            val base = d.canonicalPath + File.separator
            val outs = entries.map { it to File(d, it.name).canonicalFile }
            if (outs.any { (_, f) -> !f.path.startsWith(base) || f.path.removePrefix(base).split(File.separator).any { p -> p.equals(".git", true) } })
                return no("Refused: the zip tries to write outside the project.")
            val over = outs.count { it.second.exists() }
            if (over > 0 && !confirmed) return ask("the zip overwrites $over existing files.")
            var total = 0L
            val buf = ByteArray(65536)
            outs.forEach { (e, f) ->
                f.parentFile?.mkdirs()
                z.getInputStream(e).use { i -> f.outputStream().use { o ->
                    while (true) {
                        val n = i.read(buf); if (n < 0) break
                        total += n; if (total > 500L * 1024 * 1024) error("Zip is too large.")
                        o.write(buf, 0, n)
                    }
                } }
            }
            return GitResult(true, "Imported ${outs.size} files, $over overwritten. Say commit when ready.")
        }
    }

    private fun exportZip(d: File, out: File): GitResult {
        out.parentFile?.mkdirs()
        ZipOutputStream(out.outputStream()).use { z ->
            d.walkTopDown().onEnter { it.name != ".git" }.filter { it.isFile }.forEach { f ->
                z.putNextEntry(ZipEntry(f.relativeTo(d).invariantSeparatorsPath))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
        return ok("Exported the zip.", out.absolutePath)
    }
}
