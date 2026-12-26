package cl.frabarz.hacam.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DecoderSelectionTest {
    @Test fun `prefers hardware decoder when it supports the size`() {
        val picked = pickDecoder(listOf(
            DecoderCandidate("soft", hardware = false, supportsSize = true),
            DecoderCandidate("hard", hardware = true, supportsSize = true),
        ))
        assertEquals("hard", picked)
    }

    @Test fun `falls back to software decoder when hardware rejects 4K`() {
        val picked = pickDecoder(listOf(
            DecoderCandidate("hard", hardware = true, supportsSize = false),
            DecoderCandidate("soft", hardware = false, supportsSize = true),
        ))
        assertEquals("soft", picked)
    }

    @Test fun `falls back to software when capability query is conservative`() {
        val picked = pickDecoder(listOf(
            DecoderCandidate("hard", hardware = true, supportsSize = false),
            DecoderCandidate("soft", hardware = false, supportsSize = false),
        ))
        assertEquals("soft", picked)
    }

    @Test fun `returns null when no decoder candidate exists`() {
        assertNull(pickDecoder(emptyList()))
    }
}
