package com.trendoc.pdflite.documents

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageRoomTest {
    private val root = File("missing-folder")

    @Test
    fun aNearlyFullDeviceHasNoRoom() {
        assertFalse(DocumentStore(root) { 5L * 1024 * 1024 }.hasRoom())
    }

    @Test
    fun plentyOfSpaceHasRoom() {
        assertTrue(DocumentStore(root) { 2L * 1024 * 1024 * 1024 }.hasRoom())
    }
}
