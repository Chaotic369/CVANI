package com.vani.app

import com.vani.app.assistant.FileVoice
import com.vani.app.executor.FileNames
import org.junit.Assert.*
import org.junit.Test

class FileVoiceTest {
    private fun ops(line: String, open: Boolean) = FileVoice.parse(line, open)?.cmds?.map { it.op }

    @Test fun managerNameIsAlwaysTheSheet() {
        listOf("open file manager", "Open the file manager", "file manager", "my files", "open files please", "show file manager popup", "open file explorer", "file manager kholo")
            .forEach { assertTrue(it, FileNames.isManager(it)) }
        listOf("open files by google", "open chrome", "open file manager and create folder x", "create folder files").forEach { assertFalse(it, FileNames.isManager(it)) }
    }

    @Test fun oneSentenceWorkflowKeepsOrderAndKinds() {
        val p = FileVoice.parse("open file manager open download create folder bca create sem 1 create notes.txt", false)!!
        assertEquals(listOf("open_manager", "go", "create", "create", "create"), p.cmds.map { it.op })
        assertEquals("download", p.cmds[1].args["path"])
        assertEquals("folder" to "bca", p.cmds[2].args["kind"] to p.cmds[2].args["name"])
        assertEquals("folder" to "sem 1", p.cmds[3].args["kind"] to p.cmds[3].args["name"])
        assertEquals("file" to "notes.txt", p.cmds[4].args["kind"] to p.cmds[4].args["name"])
        assertNull(p.leftover)
    }

    @Test fun commasAndThenWork() {
        assertEquals(listOf("open_manager", "go", "create", "create"), ops("open file manager, open downloads, create folder bca, create sem 1", false))
        assertEquals(listOf("create", "copy"), ops("create folder trip and then copy report.pdf to documents", true))
    }

    @Test fun andInsideANameDoesNotSplit() {
        val p = FileVoice.parse("create folder photos and videos", true)!!
        assertEquals(1, p.cmds.size); assertEquals("photos and videos", p.cmds[0].args["name"])
    }

    @Test fun placeAndMoveCopyRename() {
        val c = FileVoice.parse("create folder trip in documents", true)!!.cmds[0]
        assertEquals("trip", c.args["name"]); assertEquals("documents", c.args["in"])
        val m = FileVoice.parse("move IMG 001.jpg to Camera", true)!!.cmds[0]
        assertEquals("move", m.op); assertEquals("IMG 001.jpg", m.args["path"]); assertEquals("Camera", m.args["to"])
        val r = FileVoice.parse("rename old name to final", true)!!.cmds[0]
        assertEquals("old name", r.args["path"]); assertEquals("final", r.args["name"])
        assertEquals(listOf("delete", "undo"), ops("delete notes.txt then undo", true))
    }

    @Test fun otherSentencesAreLeftAlone() {
        assertNull(FileVoice.parse("what is the time", true))
        assertNull(FileVoice.parse("create folder bca", false))     // sheet closed and no "open file manager": not ours
        assertTrue(FileVoice.parse("open chrome", true)!!.cmds[0].soft)   // ours only if a file or folder of that name exists
    }

    @Test fun renameKeepsTheExtension() {
        assertEquals("final.pdf", FileVoice.keepExtension("report.pdf", "final", true))
        assertEquals("b.md", FileVoice.keepExtension("a.txt", "b.md", true))
        assertEquals("final", FileVoice.keepExtension("reports", "final", false))
    }

    @Test fun newSheetCommands() {
        assertEquals(listOf("storage"), ops("how much space is left", true))
        assertEquals(listOf("storage"), ops("show storage", true))
        assertEquals(listOf("biggest"), ops("show biggest files", true))
        assertEquals(listOf("recent"), ops("latest files", true))
        assertEquals(listOf("duplicates"), ops("find duplicates", true))
        assertEquals(listOf("emptyfolders"), ops("show empty folders", true))
        val s = FileVoice.parse("sort by size", true)!!.cmds[0]
        assertEquals("sort", s.op); assertEquals("size", s.args["by"])
        assertEquals("true", FileVoice.parse("show hidden files", true)!!.cmds[0].args["on"])
        val e = FileVoice.parse("edit notes.txt", true)!!.cmds[0]
        assertEquals("edit", e.op); assertEquals("notes.txt", e.args["path"]); assertTrue(e.soft)
        assertEquals("info", FileVoice.parse("details of trip photos", true)!!.cmds[0].op)
    }

    @Test fun shareAsZipAndCreateWithText() {
        val z = FileVoice.parse("share trip photos as zip on whatsapp", true)!!.cmds[0]
        assertEquals("sharezip", z.op); assertEquals("trip photos", z.args["path"]); assertEquals("whatsapp", z.args["app"])
        assertEquals("sharezip", FileVoice.parse("share download folder as a zip file", true)!!.cmds[0].op)
        assertEquals("share", FileVoice.parse("share report.pdf on gmail", true)!!.cmds[0].op)
        val c = FileVoice.parse("create notes.txt in documents with text buy milk", true)!!.cmds[0]
        assertEquals("notes.txt", c.args["name"]); assertEquals("documents", c.args["in"]); assertEquals("buy milk", c.args["text"]); assertEquals("file", c.args["kind"])
        assertEquals("", FileVoice.parse("create folder photos with videos", true)!!.cmds[0].args["text"])
    }
}
