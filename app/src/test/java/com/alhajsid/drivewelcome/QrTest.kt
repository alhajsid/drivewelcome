package com.alhajsid.drivewelcome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class QrTest {

    // ------------------------------------------------------------------
    // Size / version selection (EC level M, byte mode)
    // ------------------------------------------------------------------

    @Test
    fun shortStringUsesVersion1() {
        val matrix = Qr.encode("HELLO")
        assertEquals(21, matrix.size)
        for (row in matrix) assertEquals(21, row.size)
    }

    @Test
    fun emptyStringUsesVersion1() {
        assertEquals(21, Qr.encode("").size)
    }

    @Test
    fun urlUsesExpectedVersion() {
        // 58 bytes: too big for version 3-M (42 bytes), fits version 4-M
        // (62 bytes), so the symbol is 17 + 4*4 = 33 modules square.
        val url = "https://example.com/drivewelcome/welcome-home-driver-12345"
        assertEquals(58, url.length)
        val matrix = Qr.encode(url)
        assertEquals(33, matrix.size)
        for (row in matrix) assertEquals(33, row.size)
    }

    @Test
    fun versionBoundariesMatchByteCapacities() {
        // Byte-mode capacities at EC level M for versions 1..10.
        val capacities = intArrayOf(14, 26, 42, 62, 84, 106, 122, 152, 180, 213)
        for ((index, capacity) in capacities.withIndex()) {
            val version = index + 1
            val expectedSize = 17 + 4 * version
            assertEquals(
                "capacity $capacity should use version $version",
                expectedSize,
                Qr.encode("a".repeat(capacity)).size
            )
            if (version > 1) {
                // One byte less than the previous capacity boundary + 1,
                // i.e. capacity of previous version + 1, must bump up.
                assertEquals(
                    expectedSize,
                    Qr.encode("a".repeat(capacities[index - 1] + 1)).size
                )
            }
        }
    }

    @Test
    fun maxCapacityUsesVersion10() {
        assertEquals(57, Qr.encode("a".repeat(213)).size)
    }

    @Test
    fun tooLongInputThrows() {
        try {
            Qr.encode("a".repeat(214))
            fail("Expected IllegalArgumentException for 214 bytes")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun tooLongUtf8InputThrows() {
        // Each 'é' is 2 bytes in UTF-8, so 107 of them is 214 bytes.
        try {
            Qr.encode("é".repeat(107))
            fail("Expected IllegalArgumentException for 214 UTF-8 bytes")
        } catch (expected: IllegalArgumentException) {
            // expected
        }
        // ...while 106 of them (212 bytes) still fits version 10.
        assertEquals(57, Qr.encode("é".repeat(106)).size)
    }

    @Test
    fun encodingIsDeterministic() {
        val a = Qr.encode("https://example.com/drivewelcome")
        val b = Qr.encode("https://example.com/drivewelcome")
        assertTrue(a.contentDeepEquals(b))
    }

    // ------------------------------------------------------------------
    // Function patterns
    // ------------------------------------------------------------------

    private fun assertFinder(matrix: Array<BooleanArray>, top: Int, left: Int) {
        for (dy in 0..6) {
            for (dx in 0..6) {
                val dist = maxOf(kotlin.math.abs(dx - 3), kotlin.math.abs(dy - 3))
                val expectedDark = dist != 2
                assertEquals(
                    "finder at ($left,$top) offset ($dx,$dy)",
                    expectedDark,
                    matrix[top + dy][left + dx]
                )
            }
        }
    }

    @Test
    fun finderPatternsInThreeCorners() {
        val matrix = Qr.encode("HELLO")
        val size = matrix.size
        assertFinder(matrix, top = 0, left = 0)
        assertFinder(matrix, top = 0, left = size - 7)
        assertFinder(matrix, top = size - 7, left = 0)
    }

    @Test
    fun separatorsAreLight() {
        val matrix = Qr.encode("HELLO")
        val size = matrix.size
        // Around the top-left finder.
        for (i in 0..7) {
            assertFalse(matrix[7][i])
            assertFalse(matrix[i][7])
        }
        // Around the top-right finder.
        for (i in 0..7) {
            assertFalse(matrix[7][size - 1 - i])
            assertFalse(matrix[i][size - 8])
        }
        // Around the bottom-left finder.
        for (i in 0..7) {
            assertFalse(matrix[size - 8][i])
            assertFalse(matrix[size - 1 - i][7])
        }
    }

    @Test
    fun timingPatternsAlternate() {
        val matrix = Qr.encode("HELLO")
        // Between the finders, timing modules alternate starting/ending dark.
        for (i in 8..12) {
            assertEquals("timing row at column $i", i % 2 == 0, matrix[6][i])
            assertEquals("timing column at row $i", i % 2 == 0, matrix[i][6])
        }
    }

    @Test
    fun darkModuleIsAlwaysDark() {
        for (text in listOf("HELLO", "a".repeat(60), "a".repeat(213))) {
            val matrix = Qr.encode(text)
            assertTrue(matrix[matrix.size - 8][8])
        }
    }

    @Test
    fun alignmentPatternPresentFromVersion2() {
        // 30 bytes -> version 3 (29x29), single alignment pattern at (22, 22).
        val matrix = Qr.encode("a".repeat(30))
        assertEquals(29, matrix.size)
        assertTrue(matrix[22][22]) // centre
        assertFalse(matrix[21][22]) // light ring
        assertFalse(matrix[22][21])
        assertTrue(matrix[20][22]) // dark border
        assertTrue(matrix[22][20])
        assertTrue(matrix[24][24])
    }

    // ------------------------------------------------------------------
    // Format information
    // ------------------------------------------------------------------

    /** Reads the 15 format bits from the first copy (around top-left finder). */
    private fun readFormatBitsFirstCopy(matrix: Array<BooleanArray>): Int {
        var bits = 0
        fun take(bitIndex: Int, x: Int, y: Int) {
            if (matrix[y][x]) bits = bits or (1 shl bitIndex)
        }
        for (i in 0..5) take(i, 8, i)
        take(6, 8, 7)
        take(7, 8, 8)
        take(8, 7, 8)
        for (i in 9..14) take(i, 14 - i, 8)
        return bits
    }

    /** Reads the 15 format bits from the second copy (split top-right/bottom-left). */
    private fun readFormatBitsSecondCopy(matrix: Array<BooleanArray>): Int {
        val size = matrix.size
        var bits = 0
        fun take(bitIndex: Int, x: Int, y: Int) {
            if (matrix[y][x]) bits = bits or (1 shl bitIndex)
        }
        for (i in 0..7) take(i, size - 1 - i, 8)
        for (i in 8..14) take(i, 8, size - 15 + i)
        return bits
    }

    @Test
    fun formatBitsAreValidForLevelM() {
        for (text in listOf("HELLO", "a".repeat(60), "a".repeat(150), "a".repeat(213))) {
            val matrix = Qr.encode(text)
            val first = readFormatBitsFirstCopy(matrix)
            val second = readFormatBitsSecondCopy(matrix)
            assertEquals("both format copies must agree", first, second)

            val unmasked = first xor 0x5412
            val data = unmasked ushr 10
            assertEquals("EC level indicator must be M (00)", 0, data ushr 3)
            val mask = data and 0b111
            assertTrue("mask in 0..7", mask in 0..7)

            // The 15-bit value must be a valid BCH codeword: divisible by
            // the generator polynomial 0x537 with zero remainder.
            var remainder = unmasked
            for (i in 14 downTo 10) {
                if (((remainder ushr i) and 1) != 0) {
                    remainder = remainder xor (0x537 shl (i - 10))
                }
            }
            assertEquals("format BCH remainder", 0, remainder)
        }
    }
}
