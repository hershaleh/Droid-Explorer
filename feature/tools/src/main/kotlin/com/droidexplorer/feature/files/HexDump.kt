package com.droidexplorer.feature.files

/** Classic hex view: offset, 16 bytes in hex, and the printable characters. */
object HexDump {
    fun format(bytes: ByteArray, start: Long = 0): List<String> =
        bytes.toList().chunked(16).mapIndexed { i, row ->
            val hex = (0 until 16).joinToString(" ") { if (it < row.size) "%02x".format(row[it].toInt() and 0xff) else "  " }
            val text = row.joinToString("") { b -> val c = b.toInt() and 0xff; if (c in 32..126) c.toChar().toString() else "." }
            "%08x  %s  %s".format(start + i * 16, hex, text)
        }
}
