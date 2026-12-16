package com.dollchestra.aperire.ai.service

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Pcm16ConverterTest {

    @Test
    fun `floatToPcm16Le clamps boundaries handles NaN and encodes little endian`() {
        val pcm = Pcm16Converter.floatToPcm16Le(
            floatArrayOf(0f, 1f, -1f, 2.5f, -2.5f, Float.NaN)
        )
        assertEquals(12, pcm.size)

        val shorts = ShortArray(6)
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        assertArrayEquals(
            shortArrayOf(0, 32767, -32767, 32767, -32767, 0),
            shorts,
        )
    }

    @Test
    fun `floatToPcm16Le returns empty array for empty input`() {
        assertEquals(0, Pcm16Converter.floatToPcm16Le(FloatArray(0)).size)
    }
}
