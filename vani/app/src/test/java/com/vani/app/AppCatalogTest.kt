package com.vani.app

import com.vani.app.assistant.AppCatalog
import com.vani.app.assistant.NodeRec
import org.junit.Assert.assertEquals
import org.junit.Test

class AppCatalogTest {
    @Test fun mergeKeepsNewestFirstWithoutDuplicates() {
        val old = listOf(NodeRec(text = "Send", seen = 1), NodeRec(text = "Old", seen = 1))
        val seen = listOf(NodeRec(text = "send", seen = 2), NodeRec(text = "New", seen = 2), NodeRec())
        assertEquals(listOf("send", "New", "Old"), AppCatalog.merge(old, seen).map { it.text })
    }

    @Test fun mergeIsCapped() {
        val many = (1..50).map { NodeRec(text = "n$it") }
        assertEquals(10, AppCatalog.merge(emptyList(), many, cap = 10).size)
    }

    @Test fun searchNeedsEveryWord() {
        val items = listOf("Send message" to "com.x:id/send", "Settings" to "com.x:id/prefs")
        assertEquals(1, AppCatalog.filter(items, "send id").size)
        assertEquals(2, AppCatalog.filter(items, "").size)
        assertEquals(0, AppCatalog.filter(items, "send prefs").size)
    }
}
