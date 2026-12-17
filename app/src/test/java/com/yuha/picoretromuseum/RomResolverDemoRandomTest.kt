package com.yuha.picoretromuseum

import com.yuha.picoretromuseum.emulator.RomResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RomResolverDemoRandomTest {

    @Test
    fun demoRandomPickerNeverRepeatsConsecutiveGames() {
        val gbaDemoRoms = listOf(
            "anguna.gba",
            "anotherworld.gba",
            "battlepicross.gba",
            "blastarenaadvance.gba",
            "bridgeracer.gba",
            "celeste_classic.gba",
        )
        val rng = Random(20261214)
        var prev: String? = null
        val seen = mutableSetOf<String>()
        repeat(60) {
            val next = RomResolver.pickNextDemoRomName(gbaDemoRoms, prev, rng)
            if (prev != null) {
                assertNotEquals("Consecutive demo launch should never repeat $prev", prev, next)
            }
            seen += next
            prev = next
        }
        assertEquals("Should cover all 6 bundled GBA demo games over 60 launches", gbaDemoRoms.size, seen.size)
    }

    @Test
    fun demoRandomPickerHandlesSingleCandidate() {
        val only = listOf("single.gba")
        val picked = RomResolver.pickNextDemoRomName(only, "single.gba", Random(1))
        assertTrue(picked == "single.gba")
    }
}
