package com.vani.app

import com.vani.app.executor.FileFailure
import com.vani.app.executor.FileOps
import com.vani.app.executor.TapTalk
import com.vani.app.git.RepoNames
import com.vani.app.git.RepoSummary
import com.vani.app.data.GitToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Regressions taken from a real session log. */
class VaniLogFixesTest {
    private val repos = listOf("Chaotic369/CVANI", "Chaotic369/Vaniv2.0", "Other/CVANI", "Chaotic369/test-repo")

    @Test fun fullRepoNameMatches() {
        assertEquals(listOf("Chaotic369/CVANI"), RepoNames.match("Chaotic369/CVANI", repos))
        assertEquals(listOf("Chaotic369/CVANI"), RepoNames.match("https://github.com/Chaotic369/CVANI.git", repos))
        assertEquals(listOf("CVANI"), RepoNames.match("Chaotic369/CVANI", listOf("CVANI")))
    }

    @Test fun wrongOwnerDoesNotMatch() {
        assertTrue(RepoNames.match("nobody/CVANI", repos).isEmpty())
    }

    @Test fun bareRepoNamesStillWork() {
        assertEquals(listOf("Chaotic369/test-repo"), RepoNames.match("test repo", repos))
        assertEquals(2, RepoNames.match("CVANI", repos).size)
    }

    private fun root(vararg dirs: String): File {
        val r = Files.createTempDirectory("vani").toFile()
        dirs.forEach { File(r, it).mkdirs() }
        return r
    }

    @Test fun spokenFolderSuffix() {
        val r = root("Download", "Chandan")
        val fo = FileOps(r, File(r, ".trash"))
        assertEquals("Download", fo.resolve("downloads folder").name)
        assertEquals("Chandan", fo.resolve("Chandan folder").name)
    }

    @Test fun realNewFolderWins() {
        val r = root("New folder", "New"); val fo = FileOps(r, File(r, ".trash"))
        assertEquals("New folder", fo.resolve("New folder").name)
    }

    @Test(expected = FileFailure::class) fun missingFolderStillFails() {
        root("Download").let { FileOps(it, File(it, ".trash")) }.resolve("zzqqxx folder")
    }

    @Test fun conversationIsNotATapTarget() {
        assertTrue(TapTalk.isTalk("where i exactly need to"))
        assertTrue(TapTalk.isTalk("exactly where I need to tap"))
        assertFalse(TapTalk.isTalk("Sign in"))
        assertFalse(TapTalk.isTalk("where it says login"))
        assertFalse(TapTalk.isTalk("How to reset password"))
        assertFalse(TapTalk.isTalk("Chandan"))
    }

    @Test fun githubTokenIsNotAPin() {
        val t = "ghp_" + "a1B2".repeat(9)
        assertEquals(t, GitToken.find("GitHub new token $t"))
        assertEquals("github_pat_" + "x".repeat(30), GitToken.find("github_pat_" + "x".repeat(30)))
        assertEquals(null, GitToken.find("4821"))
        assertEquals(null, GitToken.find("hunter2"))
    }

    @Test fun repoSummaryAnswersLatestBiggestPublic() {
        val out = RepoSummary.of(listOf(
            RepoSummary.Info("me/old", false, "2025-01-01", 90000),
            RepoSummary.Info("me/new", true, "2026-12-15", 12),
        ))
        assertTrue(out.startsWith("1 public, 1 private."))
        assertTrue(out.indexOf("me/new | private") < out.indexOf("me/old | public"))
        assertTrue(out.substringAfter("Biggest:").trim().startsWith("me/old | public | last push 2025-01-01 | 87 MB"))
    }
}
