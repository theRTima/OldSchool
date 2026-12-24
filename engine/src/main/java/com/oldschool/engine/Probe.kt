package com.oldschool.engine

import java.io.RandomAccessFile

object Probe {
    fun bits(path: String): Int {
        try {
            RandomAccessFile(path, "r").use { f ->
                val head = ByteArray(64)
                val n = f.read(head)
                if (n < 44) return 0
                if (head[0] == 'f'.code.toByte() && head[1] == 'L'.code.toByte() &&
                    head[2] == 'a'.code.toByte() && head[3] == 'C'.code.toByte()
                ) {
                    val b20 = head[20].toInt() and 0xFF
                    val b21 = head[21].toInt() and 0xFF
                    val bps = (((b20 and 0x01) shl 4) or ((b21 and 0xF0) shr 4)) + 1
                    return if (bps in 4..32) bps else 0
                }
                if (head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
                    head[2] == 'F'.code.toByte() && head[3] == 'F'.code.toByte() &&
                    head[8] == 'W'.code.toByte() && head[9] == 'A'.code.toByte() &&
                    head[10] == 'V'.code.toByte() && head[11] == 'E'.code.toByte()
                ) {
                    var off = 12
                    while (off + 24 <= n) {
                        val id = String(head, off, 4, Charsets.US_ASCII)
                        val size = (head[off + 4].toInt() and 0xFF) or
                            ((head[off + 5].toInt() and 0xFF) shl 8) or
                            ((head[off + 6].toInt() and 0xFF) shl 16) or
                            ((head[off + 7].toInt() and 0xFF) shl 24)
                        if (id == "fmt ") {
                            val bits = (head[off + 22].toInt() and 0xFF) or ((head[off + 23].toInt() and 0xFF) shl 8)
                            return if (bits in 8..32) bits else 0
                        }
                        if (size < 0) return 0
                        off += 8 + size + (size and 1)
                    }
                }
            }
        } catch (e: Exception) {
        }
        return 0
    }
}
