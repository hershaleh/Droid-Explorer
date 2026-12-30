package com.droidexplorer.feature.files

/**
 * A small QR code encoder: byte mode, error correction level L, versions 1–5 (up to 106 bytes), mask 0.
 * Enough for a Wi-Fi share address.
 */
object QrCode {
    private val DATA_WORDS = intArrayOf(19, 34, 55, 80, 108)
    private val EC_WORDS = intArrayOf(7, 10, 15, 20, 26)
    private val ALIGN = intArrayOf(0, 18, 22, 26, 30) // second alignment centre per version (0 = none)

    /** Returns the modules (true = dark) or null when the text is too long. */
    fun encode(text: String): Array<BooleanArray>? {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val v = (1..5).firstOrNull { bytes.size + 2 <= DATA_WORDS[it - 1] } ?: return null
        val data = DATA_WORDS[v - 1]
        val bits = ArrayList<Boolean>()
        fun put(value: Int, n: Int) { for (i in n - 1 downTo 0) bits.add((value shr i) and 1 == 1) }
        put(4, 4); put(bytes.size, 8); bytes.forEach { put(it.toInt() and 0xff, 8) }
        put(0, minOf(4, data * 8 - bits.size))
        while (bits.size % 8 != 0) bits.add(false)
        var pad = 0xEC
        while (bits.size < data * 8) { put(pad, 8); pad = if (pad == 0xEC) 0x11 else 0xEC }
        val words = IntArray(data) { w -> (0 until 8).fold(0) { acc, b -> acc * 2 + if (bits[w * 8 + b]) 1 else 0 } }
        val all = words.toList() + reedSolomon(words, EC_WORDS[v - 1]).toList()
        val stream = all.flatMap { w -> (7 downTo 0).map { (w shr it) and 1 == 1 } }

        val size = 17 + 4 * v
        val m = Array(size) { BooleanArray(size) }
        val fn = Array(size) { BooleanArray(size) }
        fun set(x: Int, y: Int, dark: Boolean) { m[y][x] = dark; fn[y][x] = true }
        for (i in 0 until size) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
        fun finder(cx: Int, cy: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val x = cx + dx; val y = cy + dy
                if (x in 0 until size && y in 0 until size) { val d = maxOf(Math.abs(dx), Math.abs(dy)); set(x, y, d != 2 && d != 4) }
            }
        }
        finder(3, 3); finder(size - 4, 3); finder(3, size - 4)
        if (ALIGN[v - 1] != 0) {
            val c = ALIGN[v - 1]
            for (dy in -2..2) for (dx in -2..2) set(c + dx, c + dy, maxOf(Math.abs(dx), Math.abs(dy)) != 1)
        }
        val fmt = formatBits()
        fun bit(i: Int) = (fmt shr i) and 1 == 1
        for (i in 0..5) set(8, i, bit(i))
        set(8, 7, bit(6)); set(8, 8, bit(7)); set(7, 8, bit(8))
        for (i in 9..14) set(14 - i, 8, bit(i))
        for (i in 0..7) set(size - 1 - i, 8, bit(i))
        for (i in 8..14) set(8, size - 15 + i, bit(i))
        set(8, size - 8, true)

        var i = 0
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (vert in 0 until size) for (j in 0..1) {
                val x = right - j
                val upward = ((right + 1) and 2) == 0
                val y = if (upward) size - 1 - vert else vert
                if (!fn[y][x] && i < stream.size) { m[y][x] = stream[i]; i++ }
            }
            right -= 2
        }
        for (y in 0 until size) for (x in 0 until size) if (!fn[y][x] && (x + y) % 2 == 0) m[y][x] = !m[y][x]
        return m
    }

    /** 15 format bits for level L and mask 0 (0x77C4). */
    internal fun formatBits(): Int {
        val data = (1 shl 3) or 0
        var rem = data
        repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
        return ((data shl 10) or rem) xor 0x5412
    }

    internal fun reedSolomon(data: IntArray, n: Int): IntArray {
        val exp = IntArray(512); val log = IntArray(256)
        var x = 1
        for (i in 0 until 255) { exp[i] = x; log[x] = i; x = x shl 1; if (x >= 256) x = x xor 0x11D }
        for (i in 255 until 512) exp[i] = exp[i - 255]
        fun mul(a: Int, b: Int) = if (a == 0 || b == 0) 0 else exp[log[a] + log[b]]
        var gen = intArrayOf(1)
        for (i in 0 until n) {
            val next = IntArray(gen.size + 1)
            for (j in gen.indices) { next[j + 1] = next[j + 1] xor gen[j]; next[j] = next[j] xor mul(gen[j], exp[i]) }
            gen = next
        }
        // gen is stored lowest power first; divide data·x^n by it.
        val res = IntArray(n)
        for (d in data) {
            val factor = d xor res[0]
            for (k in 0 until n - 1) res[k] = res[k + 1]
            res[n - 1] = 0
            for (k in 0 until n) res[k] = res[k] xor mul(gen[n - 1 - k], factor)
        }
        return res
    }
}
