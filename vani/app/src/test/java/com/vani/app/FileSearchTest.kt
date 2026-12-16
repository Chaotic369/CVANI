package com.vani.app

import com.vani.app.executor.FileFailure
import com.vani.app.executor.FileOps
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Finding things the way people say them, and the live change feed the file sheet draws from. */
class FileSearchTest {
    private fun fixture(): Pair<File, FileOps> {
        val r = java.nio.file.Files.createTempDirectory("fs").toFile()
        for (d in listOf("Download", "Documents", "Download/Trip Photos", "Documents/Semester 1", "Documents/Semester 2")) File(r, d).mkdirs()
        for (f in listOf("Download/Resume_Final-v2.docx", "Download/invoice march.pdf", "Download/Trip Photos/IMG_001.jpg", "Documents/Semester 1/notes.txt", "Documents/report.pdf", "Documents/report2.pdf")) File(r, f).writeText("x")
        return r to FileOps(r, File(r, ".VaniTrash"))
    }

    @Test fun forgivingNames() {
        val (_, fo) = fixture()
        assertEquals("Resume_Final-v2.docx", fo.resolve("resume final v2").name)
        assertEquals("invoice march.pdf", fo.resolve("invoice march").name)
        assertEquals("Semester 1", fo.resolve("semester one").name)
        assertEquals("Trip Photos", fo.resolve("downloads/trip photos").name)
        assertEquals("Trip Photos", fo.resolve("download/trip fotos").name)
        assertEquals("Trip Photos", fo.resolve("trip photoz").name)
        assertEquals("report.pdf", fo.resolve("report").name)
    }

    @Test fun ambiguousStaysAmbiguous() {
        val (_, fo) = fixture()
        try { fo.resolve("semester"); fail() } catch (e: FileFailure) { assertTrue(e.message!!.startsWith("AMBIGUOUS")) }
        try { fo.resolve("zzzzqq"); fail() } catch (e: FileFailure) { assertTrue(e.message!!.startsWith("FAILED")) }
    }

    @Test fun rankedSearch() {
        val (r, fo) = fixture()
        assertEquals(listOf("invoice march.pdf"), fo.search(r, "pdf invoice").map { it.name })
        assertEquals("report.pdf", fo.search(r, "report").first().name)
        assertTrue(fo.search(r, "nothing like this").isEmpty())
    }

    @Test fun liveEventsInOrder() {
        val (r, fo) = fixture()
        val ev = ArrayList<String>(); fo.onChange = { ev += it.kind + ":" + it.path }
        fo.mkdir(File(r, "Documents"), "BCA"); fo.write(File(r, "Documents/BCA/a.txt"), "hi", false)
        fo.rename(File(r, "Documents/BCA/a.txt"), "b.txt"); fo.copy(File(r, "Documents/BCA/b.txt"), File(r, "Download"))
        fo.move(File(r, "Download/b.txt"), File(r, "Documents")); fo.delete(File(r, "Documents/b.txt")); fo.undoLast()
        assertEquals(listOf("mkdir:Documents/BCA", "create:Documents/BCA/a.txt", "rename:Documents/BCA/b.txt", "copy:Download/b.txt", "move:Documents/b.txt", "delete:Documents/b.txt", "restore:Documents/b.txt", "refresh:/"), ev)
    }
}
