package app.pistelab.android.domain.engine

/**
 * Pure-Kotlin ISO/IEC 18004 QR Code matrix generator (Byte mode, Error Correction Level L,
 * Versions 1–4 supporting up to 78 UTF-8 bytes — ideal for clickable PisteLab group invite URLs).
 * Zero Android or external library dependencies.
 */
object QrMatrixGenerator {

    data class QrMatrix(
        val size: Int,
        val modules: BooleanArray
    ) {
        fun isDark(x: Int, y: Int): Boolean = modules[y * size + x]

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is QrMatrix) return false
            return size == other.size && modules.contentEquals(other.modules)
        }

        override fun hashCode(): Int = 31 * size + modules.contentHashCode()
    }

    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val dataCodewords: Int,
        val ecCodewords: Int,
        val alignmentCenters: IntArray
    )

    // ISO/IEC 18004 Table 7 & Table 9 (EC Level L, single block for versions 1..4)
    private val VERSION_SPECS = listOf(
        VersionSpec(version = 1, size = 21, dataCodewords = 19, ecCodewords = 7, alignmentCenters = intArrayOf()),
        VersionSpec(version = 2, size = 25, dataCodewords = 34, ecCodewords = 10, alignmentCenters = intArrayOf(6, 18)),
        VersionSpec(version = 3, size = 29, dataCodewords = 55, ecCodewords = 15, alignmentCenters = intArrayOf(6, 22)),
        VersionSpec(version = 4, size = 33, dataCodewords = 80, ecCodewords = 20, alignmentCenters = intArrayOf(6, 26))
    )

    // Precomputed 15-bit BCH(15,5) format strings for EC Level L (01) and Mask 0..7 XOR 0x5412
    private val FORMAT_INFO_L = intArrayOf(
        0x77C4, 0x72F3, 0x7DAA, 0x789D, 0x662F, 0x6318, 0x6C41, 0x6976
    )

    fun encode(content: String): QrMatrix {
        val payloadBytes = content.encodeToByteArray()
        val spec = VERSION_SPECS.firstOrNull { payloadBytes.size <= it.dataCodewords - 2 }
            ?: VERSION_SPECS.last()
        val trimmedBytes = if (payloadBytes.size > spec.dataCodewords - 2) {
            payloadBytes.copyOf(spec.dataCodewords - 2)
        } else {
            payloadBytes
        }

        val dataCodewords = buildDataCodewords(trimmedBytes, spec.dataCodewords)
        val ecCodewords = computeReedSolomon(dataCodewords, spec.ecCodewords)
        val allCodewords = ByteArray(dataCodewords.size + ecCodewords.size)
        dataCodewords.copyInto(allCodewords, 0)
        ecCodewords.copyInto(allCodewords, dataCodewords.size)

        val size = spec.size
        val modules = BooleanArray(size * size)
        val isFunction = BooleanArray(size * size)

        drawFunctionPatterns(size, spec.alignmentCenters, modules, isFunction)
        placeDataBits(size, allCodewords, modules, isFunction)

        // Apply Mask 0 ((row + col) % 2 == 0) — deterministic & spec-compliant
        val maskId = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (!isFunction[idx] && (x + y) % 2 == 0) {
                    modules[idx] = !modules[idx]
                }
            }
        }

        drawFormatBits(size, FORMAT_INFO_L[maskId], modules)
        return QrMatrix(size = size, modules = modules)
    }

    private fun buildDataCodewords(payload: ByteArray, capacity: Int): ByteArray {
        val bits = ArrayList<Int>(capacity * 8)
        // Mode indicator: Byte mode = 0100
        appendBits(bits, 0b0100, 4)
        // Character count indicator (8 bits for versions 1..9)
        appendBits(bits, payload.size, 8)
        for (b in payload) {
            appendBits(bits, b.toInt() and 0xFF, 8)
        }
        val maxBits = capacity * 8
        val terminator = minOf(4, maxBits - bits.size)
        appendBits(bits, 0, terminator)
        while (bits.size % 8 != 0) {
            bits.add(0)
        }
        val out = ByteArray(capacity)
        var byteIndex = 0
        var i = 0
        while (i < bits.size && byteIndex < capacity) {
            var value = 0
            for (bit in 0 until 8) {
                value = (value shl 1) or bits[i + bit]
            }
            out[byteIndex++] = value.toByte()
            i += 8
        }
        var padToggle = true
        while (byteIndex < capacity) {
            out[byteIndex++] = (if (padToggle) 0xEC else 0x11).toByte()
            padToggle = !padToggle
        }
        return out
    }

    private fun appendBits(target: MutableList<Int>, value: Int, bitCount: Int) {
        for (shift in (bitCount - 1) downTo 0) {
            target.add((value ushr shift) and 1)
        }
    }

    private fun computeReedSolomon(data: ByteArray, ecCount: Int): ByteArray {
        var generator = IntArray(1) { 1 }
        var root = 1
        for (i in 0 until ecCount) {
            val next = IntArray(generator.size + 1)
            for (j in generator.indices) {
                next[j] = next[j] xor gfMultiply(generator[j], 1)
                next[j + 1] = next[j + 1] xor gfMultiply(generator[j], root)
            }
            generator = next
            root = gfMultiply(root, 2)
        }

        val remainder = IntArray(ecCount)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor remainder[0]
            System.arraycopy(remainder, 1, remainder, 0, ecCount - 1)
            remainder[ecCount - 1] = 0
            for (j in 0 until ecCount) {
                remainder[j] = remainder[j] xor gfMultiply(generator[j + 1], factor)
            }
        }
        return ByteArray(ecCount) { remainder[it].toByte() }
    }

    private fun gfMultiply(a: Int, b: Int): Int {
        var x = a
        var y = b
        var z = 0
        repeat(8) {
            if ((y and 1) != 0) z = z xor x
            val highBit = (x and 0x80) != 0
            x = (x shl 1) and 0xFF
            if (highBit) x = x xor 0x1D
            y = y ushr 1
        }
        return z
    }

    private fun drawFunctionPatterns(
        size: Int,
        alignmentCenters: IntArray,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        fun setFunc(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                val idx = y * size + x
                modules[idx] = dark
                isFunction[idx] = true
            }
        }

        // Finder patterns + 1-module white separator
        val finderOrigins = arrayOf(0 to 0, (size - 7) to 0, 0 to (size - 7))
        for ((ox, oy) in finderOrigins) {
            for (dy in -1..7) {
                for (dx in -1..7) {
                    val x = ox + dx
                    val y = oy + dy
                    if (x !in 0 until size || y !in 0 until size) continue
                    val inBox = dx in 0..6 && dy in 0..6
                    val dark = inBox && (
                        dx == 0 || dx == 6 || dy == 0 || dy == 6 ||
                            (dx in 2..4 && dy in 2..4)
                        )
                    setFunc(x, y, dark)
                }
            }
        }

        // Timing patterns
        for (i in 8 until size - 8) {
            val dark = (i % 2 == 0)
            setFunc(i, 6, dark)
            setFunc(6, i, dark)
        }

        // Alignment patterns (Versions 2..4)
        for (cy in alignmentCenters) {
            for (cx in alignmentCenters) {
                val overlapsFinder = (cx == 6 && cy == 6) ||
                    (cx == 6 && cy == size - 7) ||
                    (cx == size - 7 && cy == 6)
                if (overlapsFinder) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFunc(cx + dx, cy + dy, dist != 1)
                    }
                }
            }
        }

        // Reserve format info strips + fixed dark module
        for (i in 0..8) {
            if (i != 6) {
                setFunc(i, 8, false)
                setFunc(8, i, false)
            }
        }
        for (i in 0 until 8) {
            setFunc(size - 1 - i, 8, false)
        }
        for (i in 0 until 7) {
            setFunc(8, size - 1 - i, false)
        }
        setFunc(8, size - 8, true)
    }

    private fun placeDataBits(
        size: Int,
        codewords: ByteArray,
        modules: BooleanArray,
        isFunction: BooleanArray
    ) {
        var bitIndex = 0
        val totalBits = codewords.size * 8
        var upward = true
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right -= 1 // skip vertical timing column
            for (vert in 0 until size) {
                val y = if (upward) size - 1 - vert else vert
                for (dx in 0..1) {
                    val x = right - dx
                    val idx = y * size + x
                    if (!isFunction[idx]) {
                        val dark = if (bitIndex < totalBits) {
                            val cw = codewords[bitIndex ushr 3].toInt() and 0xFF
                            ((cw ushr (7 - (bitIndex and 7))) and 1) != 0
                        } else {
                            false
                        }
                        modules[idx] = dark
                        bitIndex++
                    }
                }
            }
            upward = !upward
            right -= 2
        }
    }

    private fun drawFormatBits(size: Int, formatBits: Int, modules: BooleanArray) {
        fun bit(pos: Int): Boolean = ((formatBits ushr pos) and 1) != 0

        for (i in 0..5) modules[8 * size + i] = bit(14 - i)
        modules[8 * size + 7] = bit(8)
        modules[8 * size + 8] = bit(7)
        modules[7 * size + 8] = bit(6)
        for (i in 9..14) modules[(14 - i) * size + 8] = bit(14 - i)

        for (i in 0..6) modules[(size - 1 - i) * size + 8] = bit(14 - i)
        for (i in 7..14) modules[8 * size + (size - 15 + i)] = bit(14 - i)
        modules[(size - 8) * size + 8] = true
    }
}
