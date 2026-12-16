package com.vani.app

import com.vani.app.executor.FileFailure
import com.vani.app.executor.FileOps
import com.vani.app.executor.SmartQuery
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipFile

/** The pieces behind the compact file manager: rich listings, smart search, storage, safe zip, editing. */
class FileManagerV2Test {
    private fun setup(): Pair<File, FileOps> {
        val r = java.nio.file.Files.createTempDirectory("fm2").toFile().canonicalFile
        File(r, "Download/Trip").mkdirs(); File(r, "Documents").mkdirs(); File(r, "Download/.hidden").writeText("h")
        File(r, "Download/invoice march.pdf").writeBytes(ByteArray(3000)); File(r, "Download/a.txt").writeText("hello")
        File(r, "Download/Trip/IMG_1.jpg").writeBytes(ByteArray(10)); File(r, "Download/Trip/IMG_2.jpg").writeBytes(ByteArray(10))
        return r to FileOps(r, File(r, ".VaniTrash"))
    }

    @Test fun detailedListingHasSizeDateAndCounts() {
        val (r, fo) = setup()
        val l = fo.listDetailed(File(r, "Download")).associateBy { it.name }
        assertEquals(setOf("Trip", "invoice march.pdf", "a.txt"), l.keys)          // dot-files hidden by default
        assertEquals(3000L, l.getValue("invoice march.pdf").size)
        assertTrue(l.getValue("Trip").dir); assertEquals(2, l.getValue("Trip").count)
        assertTrue(fo.listDetailed(File(r, "Download"), hidden = true).any { it.name == ".hidden" })
    }

    @Test fun trashFolderNeverListedEvenWhenHiddenShown() {
        val (r, fo) = setup()
        File(r, ".VaniTrash").mkdirs()
        assertFalse(fo.listDetailed(r, hidden = true).any { it.name == ".VaniTrash" })
    }

    @Test fun smartQueryParsesFilters() {
        val q = SmartQuery.parse("invoice type:pdf >2kb older:30d")
        assertEquals("invoice", q.words); assertEquals(setOf("pdf"), q.exts); assertEquals(2048L, q.minBytes); assertEquals(30, q.olderDays)
        val w = SmartQuery.parse("new:2w <5mb is:file")
        assertEquals("", w.words); assertEquals(14, w.newerDays); assertEquals(5L * 1048576, w.maxBytes); assertTrue(w.filesOnly)
        assertEquals("type:nonsense today", SmartQuery.parse("type:nonsense today").words)   // not a filter: stays a word
        assertEquals(setOf("kt", "java"), SmartQuery.parse("ext:kt").exts!! + "java")
        assertFalse(SmartQuery.parse("plain words").hasFilters)
    }

    @Test fun smartFindCombinesWordsAndFilters() {
        val (r, fo) = setup()
        assertEquals(listOf("invoice march.pdf"), fo.find(r, SmartQuery.parse("invoice")).map { it.name })
        assertEquals(listOf("invoice march.pdf"), fo.find(r, SmartQuery.parse(">1kb")).map { it.name })
        assertEquals(setOf("IMG_1.jpg", "IMG_2.jpg"), fo.find(r, SmartQuery.parse("type:images")).map { it.name }.toSet())
        assertTrue(fo.find(r, SmartQuery.parse("invoice <1kb")).isEmpty())
        assertEquals(listOf("Trip"), fo.find(r, SmartQuery.parse("trip is:folder")).map { it.name })
    }

    @Test fun privateZipLeavesNoTraceInTheSheet() {
        val (r, fo) = setup()
        val events = ArrayList<String>(); fo.onChange = { events.add(it.kind) }
        val out = File(r, "cache/share"); out.mkdirs()
        val z = fo.zipTo(listOf(File(r, "Download/Trip")), File(out, "Trip.zip"), announce = false)
        assertTrue(events.isEmpty())
        ZipFile(z).use { assertEquals(setOf("Trip/IMG_1.jpg", "Trip/IMG_2.jpg"), it.entries().toList().map { e -> e.name }.toSet()) }
        val z2 = fo.zipTo(listOf(File(r, "Download/Trip")), File(out, "Trip.zip"), announce = false)
        assertNotEquals(z, z2)                      // never overwrites an earlier zip
        fo.zip(listOf(File(r, "Download/a.txt")), File(r, "Download/a.zip"))
        assertEquals(listOf("zip"), events)
    }

    @Test fun emptyFolderSurvivesZip() {
        val (r, fo) = setup()
        File(r, "Documents/empty").mkdirs()
        val z = fo.zipTo(listOf(File(r, "Documents")), File(r, "d.zip"), announce = false)
        ZipFile(z).use { assertTrue(it.entries().toList().any { e -> e.name == "Documents/empty/" }) }
    }

    @Test fun editableTextOnly() {
        val (r, fo) = setup()
        assertEquals("hello", fo.readEditable(File(r, "Download/a.txt")))
        try { fo.readEditable(File(r, "Download/invoice march.pdf")); fail() } catch (e: FileFailure) { assertTrue(e.message!!.contains("not a text file")) }
        try { fo.readEditable(File(r, "Download/a.txt"), maxBytes = 2); fail() } catch (e: FileFailure) { assertTrue(e.message!!.contains("too big")) }
    }

    @Test fun saveIsUndoable() {
        val (r, fo) = setup()
        val f = File(r, "Download/a.txt")
        fo.write(f, "changed", false); assertEquals("changed", f.readText())
        fo.undoLast(); assertEquals("hello", f.readText())
    }

    @Test fun spaceAndBreakdown() {
        val (_, fo) = setup()
        val (used, total, free) = fo.space()
        assertTrue(total > 0 && used >= 0 && free >= 0)
        val b = fo.breakdown()
        assertEquals(20L, b.getValue("images")); assertEquals(3000L + 5L + 1L, b.getValue("docs") + b.getValue("other") )
        assertEquals(0L, b.getValue("trash"))
        assertEquals(3026L, fo.deepSize(File(r(fo), "Download")))
    }
    private fun r(fo: FileOps) = fo.root
}
