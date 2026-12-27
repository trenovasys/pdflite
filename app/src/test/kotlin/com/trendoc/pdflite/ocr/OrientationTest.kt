package com.trendoc.pdflite.ocr

import com.trendoc.pdflite.documents.TextBox
import com.trendoc.pdflite.documents.TextLine
import com.trendoc.pdflite.documents.fullFrameCorners
import com.trendoc.pdflite.ui.scan.CropPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class OrientationTest {
    private fun line(angle: Float, text: String = "A line of ordinary text") =
        TextLine(text, 0.9f, TextBox(0f, 0f, 1f, 0.1f), angle = angle)

    @Test
    fun uprightAndSlightlyTiltedPagesStay() {
        assertEquals(0, uprightTurn(listOf(line(0f), line(-6f), line(8f))))
    }

    @Test
    fun sidewaysAndUpsideDownPagesAreTurnedBack() {
        assertEquals(270, uprightTurn(listOf(line(88f), line(95f))))
        assertEquals(90, uprightTurn(listOf(line(-91f), line(-84f))))
        assertEquals(180, uprightTurn(listOf(line(178f), line(-177f))))
    }

    @Test
    fun aFewSidewaysLabelsDoNotTurnThePage() {
        assertEquals(0, uprightTurn(listOf(line(0f), line(0f), line(90f, "Side tab"))))
    }

    @Test
    fun tooLittleTextDoesNotTurnThePage() {
        assertEquals(0, uprightTurn(listOf(line(90f, "Page 4"))))
    }

    @Test
    fun cornersFollowTheTurnedPicture() {
        val crop = listOf(CropPoint(0f, 0f), CropPoint(0.5f, 0f), CropPoint(0.5f, 1f), CropPoint(0f, 1f))

        assertEquals(
            listOf(CropPoint(0f, 0f), CropPoint(1f, 0f), CropPoint(1f, 0.5f), CropPoint(0f, 0.5f)),
            turnCorners(crop, 90)
        )
        assertEquals(fullFrameCorners, turnCorners(fullFrameCorners, 270))
    }
}
