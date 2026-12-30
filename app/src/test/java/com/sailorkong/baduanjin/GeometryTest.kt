package com.sailorkong.baduanjin

import org.junit.Assert.*
import org.junit.Test

class GeometryTest {
    @Test
    fun centerCropMapsTheEntireUprightImageAndDoesNotClampOffscreenJoints() {
        // A 1920x1080 frame fills a 3:2 tablet by trimming 150 source pixels on each side.
        val tablet = ViewMap.fill(3048, 2032, false, 1920, 1080)
        assertEquals(0f, tablet.display(P(150f / 1920, 0f)).x, .00001f)
        assertEquals(1f, tablet.display(P(1770f / 1920, 1f)).x, .00001f)
        assertTrue(tablet.display(P(.02f, .5f)).x < 0f)
        assertEquals(.77f, tablet.display(P(.545f, .77f)).y, .00001f)
        // A 4:3 stream on a wide screen is cropped vertically instead.
        val wide = ViewMap.fill(1920, 1080, false, 1280, 960)
        assertEquals(0f, wide.display(P(.5f, .125f)).y, .00001f)
        assertEquals(1f, wide.display(P(.5f, .875f)).y, .00001f)
    }

    @Test
    fun cameraCropUsesItsActualOriginAndMirrorsOnlyTheHorizontalAxis() {
        // The active rectangle is deliberately not centered in the buffer.
        val first = P(120f / 1280, 40f / 720)
        val last = P(1020f / 1280, 640f / 720)
        for (front in listOf(false, true)) {
            val map = ViewMap.fill(1620, 1080, front, 1280, 720, 120, 40, 1020, 640)
            assertEquals(if (front) 1f else 0f, map.display(first).x, .00001f)
            assertEquals(if (front) 0f else 1f, map.display(last).x, .00001f)
            assertEquals(0f, map.display(first).y, .00001f)
            assertEquals(1f, map.display(last).y, .00001f)
            val middle = map.display((first + last) * .5f)
            assertEquals(.5f, middle.x, .00001f)
            assertEquals(.5f, middle.y, .00001f)
        }
    }

    @Test
    fun nearAndFarEdgesRepresentTheSameGroundWidth() {
        val zone = Ground(listOf(P(.3f, .4f), P(.7f, .4f), P(.9f, .9f), P(.1f, .9f)))
        assertFalse(zone.contains(P(.18f, .42f)))
        assertTrue(zone.contains(P(.18f, .84f)))
        assertEquals(.5f, zone.project(P(.5f, .56666666f)).y, .002f)
        assertEquals(1f, zone.project(P(.9f, .9f)).x, .002f)
        assertFalse(zone.moved(0, P(.85f, .8f)).vertices.first() == P(.85f, .8f))
    }
}
