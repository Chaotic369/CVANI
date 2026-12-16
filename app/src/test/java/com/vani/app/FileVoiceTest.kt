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
}
