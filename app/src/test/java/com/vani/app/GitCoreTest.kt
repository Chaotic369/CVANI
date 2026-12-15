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
}
