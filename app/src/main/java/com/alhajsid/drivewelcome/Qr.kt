package com.alhajsid.drivewelcome

/**
 * Self-contained QR Code encoder (ISO/IEC 18004), written from the spec.
 *
 * Pure Kotlin with no Android or third-party dependencies, so it unit-tests
 * on the JVM. Supports byte mode with UTF-8 payloads, error-correction
 * level M, and automatic version selection from 1 to 10 (up to 213 bytes
 * of UTF-8 at version 10-M). All eight masks are tried and the one with
 * the lowest penalty score (the four standard mask-evaluation rules) wins.
 */
object Qr {

    /**
     * Encodes [text] as a QR symbol.
     *
     * @return a square matrix indexed `[row][column]` where `true` is a dark
     * module. The quiet zone is NOT included; renderers should add a light
     * border of at least 4 modules around the symbol.
     * @throws IllegalArgumentException if the UTF-8 form of [text] exceeds
     * the 213-byte capacity of version 10-M.
     */
    fun encode(text: String): Array<BooleanArray> {
        val payload = text.toByteArray(Charsets.UTF_8)

        // Pick the smallest version whose data capacity fits the bitstream:
        // 4 mode bits + character-count bits + 8 bits per payload byte.
        val version = (1..10).firstOrNull { v ->
            4 + countBits(v) + payload.size * 8 <= DATA_CODEWORDS[v - 1] * 8
        } ?: throw IllegalArgumentException(
            "Text is ${payload.size} bytes in UTF-8; maximum for QR version 10-M is 213 bytes"
        )

        val dataCodewords = buildDataCodewords(payload, version)
        val allCodewords = addErrorCorrectionAndInterleave(dataCodewords, version)

        // Try every mask on a fresh copy of the function patterns and keep
        // the symbol with the lowest total penalty.
        var best: Array<BooleanArray>? = null
        var bestPenalty = Int.MAX_VALUE
        for (mask in 0..7) {
            val canvas = Canvas(version)
            canvas.drawFunctionPatterns()
            canvas.placeData(allCodewords)
            canvas.applyMask(mask)
            canvas.drawFormatBits(mask)
            val penalty = canvas.penaltyScore()
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                best = canvas.modules
            }
        }
        return best!!
    }

    // ------------------------------------------------------------------
    // Tables for error-correction level M, versions 1..10 (index = v - 1).
    // ------------------------------------------------------------------

    /** Data codewords per version at EC level M. */
    private val DATA_CODEWORDS =
        intArrayOf(16, 28, 44, 64, 86, 108, 124, 154, 182, 216)

    /** Error-correction codewords per block at EC level M. */
    private val ECC_PER_BLOCK =
        intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26)

    /** Number of EC blocks at EC level M. */
    private val NUM_BLOCKS =
        intArrayOf(1, 1, 1, 2, 2, 4, 4, 4, 5, 5)

    /** Remainder bits appended after the final codeword, per version. */
    private val REMAINDER_BITS =
        intArrayOf(0, 7, 7, 7, 7, 7, 0, 0, 0, 0)

    /** Alignment-pattern centre coordinates per version (empty for v1). */
    private val ALIGNMENT_CENTERS: Array<IntArray> = arrayOf(
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50)
    )

    /** Character-count field width for byte mode: 8 bits up to v9, 16 from v10. */
    private fun countBits(version: Int): Int = if (version <= 9) 8 else 16

    // ------------------------------------------------------------------
    // Bitstream construction
    // ------------------------------------------------------------------

    private fun buildDataCodewords(payload: ByteArray, version: Int): IntArray {
        val capacityBits = DATA_CODEWORDS[version - 1] * 8
        val bits = BitBuffer()
        bits.append(0b0100, 4) // byte mode indicator
        bits.append(payload.size, countBits(version))
        for (b in payload) bits.append(b.toInt() and 0xFF, 8)

        // Terminator, then pad to a byte boundary.
        bits.append(0, minOf(4, capacityBits - bits.size))
        bits.append(0, (8 - bits.size % 8) % 8)

        // Alternate pad bytes 0xEC, 0x11 until capacity is reached.
        var pad = 0xEC
        while (bits.size < capacityBits) {
            bits.append(pad, 8)
            pad = pad xor 0xEC xor 0x11
        }

        val result = IntArray(capacityBits / 8)
        for (i in result.indices) {
            var byte = 0
            for (j in 0 until 8) {
                byte = (byte shl 1) or bits[i * 8 + j]
            }
            result[i] = byte
        }
        return result
    }

    private class BitBuffer {
        private val bits = ArrayList<Int>()
        val size: Int get() = bits.size

        fun append(value: Int, length: Int) {
            for (i in length - 1 downTo 0) {
                bits.add((value ushr i) and 1)
            }
        }

        operator fun get(index: Int): Int = bits[index]
    }

    // ------------------------------------------------------------------
    // Reed-Solomon over GF(256) with primitive polynomial x^8+x^4+x^3+x^2+1
    // (0x11D), plus block splitting and interleaving.
    // ------------------------------------------------------------------

    private fun gfMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            if (((y ushr i) and 1) != 0) z = z xor x
        }
        return z
    }

    /** Generator polynomial coefficients (highest degree first, leading 1 dropped). */
    private fun reedSolomonDivisor(degree: Int): IntArray {
        val result = IntArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in result.indices) {
                result[j] = gfMultiply(result[j], root)
                if (j + 1 < result.size) result[j] = result[j] xor result[j + 1]
            }
            root = gfMultiply(root, 0x02)
        }
        return result
    }

    private fun reedSolomonRemainder(data: IntArray, divisor: IntArray): IntArray {
        val result = IntArray(divisor.size)
        for (b in data) {
            val factor = b xor result[0]
            // Shift the register left by one.
            result.copyInto(result, 0, 1, result.size)
            result[result.size - 1] = 0
            for (j in result.indices) {
                result[j] = result[j] xor gfMultiply(divisor[j], factor)
            }
        }
        return result
    }

    private fun addErrorCorrectionAndInterleave(data: IntArray, version: Int): IntArray {
        val numBlocks = NUM_BLOCKS[version - 1]
        val eccLen = ECC_PER_BLOCK[version - 1]
        val totalCodewords = DATA_CODEWORDS[version - 1] + eccLen * numBlocks

        // Split into blocks: short blocks first, then blocks one codeword
        // longer (the standard group-1 / group-2 arrangement).
        val shortBlockLen = data.size / numBlocks
        val numLongBlocks = data.size % numBlocks
        val numShortBlocks = numBlocks - numLongBlocks

        val divisor = reedSolomonDivisor(eccLen)
        val blocks = ArrayList<IntArray>(numBlocks) // data + ecc per block
        var offset = 0
        for (i in 0 until numBlocks) {
            val len = shortBlockLen + if (i >= numShortBlocks) 1 else 0
            val blockData = data.copyOfRange(offset, offset + len)
            offset += len
            val ecc = reedSolomonRemainder(blockData, divisor)
            blocks.add(blockData + ecc)
        }

        // Interleave data codewords column-wise, then EC codewords.
        val result = IntArray(totalCodewords)
        var index = 0
        val maxDataLen = shortBlockLen + 1
        for (i in 0 until maxDataLen) {
            for (block in blocks) {
                if (i < block.size - eccLen) result[index++] = block[i]
            }
        }
        for (i in 0 until eccLen) {
            for (block in blocks) {
                result[index++] = block[block.size - eccLen + i]
            }
        }
        check(index == totalCodewords)
        return result
    }

    // ------------------------------------------------------------------
    // Symbol drawing
    // ------------------------------------------------------------------

    private class Canvas(private val version: Int) {
        val size: Int = version * 4 + 17
        val modules: Array<BooleanArray> = Array(size) { BooleanArray(size) }
        private val isFunction: Array<BooleanArray> = Array(size) { BooleanArray(size) }

        private fun setFunction(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y][x] = dark
                isFunction[y][x] = true
            }
        }

        fun drawFunctionPatterns() {
            // Timing patterns (drawn first; finder patterns overwrite ends).
            for (i in 0 until size) {
                setFunction(6, i, i % 2 == 0)
                setFunction(i, 6, i % 2 == 0)
            }
            // Finder patterns with separators, centred at the three corners.
            drawFinder(3, 3)
            drawFinder(size - 4, 3)
            drawFinder(3, size - 4)

            // Alignment patterns, skipping the three that would overlap finders.
            val centers = ALIGNMENT_CENTERS[version - 1]
            for ((i, cy) in centers.withIndex()) {
                for ((j, cx) in centers.withIndex()) {
                    val overlapsFinder =
                        (i == 0 && j == 0) ||
                            (i == 0 && j == centers.size - 1) ||
                            (i == centers.size - 1 && j == 0)
                    if (!overlapsFinder) drawAlignment(cx, cy)
                }
            }

            // Reserve format-information areas (real bits drawn per mask)
            // and draw version information for version 7 and above.
            drawFormatBits(0)
            drawVersionBits()
        }

        private fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    // Dark ring at dist 3, dark 3x3 core, light at 2 and 4
                    // (dist 4 is the separator, clipped at the symbol edge).
                    setFunction(cx + dx, cy + dy, dist != 2 && dist != 4)
                }
            }
        }

        private fun drawAlignment(cx: Int, cy: Int) {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    setFunction(cx + dx, cy + dy, dist != 1)
                }
            }
        }

        /**
         * Format information: 5 data bits (EC level M indicator `00` plus
         * the 3 mask bits), 10 BCH error-correction bits (generator
         * 0x537), XOR-masked with 0x5412. Placed in both standard copies,
         * plus the always-dark module.
         */
        fun drawFormatBits(mask: Int) {
            val data = mask // EC level M indicator is 0b00, so data = 00 || mask
            var rem = data
            repeat(10) {
                rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
            }
            val bits = ((data shl 10) or rem) xor 0x5412

            fun bit(i: Int): Boolean = ((bits ushr i) and 1) != 0

            // First copy, around the top-left finder.
            for (i in 0..5) setFunction(8, i, bit(i))
            setFunction(8, 7, bit(6))
            setFunction(8, 8, bit(7))
            setFunction(7, 8, bit(8))
            for (i in 9..14) setFunction(14 - i, 8, bit(i))

            // Second copy, split along the top-right and bottom-left edges.
            for (i in 0..7) setFunction(size - 1 - i, 8, bit(i))
            for (i in 8..14) setFunction(8, size - 15 + i, bit(i))
            setFunction(8, size - 8, true) // dark module
        }

        /** Version information (18 bits, BCH generator 0x1F25) for v >= 7. */
        private fun drawVersionBits() {
            if (version < 7) return
            var rem = version
            repeat(12) {
                rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            }
            val bits = (version shl 12) or rem
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) != 0
                setFunction(size - 11 + i % 3, i / 3, dark)
                setFunction(i / 3, size - 11 + i % 3, dark)
            }
        }

        /**
         * Places codeword bits (plus zero remainder bits) in the standard
         * zigzag: two-column strips from the bottom-right, alternating
         * upward/downward, right column of each strip first, skipping the
         * vertical timing column (x = 6).
         */
        fun placeData(codewords: IntArray) {
            val totalBits = codewords.size * 8 + REMAINDER_BITS[version - 1]
            var bitIndex = 0
            var upward = true
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5 // skip timing column
                for (vert in 0 until size) {
                    val y = if (upward) size - 1 - vert else vert
                    for (j in 0..1) {
                        val x = right - j
                        if (!isFunction[y][x]) {
                            var dark = false
                            if (bitIndex < codewords.size * 8) {
                                val byte = codewords[bitIndex / 8]
                                dark = ((byte ushr (7 - bitIndex % 8)) and 1) != 0
                            }
                            modules[y][x] = dark
                            bitIndex++
                        }
                    }
                }
                upward = !upward
                right -= 2
            }
            check(bitIndex == totalBits) {
                "Placed $bitIndex bits, expected $totalBits for version $version"
            }
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) {
                for (x in 0 until size) {
                    if (!isFunction[y][x] && maskBit(mask, x, y)) {
                        modules[y][x] = !modules[y][x]
                    }
                }
            }
        }

        private fun maskBit(mask: Int, x: Int, y: Int): Boolean {
            val r = y
            val c = x
            return when (mask) {
                0 -> (r + c) % 2 == 0
                1 -> r % 2 == 0
                2 -> c % 3 == 0
                3 -> (r + c) % 3 == 0
                4 -> (r / 2 + c / 3) % 2 == 0
                5 -> (r * c) % 2 + (r * c) % 3 == 0
                6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0
                7 -> ((r + c) % 2 + (r * c) % 3) % 2 == 0
                else -> throw IllegalArgumentException("Mask out of range: $mask")
            }
        }

        // --------------------------------------------------------------
        // Mask penalty evaluation (the four standard rules)
        // --------------------------------------------------------------

        fun penaltyScore(): Int =
            penaltyRuns() + penaltyBlocks() + penaltyFinderLike() + penaltyBalance()

        /** Rule 1: runs of 5+ same-colour modules in any row or column. */
        private fun penaltyRuns(): Int {
            var score = 0
            for (y in 0 until size) {
                var runColor = modules[y][0]
                var runLength = 1
                for (x in 1 until size) {
                    if (modules[y][x] == runColor) {
                        runLength++
                    } else {
                        if (runLength >= 5) score += 3 + (runLength - 5)
                        runColor = modules[y][x]
                        runLength = 1
                    }
                }
                if (runLength >= 5) score += 3 + (runLength - 5)
            }
            for (x in 0 until size) {
                var runColor = modules[0][x]
                var runLength = 1
                for (y in 1 until size) {
                    if (modules[y][x] == runColor) {
                        runLength++
                    } else {
                        if (runLength >= 5) score += 3 + (runLength - 5)
                        runColor = modules[y][x]
                        runLength = 1
                    }
                }
                if (runLength >= 5) score += 3 + (runLength - 5)
            }
            return score
        }

        /** Rule 2: each 2x2 block of same-colour modules scores 3. */
        private fun penaltyBlocks(): Int {
            var score = 0
            for (y in 0 until size - 1) {
                for (x in 0 until size - 1) {
                    val c = modules[y][x]
                    if (c == modules[y][x + 1] &&
                        c == modules[y + 1][x] &&
                        c == modules[y + 1][x + 1]
                    ) {
                        score += 3
                    }
                }
            }
            return score
        }

        /**
         * Rule 3: finder-like pattern 1011101 preceded or followed by four
         * light modules (i.e. the 11-module sequences 10111010000 or
         * 00001011101) in any row or column scores 40.
         */
        private fun penaltyFinderLike(): Int {
            val patternA = 0b10111010000
            val patternB = 0b00001011101
            var score = 0
            for (y in 0 until size) {
                var window = 0
                for (x in 0 until size) {
                    window = ((window shl 1) and 0x7FF) or (if (modules[y][x]) 1 else 0)
                    if (x >= 10 && (window == patternA || window == patternB)) score += 40
                }
            }
            for (x in 0 until size) {
                var window = 0
                for (y in 0 until size) {
                    window = ((window shl 1) and 0x7FF) or (if (modules[y][x]) 1 else 0)
                    if (y >= 10 && (window == patternA || window == patternB)) score += 40
                }
            }
            return score
        }

        /**
         * Rule 4: deviation of the dark-module proportion from 50%, in
         * steps of 5 percentage points, scores 10 per step.
         */
        private fun penaltyBalance(): Int {
            var dark = 0
            for (row in modules) for (cell in row) if (cell) dark++
            val total = size * size
            // k = ceil(|dark*20 - total*10| / total) - 1, clamped at 0.
            val deviation = kotlin.math.abs(dark * 20 - total * 10)
            val k = maxOf(0, (deviation + total - 1) / total - 1)
            return k * 10
        }
    }
}
