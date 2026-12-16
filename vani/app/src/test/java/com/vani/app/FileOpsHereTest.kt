package com.vani.app

import com.vani.app.executor.FileFailure
import com.vani.app.executor.FileOps
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The file manager used to create folders in the storage root and copy into them. These pin the fix. */
class FileOpsHereTest {
    private fun setup(): Pair<File, FileOps> {
        val r = java.nio.file.Files.createTempDirectory("st").toFile()
        File(r, "Download/Trip").mkdirs(); File(r, "Documents").mkdirs(); File(r, "Download/a.txt").writeText("a")
        return r.canonicalFile to FileOps(r, File(r, ".VaniTrash"))
    }

    @Test fun missingDestinationIsAnErrorNotANewRootFolder() {
        val (r, fo) = setup()
        try { fo.dirFor("nowhere", false); fail() } catch (e: FileFailure) { assertTrue(e.message!!.contains("no folder")) }
        assertFalse(File(r, "nowhere").exists())
    }

    @Test fun newFolderIsMadeInsideWhereTheUserIs() {
        val (r, fo) = setup()
        val d = fo.dirFor("bca", true, File(r, "Download"))
        assertEquals(File(r, "Download/bca"), d); assertFalse(File(r, "bca").exists())
    }

    @Test fun nestedPathAddsOnlyWhatIsMissing() {
        val (r, fo) = setup()
        fo.dirFor("Documents/Projects/new", true)
        assertTrue(File(r, "Documents/Projects/new").isDirectory)
        assertFalse(File(r, "Projects").exists())
    }

    @Test fun namesAreFoundInTheCurrentFolderFirst() {
        val (r, fo) = setup()
        assertEquals(File(r, "Download/Trip"), fo.dirFor("trip", false, File(r, "Download")))
        assertEquals("a.txt", fo.resolve("a.txt", File(r, "Download")).name)
    }

    @Test fun rootRelativePathsWork() {
        val (r, fo) = setup()
        assertEquals(File(r, "Download/Trip"), fo.resolve("/Download/Trip", File(r, "Documents")))
        assertEquals(r, fo.resolve("/", File(r, "Documents")))
    }

    @Test fun aFileIsNeverUsedAsADestination() {
        val (_, fo) = setup()
        try { fo.dirFor("a.txt", false); fail() } catch (e: FileFailure) { }
    }
}
