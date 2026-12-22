/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.util

object Inflate {
    private val lengthBase = intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31, 35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258)
    private val lengthExtra = intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0)
    private val distanceBase =
        intArrayOf(1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193, 257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577)
    private val distanceExtra = intArrayOf(0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13)
    private val codeOrder = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    private class Tree(
        lengths: IntArray,
    ) {
        val counts = IntArray(16)
        val symbols = IntArray(lengths.size)

        init {
            lengths.forEach { counts[it]++ }
            counts[0] = 0
            val offsets = IntArray(16)
            for (i in 1 until 15) offsets[i + 1] = offsets[i] + counts[i]
            lengths.forEachIndexed { symbol, length -> if (length != 0) symbols[offsets[length]++] = symbol }
        }
    }

    private val fixedLengths = Tree(IntArray(288) { if (it < 144) 8 else if (it < 256) 9 else if (it < 280) 7 else 8 })
    private val fixedDistances = Tree(IntArray(30) { 5 })

    fun gunzip(
        data: ByteArray,
        maxSize: Int,
    ): ByteArray? =
        runCatching {
            require(data.size > 18 && data[0] == 0x1f.toByte() && data[1] == 0x8b.toByte() && data[2].toInt() == 8) { "Pas un gzip" }
            val flags = data[3].toInt()
            var at = 10
            if (flags and 4 != 0) at += 2 + (data[at].toInt() and 0xff) + ((data[at + 1].toInt() and 0xff) shl 8)
            if (flags and 8 != 0) {
                while (data[at++].toInt() != 0) Unit
            }
            if (flags and 16 != 0) {
                while (data[at++].toInt() != 0) Unit
            }
            if (flags and 2 != 0) at += 2
            Reader(data, at, maxSize).run()
        }.getOrNull()

    private class Reader(
        private val data: ByteArray,
        private var at: Int,
        private val maxSize: Int,
    ) {
        private var out = ByteArray(1024)
        private var size = 0
        private var bitBuffer = 0
        private var bitCount = 0

        private fun bits(count: Int): Int {
            while (bitCount < count) {
                bitBuffer = bitBuffer or ((data[at++].toInt() and 0xff) shl bitCount)
                bitCount += 8
            }
            val value = bitBuffer and ((1 shl count) - 1)
            bitBuffer = bitBuffer ushr count
            bitCount -= count
            return value
        }

        private fun put(byte: Byte) {
            require(size < maxSize) { "Trop gros" }
            if (size == out.size) out = out.copyOf(size * 2)
            out[size++] = byte
        }

        private fun symbol(tree: Tree): Int {
            var code = 0
            var first = 0
            var index = 0
            for (length in 1..15) {
                code = code or bits(1)
                val count = tree.counts[length]
                if (code - count < first) return tree.symbols[index + (code - first)]
                index += count
                first = (first + count) shl 1
                code = code shl 1
            }
            throw IllegalArgumentException("Code invalide")
        }

        fun run(): ByteArray {
            do {
                val last = bits(1)
                when (bits(2)) {
                    0 -> stored()
                    1 -> compressed(fixedLengths, fixedDistances)
                    2 -> dynamic()
                    else -> throw IllegalArgumentException("Bloc invalide")
                }
            } while (last == 0)
            return out.copyOf(size)
        }

        private fun stored() {
            bitBuffer = 0
            bitCount = 0
            val length = (data[at].toInt() and 0xff) or ((data[at + 1].toInt() and 0xff) shl 8)
            at += 4
            repeat(length) { put(data[at++]) }
        }

        private fun dynamic() {
            val lengthCount = bits(5) + 257
            val distanceCount = bits(5) + 1
            val codeCount = bits(4) + 4
            val codeLengths = IntArray(19)
            for (i in 0 until codeCount) codeLengths[codeOrder[i]] = bits(3)
            val codes = Tree(codeLengths)
            val lengths = IntArray(lengthCount + distanceCount)
            var i = 0
            while (i < lengths.size) {
                val symbol = symbol(codes)
                if (symbol < 16) {
                    lengths[i++] = symbol
                } else {
                    val previous = if (symbol == 16) lengths[i - 1] else 0
                    val times =
                        when (symbol) {
                            16 -> 3 + bits(2)
                            17 -> 3 + bits(3)
                            else -> 11 + bits(7)
                        }
                    repeat(times) { lengths[i++] = previous }
                }
            }
            compressed(Tree(lengths.copyOfRange(0, lengthCount)), Tree(lengths.copyOfRange(lengthCount, lengths.size)))
        }

        private fun compressed(
            lengthTree: Tree,
            distanceTree: Tree,
        ) {
            while (true) {
                val symbol = symbol(lengthTree)
                when {
                    symbol < 256 -> put(symbol.toByte())
                    symbol == 256 -> return
                    else -> {
                        val length = lengthBase[symbol - 257] + bits(lengthExtra[symbol - 257])
                        val code = symbol(distanceTree)
                        val distance = distanceBase[code] + bits(distanceExtra[code])
                        require(distance <= size) { "Distance invalide" }
                        repeat(length) { put(out[size - distance]) }
                    }
                }
            }
        }
    }
}
