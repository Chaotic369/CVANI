package com.vani.app.assistant

import android.content.Context
import android.os.Environment
import com.vani.app.git.GitCore
import com.vani.app.git.GitResult
import com.vani.app.git.GitRouter
import com.vani.app.git.RepoNames
import com.vani.app.selfpatch.GitHubUpdater
import com.vani.app.selfpatch.RepoOps
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Voice side of git_manage and github_manage: current repo, spoken names and long-running jobs. */
object GitVoiceTools {
    private val exec = Executors.newSingleThreadExecutor()
    private var job: Future<GitResult>? = null

    fun run(ctx: Context, arg: (String) -> String): GitResult {
        val action = arg("action").trim().lowercase()
        if (action == "job_status") return job?.let { if (it.isDone) it.get() else GitResult(true, "Still working on it.") }
            ?: GitResult(true, "Nothing is running.")
        if (job?.isDone == false) return GitResult(false, "A git job is still running. Ask me how it is going.")
        val task = exec.submit<GitResult> {
            try { handle(ctx.applicationContext, action, arg) }
            catch (e: Exception) { GitResult(false, "Failed: ${(e.message ?: e.javaClass.simpleName).take(160)}") }
        }
        job = task
        return try { task.get(30, TimeUnit.SECONDS) }
        catch (e: TimeoutException) { GitResult(true, "Still working in the background. Ask me how it is going.") }
    }

    private fun handle(ctx: Context, action: String, arg: (String) -> String): GitResult {
        val prefs = ctx.getSharedPreferences("git_voice", Context.MODE_PRIVATE)
        val updater = GitHubUpdater(ctx)
        val api = RepoOps(updater)
        val core = GitCore(File(ctx.filesDir, "git"), ctx.getExternalFilesDir("git-export") ?: ctx.cacheDir) { updater.token }
        val route = GitRouter.route(action)
        val yes = arg("confirmed") == "true"
        if (route == GitRouter.Route.UNKNOWN) return GitResult(false, "That action is not supported yet.")

        val remote by lazy { api.listRepos().let { a -> (0 until a.length()).map { a.getJSONObject(it).getString("full") } } }
        if (action == "repos") return GitResult(true, "You have ${remote.size} repositories.", remote.take(30).joinToString("\n"))
        if (action == "create_repo") {
            val made = api.createRepo(arg("name"), arg("visibility") != "public")
            return GitResult(true, "Created ${made.getString("full")}.")
        }

        val spoken = arg("repo").ifBlank { prefs.getString("repo", "").orEmpty() }
        if (spoken.isBlank()) return GitResult(false, "Which repository?")
        // init names a new folder; everything else must match an existing repo.
        var full = spoken
        if (action != "init") {
            var hits = if (route == GitRouter.Route.JGIT && action != "clone" && action != "set_remote") RepoNames.match(spoken, core.locals()) else emptyList()
            if (hits.isEmpty()) hits = RepoNames.match(spoken, remote)
            if (hits.size > 1) return GitResult(false, "Which one do you mean?", hits.take(6).joinToString("\n"))
            full = hits.firstOrNull() ?: return GitResult(false, "I can't find a repository called $spoken.")
        }
        val local = full.substringAfterLast('/')

        val result = if (route == GitRouter.Route.API) {
            when (action) {
                "rename_repo" -> { api.renameRepo(full, arg("name")); GitResult(true, "Renamed $local to ${arg("name")}.") }
                "delete_repo" -> if (!yes) GitResult(false, "CONFIRM: this permanently deletes $full on GitHub. Say yes to go ahead.")
                    else { api.deleteRepo(full); GitResult(true, "Deleted $full.") }
                "visibility" -> {
                    val v = arg("visibility")
                    if (v != "public" && v != "private") GitResult(false, "Public or private?")
                    else if (!yes) GitResult(false, "CONFIRM: this makes $full $v. Say yes to go ahead.")
                    else { api.setPrivate(full, v == "private"); GitResult(true, "$local is now $v.") }
                }
                "workflows" -> GitResult(true, "Workflows and recent runs for $local.", api.workflows(full).toString().take(2000))
                else -> {
                    val list = api.workflows(full).getJSONArray("workflows")
                    val all = (0 until list.length()).map { list.getJSONObject(it) }
                    val wf = all.filter { RepoNames.norm(it.getString("name")).contains(RepoNames.norm(arg("name"))) }.singleOrNull()
                    if (wf == null) GitResult(false, "Which workflow?", all.joinToString { it.getString("name") })
                    else {
                        api.runWorkflow(full, wf.getLong("id"), arg("branch").ifBlank { api.repoInfo(full).getString("branch") })
                        GitResult(true, "Started ${wf.getString("name")}.")
                    }
                }
            }
        } else {
            var path = arg("path")
            if (action == "zip_import" && !path.startsWith("/"))
                path = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), path).path
            val url = if (action == "clone" || action == "set_remote") "https://github.com/$full.git" else ""
            core.run(action, local, arg("branch"), arg("message"), path, url, yes)
        }
        if (result.ok && action != "delete_repo") prefs.edit().putString("repo", if (action == "rename_repo") arg("name") else local).apply()
        return result.copy(say = "${result.say} [repo: $local]")
    }
}
