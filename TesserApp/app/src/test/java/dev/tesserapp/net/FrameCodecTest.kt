package dev.tesserapp.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Test

class FrameCodecTest {
    @Test
    fun roundTrip() {
        val out = ByteArrayOutputStream()
        FrameCodec.write(out, 42, byteArrayOf(1, 2, 3))
        val frame = FrameCodec.read(ByteArrayInputStream(out.toByteArray()))!!
        assertEquals(42, frame.type)
        assertArrayEquals(byteArrayOf(1, 2, 3), frame.payload)
    }

    @Test
    fun varint300() {
        val out = ByteArrayOutputStream()
        FrameCodec.writeVarint(out, 300)
        assertArrayEquals(byteArrayOf(0xAC.toByte(), 0x02), out.toByteArray())
    }

    @Test
    fun emptyStreamIsNull() {
        assertNull(FrameCodec.read(ByteArrayInputStream(ByteArray(0))))
    }

    @Test(expected = UnsupportedPreambleException::class)
    fun noisePreambleRejected() {
        FrameCodec.read(ByteArrayInputStream(byteArrayOf(1, 0, 0)))
    }

    @Test
    fun fnvOfEmptyString() {
        assertEquals(0x811C9DC5L.toInt(), Fnv.hash(""))
    }
}
