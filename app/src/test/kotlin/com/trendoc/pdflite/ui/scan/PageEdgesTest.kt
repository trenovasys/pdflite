package com.trendoc.pdflite.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.abs

class PageEdgesTest {
    private fun image(inside: (Int, Int) -> Boolean) = IntArray(200 * 300) {
        if (inside(it % 200, it / 200)) 220 else 60
    }

    @Test
    fun findsAPageOnADarkTable() {
        val corners = findPageCorners(image { x, y -> x in 30..170 && y in 40..260 }, 200, 300)
        assertNotNull(corners)
        assertEquals(30f / 199, corners!![0].x, 0.03f)
        assertEquals(260f / 299, corners[2].y, 0.03f)
    }

    @Test
    fun followsATiltedPage() {
        val corners = findPageCorners(
            image { x, y -> abs((x - 100) * 0.97f + (y - 150) * 0.24f) < 60 && abs((y - 150) * 0.97f - (x - 100) * 0.24f) < 100 },
            200,
            300
        )
        assertNotNull(corners)
        assert(corners!![0].y < corners[1].y)
    }

    @Test
    fun findsAColouredCoverOnAPaleCloth() {
        val luma = IntArray(200 * 300) { if (it % 200 in 20..180 && it / 200 in 40..200) 70 else 180 }
        val chroma = IntArray(200 * 300) { if (it % 200 in 20..180 && it / 200 in 40..200) 160 else 10 }
        val corners = findPageCorners(luma, 200, 300, chroma)
        assertNotNull(corners)
        assertEquals(40f / 299, corners!![0].y, 0.03f)
        assertEquals(200f / 299, corners[2].y, 0.03f)
    }

    @Test
    fun aPictureInsideADocumentIsNotThePage() {
        val luma = IntArray(200 * 300) { 220 }
        val chroma = IntArray(200 * 300) { if (it % 200 in 40..160 && it / 200 in 60..220) 160 else 5 }
        assertNull(findPageCorners(luma, 200, 300, chroma))
    }

    @Test
    fun aPlainPictureHasNoEdges() {
        assertNull(findPageCorners(IntArray(200 * 300) { 200 }, 200, 300))
    }

    @Test
    fun aPageFillingTheFrameIsLeftAlone() {
        assertNull(findPageCorners(image { x, _ -> x > 0 }, 200, 300))
    }

    @Test
    fun aRoundShapeIsNotAPage() {
        assertNull(findPageCorners(image { x, y -> (x - 100) * (x - 100) + (y - 150) * (y - 150) < 80 * 80 }, 200, 300))
    }
}
