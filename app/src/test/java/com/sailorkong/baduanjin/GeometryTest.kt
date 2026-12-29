package com.sailorkong.baduanjin

import org.junit.Assert.*
import org.junit.Test

class GeometryTest {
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
