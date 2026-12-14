package com.mobyle.nanquim.data.brush

import com.mobyle.nanquim.data.brush.library.BrushLibrary
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StampImportTest {
    private val transparent = 0
    private val opaqueWhite = 0xFFFFFFFF.toInt()
    private val halfRed = 0x80FF0000.toInt()
    private val opaqueBlack = 0xFF000000.toInt()

    @Test
    fun `coverage follows the mode`() {
        assertEquals(255, StampImport.coverage(opaqueWhite, StampMode.Luminance))
        assertEquals(0, StampImport.coverage(opaqueBlack, StampMode.Luminance))
        assertEquals(255, StampImport.coverage(opaqueBlack, StampMode.Alpha))
        assertEquals(128, StampImport.coverage(halfRed, StampMode.Color))
        assertEquals(38, StampImport.coverage(halfRed, StampMode.Luminance))
    }

    @Test
    fun `the tip is cropped to what paints and centered on a square`() {
        val pixels = IntArray(20) { transparent }
        for (x in 1..3) pixels[2 * 5 + x] = opaqueWhite
        val tip = StampImport.squareTip(pixels, 5, 4, StampMode.Alpha)!!
        assertEquals(3, tip.side)
        val white = opaqueWhite
        val none = opaqueBlack
        assertArrayEquals(intArrayOf(none, none, none, white, white, white, none, none, none), tip.pixels)

        val color = StampImport.squareTip(pixels, 5, 4, StampMode.Color)!!
        assertEquals(transparent, color.pixels[0])
        assertEquals(opaqueWhite, color.pixels[4])
    }

    @Test
    fun `a tip larger than the limit is averaged down by a whole factor`() {
        val pixels = IntArray(36) { transparent }
        for (y in 0 until 6) for (x in 0 until 3) pixels[y * 6 + x] = opaqueWhite
        pixels[5] = halfRed
        val alpha = StampImport.squareTip(pixels, 6, 6, StampMode.Alpha, maxSide = 2)!!
        assertEquals(2, alpha.side)
        val gray = 0xFF000000.toInt() or (14 shl 16) or (14 shl 8) or 14
        assertArrayEquals(intArrayOf(opaqueWhite, gray, opaqueWhite, opaqueBlack), alpha.pixels)

        val color = StampImport.squareTip(pixels, 6, 6, StampMode.Color, maxSide = 4)!!
        assertEquals(3, color.side)
        assertEquals(opaqueWhite, color.pixels[0])
        assertEquals(0x20FF0000, color.pixels[2])
        assertEquals(0, color.pixels[5])
    }

    @Test
    fun `engine RGBA bytes give the same tip as ARGB ints`() {
        val argb = intArrayOf(transparent, halfRed, opaqueWhite, transparent)
        val rgba = ByteArray(16)
        argb.forEachIndexed { index, color ->
            rgba[index * 4] = (color shr 16).toByte()
            rgba[index * 4 + 1] = (color shr 8).toByte()
            rgba[index * 4 + 2] = color.toByte()
            rgba[index * 4 + 3] = (color ushr 24).toByte()
        }
        for (mode in StampMode.entries) {
            assertArrayEquals(
                StampImport.squareTip(argb, 2, 2, mode)!!.pixels,
                StampImport.squareTip(rgba, 2, 2, mode)!!.pixels,
            )
        }
    }

    @Test
    fun `an image that paints nothing gives no tip`() {
        assertNull(StampImport.squareTip(IntArray(4) { transparent }, 2, 2, StampMode.Alpha))
        assertNull(StampImport.squareTip(IntArray(4) { opaqueBlack }, 2, 2, StampMode.Luminance))
    }

    @Test
    fun `the new brush is a large stamp with the tip`() {
        val brush = StampImport.brush("Leaf", byteArrayOf(1, 2, 3), StampMode.Color)
        assertEquals("Leaf", brush.document.name)
        assertEquals(true, brush.document.boolean("stamp.enabled"))
        assertEquals(true, brush.document.boolean("stamp.keepColors"))
        assertEquals(true, brush.document.boolean("properties.stampPreview"))
        assertArrayEquals(byteArrayOf(1, 2, 3), brush.shapeTextureBytes)
        assertTrue(BrushLibrary.isSafeId(brush.document.id))
        assertEquals(false, StampImport.brush("Gray", byteArrayOf(1), StampMode.Alpha).document.boolean("stamp.keepColors"))
    }
}
