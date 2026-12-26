package com.trendoc.pdflite.ui.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CropGeometryTest {
    private val full = listOf(CropPoint(0f, 0f), CropPoint(1f, 0f), CropPoint(1f, 1f), CropPoint(0f, 1f))

    @Test
    fun defaultCornersAreUsable() {
        assertTrue(isConvexQuad(defaultCropCorners))
    }

    @Test
    fun crossedCornersAreRejected() {
        assertFalse(isConvexQuad(listOf(full[0], full[2], full[1], full[3])))
    }

    @Test
    fun outputKeepsPhotoPixels() {
        assertEquals(2000 to 2800, cropOutputSize(full, 2000, 2800))
    }

    @Test
    fun outputIsCappedOnItsLongSide() {
        assertEquals(1500 to 3000, cropOutputSize(full, 2000, 4000))
    }
}
