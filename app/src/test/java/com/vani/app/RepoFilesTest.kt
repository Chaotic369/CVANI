package com.vani.app

import com.vani.app.git.GitRouter
import com.vani.app.git.RepoFiles
import com.vani.app.selfpatch.GitHubRemote
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RepoFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun repo(): Pair<File, RepoFiles> { val d = tmp.newFolder("r"); File(d, ".git").mkdirs(); return d to RepoFiles(d) }

    @Test fun createReadEditDelete() {
        val (d, f) = repo()
        assertTrue(f.run("write_file", "src/a/Main.kt", content = "fun main() {\n  println(1)\n}\n").ok)
        assertTrue(File(d, "src/a/Main.kt").isFile)
        assertTrue(f.run("read_file", "src/a/Main.kt").details.contains("println(1)"))
        assertTrue(f.run("edit_file", "src/a/Main.kt", find = "println(1)", replace = "println(2)").ok)
        assertTrue(File(d, "src/a/Main.kt").readText().contains("println(2)"))
        assertFalse(f.run("edit_file", "src/a/Main.kt", find = "nothing here", replace = "x").ok)
        assertTrue(f.run("append_file", "src/a/Main.kt", content = "// end\n").ok)
        assertTrue(f.run("move_file", "src/a/Main.kt", to = "src/b/App.kt").ok)
        assertFalse(File(d, "src/a/Main.kt").exists())
        assertTrue(f.run("make_folder", "docs/new").ok)
        assertTrue(File(d, "docs/new/.gitkeep").exists())
        assertTrue(f.run("delete_file", "src/b/App.kt").ok)
        assertFalse(File(d, "src/b/App.kt").exists())
    }

    @Test fun editNeedsUniqueMatchAndKeepsCrlf() {
        val (d, f) = repo()
        File(d, "x.txt").writeText("a\r\nb\r\na\r\n")
        assertFalse(f.run("edit_file", "x.txt", find = "a", replace = "z").ok)
        assertTrue(f.run("edit_file", "x.txt", find = "a", replace = "z", all = true).ok)
        assertEquals("z\r\nb\r\nz\r\n", File(d, "x.txt").readText())
        assertTrue(f.run("edit_file", "x.txt", find = "b\nz", replace = "b\nq").ok)
        assertEquals("z\r\nb\r\nq\r\n", File(d, "x.txt").readText())
    }

    @Test fun neverLeavesTheRepoOrTouchesGit() {
        val (d, f) = repo()
        assertFalse(f.run("write_file", "../evil.txt", content = "x").ok)
        assertFalse(f.run("write_file", "a/../../evil.txt", content = "x").ok)
        assertFalse(f.run("read_file", ".git/config").ok)
        assertFalse(f.run("delete_file", ".git").ok)
        assertFalse(f.run("write_file", ".env", content = "A=1").ok)
        assertFalse(f.run("write_file", "t.txt", content = "ghp_" + "a".repeat(30)).ok)
        assertFalse(File(d.parentFile, "evil.txt").exists())
    }

    @Test fun foldersAndMovesNeedConfirmation() {
        val (d, f) = repo()
        f.run("write_file", "dir/one.txt", content = "1"); f.run("write_file", "dir/two.txt", content = "2")
        assertTrue(f.run("delete_file", "dir").say.startsWith("CONFIRM"))
        assertTrue(File(d, "dir/one.txt").exists())
        assertTrue(f.run("delete_file", "dir", confirmed = true).ok)
        f.run("write_file", "a.txt", content = "a"); f.run("write_file", "b.txt", content = "b")
        assertTrue(f.run("move_file", "a.txt", to = "b.txt").say.startsWith("CONFIRM"))
        assertEquals("b", File(d, "b.txt").readText())
    }

    @Test fun searchAndMap() {
        val (_, f) = repo()
        f.run("write_file", "README.md", content = "# Demo\nA demo project.")
        f.run("write_file", "app/Foo.kt", content = "class Foo {\n  fun Needle() {}\n}")
        val hit = f.run("search_files", query = "needle")
        assertTrue(hit.details.contains("app/Foo.kt:2"))
        val m = f.run("repo_map")
        assertTrue(m.ok && m.details.contains("README"))
    }

    @Test fun bigFilesArePagedAndWholeRepoIsWalkedByCursor() {
        val (_, f) = repo()
        f.run("write_file", "big.txt", content = "x".repeat(30_000))
        val p1 = f.run("read_file", "big.txt")
        assertTrue(p1.say.contains("offset=12000"))
        assertEquals(12000, p1.details.length)
        for (i in 1..12) f.run("write_file", "src/F$i.kt", content = "// file $i\n" + "y".repeat(5000))
        var cursor = ""
        var pages = 0
        val seen = HashSet<String>()
        while (true) {
            val r = f.run("understand_repo", cursor = cursor)
            assertTrue(r.ok)
            Regex("=== (\\S+) ").findAll(r.details).forEach { seen.add(it.groupValues[1]) }
            pages++
            if (r.say.startsWith("Finished")) break
            cursor = Regex("cursor=(\\d+:\\d+)").find(r.say)!!.groupValues[1]
            assertTrue(pages < 20)
        }
        assertTrue(pages > 1)
        assertEquals(13, seen.size)
    }

    @Test fun routing() {
        assertEquals(GitRouter.Route.FILES, GitRouter.route("edit_file"))
        assertEquals(GitRouter.Route.FILES, GitRouter.route("understand_repo"))
        assertEquals(GitRouter.Route.REMOTE, GitRouter.route("remote_write"))
        assertEquals(GitRouter.Route.REMOTE, GitRouter.route("github_api"))
        assertEquals(GitRouter.Route.JGIT, GitRouter.route("stash"))
        assertEquals(GitRouter.Route.JGIT, GitRouter.route("push"))
        assertEquals(GitRouter.Route.UNKNOWN, GitRouter.route("nonsense"))
        assertTrue("push" in GitRouter.long && "read_file" !in GitRouter.long)
    }

    @Test fun rawGitHubCallsAreFenced() {
        assertTrue(GitHubRemote.isRawAllowed("/repos/me/app/issues?state=open"))
        assertTrue(GitHubRemote.isRawAllowed("/user"))
        assertFalse(GitHubRemote.isRawAllowed("/repos/me/app/../../admin"))
        assertFalse(GitHubRemote.isRawAllowed("https://evil.com/x"))
        assertFalse(GitHubRemote.isRawAllowed("/admin/users"))
        assertEquals("a%20b/c.kt", GitHubRemote.encPath("a b/c.kt"))
        assertThrows(IllegalArgumentException::class.java) { GitHubRemote.checkPath("a/../b") }
    }
}
