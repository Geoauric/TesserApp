package dev.tesserapp.net

/** FNV-1 32 bit, used by ESPHome to derive entity and service keys from names. */
object Fnv {
    fun hash(text: String): Int {
        var h = 0x811C9DC5L.toInt()
        for (b in text.toByteArray(Charsets.UTF_8)) {
            h *= 16777619
            h = h xor (b.toInt() and 0xFF)
        }
        return h
    }
}
