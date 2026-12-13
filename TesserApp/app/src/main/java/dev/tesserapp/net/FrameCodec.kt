package dev.tesserapp.net

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class Frame(val type: Int, val payload: ByteArray)

/** Peer speaks something other than the plaintext framing (e.g. Noise encryption, preamble 0x01). */
class UnsupportedPreambleException(val preamble: Int) :
    IOException("Unsupported frame preamble 0x%02x".format(preamble))

/**
 * Plaintext ESPHome API framing:
 * 0x00 | varint payload size | varint message type | payload
 */
object FrameCodec {
    const val PLAINTEXT_PREAMBLE = 0x00
    private const val MAX_PAYLOAD = 1 shl 20

    fun write(out: OutputStream, type: Int, payload: ByteArray) {
        val buf = ByteArrayOutputStream(payload.size + 8)
        buf.write(PLAINTEXT_PREAMBLE)
        writeVarint(buf, payload.size)
        writeVarint(buf, type)
        buf.write(payload)
        out.write(buf.toByteArray())
        out.flush()
    }

    /** Returns null on a clean EOF before a new frame starts. */
    fun read(input: InputStream): Frame? {
        val preamble = input.read()
        if (preamble < 0) return null
        if (preamble != PLAINTEXT_PREAMBLE) throw UnsupportedPreambleException(preamble)
        val size = readVarint(input)
        val type = readVarint(input)
        if (size < 0 || size > MAX_PAYLOAD) throw IOException("Bad frame size $size")
        val payload = ByteArray(size)
        var off = 0
        while (off < size) {
            val n = input.read(payload, off, size - off)
            if (n < 0) throw EOFException()
            off += n
        }
        return Frame(type, payload)
    }

    fun writeVarint(out: OutputStream, value: Int) {
        var v = value
        while ((v and 0x7F.inv()) != 0) {
            out.write((v and 0x7F) or 0x80)
            v = v ushr 7
        }
        out.write(v)
    }

    fun readVarint(input: InputStream): Int {
        var result = 0
        var shift = 0
        while (true) {
            val b = input.read()
            if (b < 0) throw EOFException()
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
            if (shift > 28) throw IOException("Varint too long")
        }
    }
}
