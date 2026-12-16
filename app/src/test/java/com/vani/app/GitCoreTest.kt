package com.vani.app

import com.vani.app.git.GitCore
import com.vani.app.git.GitRouter
import com.vani.app.git.RepoNames
import org.eclipse.jgit.api.Git
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class GitCoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun commitPushAndGuards() {
        val bare = tmp.newFolder("bare")
        Git.init().setBare(true).setDirectory(bare).call().close()
        val root = tmp.newFolder("work")
        val core = GitCore(root, tmp.newFolder("out")) { "" }
        assertTrue(core.run("clone", "demo", url = bare.toURI().toString()).ok)
        File(root, "demo/a.txt").writeText("hi")
        assertTrue(core.run("commit", "demo", message = "first").ok)
        assertFalse(core.run("push", "demo").ok)
        assertTrue(core.run("push", "demo", confirmed = true).ok)
        File(root, "demo/.env").writeText("x=1")
        assertFalse(core.run("commit", "demo", message = "no", confirmed = true).ok)
        val zip = tmp.newFile("bad.zip")
        ZipOutputStream(zip.outputStream()).use { it.putNextEntry(ZipEntry("../evil")); it.write(1) }
        assertFalse(core.run("zip_import", "demo", path = zip.path, confirmed = true).ok)
    }

    @Test fun routingAndNames() {
        assertEquals(GitRouter.Route.JGIT, GitRouter.route("push"))
        assertEquals(GitRouter.Route.API, GitRouter.route("delete_repo"))
        assertEquals(listOf("me/flashv1"), RepoNames.match("flash v one", listOf("me/flashv1", "me/meow")))
        assertEquals(2, RepoNames.match("meow", listOf("me/meow-app", "me/meow-web")).size)
    }

    @Test fun stashTagShowRevertAndLog() {
        val bare = tmp.newFolder("bare2")
        Git.init().setBare(true).setDirectory(bare).call().close()
        val root = tmp.newFolder("work2")
        val core = GitCore(root, tmp.newFolder("out2")) { "" }
        assertTrue(core.run("clone", "demo", url = bare.toURI().toString()).ok)
        File(root, "demo/a.txt").writeText("one")
        assertTrue(core.run("commit", "demo", message = "first").ok)
        File(root, "demo/a.txt").writeText("two")
        assertTrue(core.run("commit", "demo", message = "second").ok)
        assertTrue(core.run("log", "demo", limit = 1).details.lines().size == 1)
        assertTrue(core.run("show", "demo").details.contains("two"))
        assertTrue(core.run("tag", "demo", ref = "v1").ok)
        assertTrue(core.run("tags", "demo").details.contains("v1"))
        assertTrue(core.run("revert", "demo").ok)
        assertEquals("one", File(root, "demo/a.txt").readText())
        File(root, "demo/a.txt").writeText("dirty")
        assertTrue(core.run("stash", "demo").ok)
        assertEquals("one", File(root, "demo/a.txt").readText())
        assertTrue(core.run("stash_pop", "demo").ok)
        assertEquals("dirty", File(root, "demo/a.txt").readText())
    }
}
