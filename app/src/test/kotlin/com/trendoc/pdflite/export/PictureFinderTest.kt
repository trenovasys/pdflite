package com.trendoc.pdflite.export

import com.trendoc.pdflite.documents.TextBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SIZE = 400

class PictureFinderTest {
    private fun page(paint: (IntArray) -> Unit) =
        ColorImage(IntArray(SIZE * SIZE) { WHITE }.also(paint), SIZE, SIZE)

    private fun IntArray.fill(left: Int, top: Int, right: Int, bottom: Int, color: (Int, Int) -> Int) {
        for (y in top until bottom) {
            for (x in left until right) this[y * SIZE + x] = color(x, y)
        }
    }

    private val texture = { x: Int, y: Int -> if ((x / 3 + y / 3) % 2 == 0) 0x2060A0 else 0xE0B040 }

    @Test
    fun texturedAreaIsFound() {
        val found = findPictures(page { it.fill(80, 120, 240, 280, texture) }, emptyList())

        assertEquals(1, found.size)
        assertEquals(0.2f, found[0].left, 0.02f)
        assertEquals(0.3f, found[0].top, 0.02f)
        assertEquals(0.6f, found[0].right, 0.02f)
        assertEquals(0.7f, found[0].bottom, 0.02f)
    }

    @Test
    fun flatColouredBoxIsNotAPicture() {
        val found = findPictures(page { it.fill(80, 120, 320, 280) { _, _ -> 0xCCE8F0 } }, emptyList())

        assertTrue(found.isEmpty())
    }

    @Test
    fun thinBorderIsNotAPicture() {
        val image = page {
            it.fill(40, 40, 360, 42) { _, _ -> BLACK }
            it.fill(40, 358, 360, 360) { _, _ -> BLACK }
            it.fill(40, 40, 42, 360) { _, _ -> BLACK }
            it.fill(358, 40, 360, 360) { _, _ -> BLACK }
        }

        assertTrue(findPictures(image, emptyList()).isEmpty())
    }

    @Test
    fun readTextIsNotAPicture() {
        val image = page { it.fill(40, 100, 360, 160, texture) }

        assertTrue(findPictures(image, listOf(TextBox(0.1f, 0.25f, 0.9f, 0.4f))).isEmpty())
    }

    @Test
    fun lineInsideAPictureIsReported() {
        val pictures = listOf(TextBox(0.2f, 0.2f, 0.6f, 0.6f))

        assertTrue(isInPicture(TextBox(0.3f, 0.3f, 0.5f, 0.35f), pictures))
        assertTrue(!isInPicture(TextBox(0.3f, 0.7f, 0.5f, 0.75f), pictures))
    }
}
