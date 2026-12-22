package com.tmrmn.kinn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrivalTest {
    private val up=Timing.arrival.toFloat()
    private val reveal=Timing.reveal.toFloat()

    @Test fun pageRisesHoldsAndIsBackBeforeSettings() {
        assertEquals(0f,Arrival.lift(0f),0f)
        assertEquals(1f,Arrival.lift(up),0f)
        assertEquals(1f,Arrival.lift(reveal-1),0f)
        assertEquals(1f,Arrival.lift(reveal+1),.02f)
        assertEquals(0f,Arrival.lift(reveal+Timing.stay),.01f)
        for(ms in 0..(reveal+Timing.stay).toInt()) assertTrue(Arrival.lift(ms.toFloat()) in -.2f..1f)
    }

    @Test fun vibrationOnlyGrows() {
        val levels=(0..8).map { Arrival.strength(it/8f) }
        assertEquals(levels.sorted(),levels)
        assertTrue(levels.first()>0)
        assertEquals(1f,levels.last(),0f)
    }
}
