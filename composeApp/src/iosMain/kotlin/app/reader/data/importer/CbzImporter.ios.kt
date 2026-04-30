package app.reader.data.importer

// 简易 ZIP 解析器（支持 Store 方式，Deflate 暂不支持——iOS 上 CBZ 通常使用 Store）
actual fun extractZipEntries(data: ByteArray): List<Pair<String, ByteArray>> {
    val result = mutableListOf<Pair<String, ByteArray>>()
    var offset = 0

    while (offset + 30 <= data.size) {
        if (data[offset].toInt() and 0xFF != 0x50 ||
            data[offset + 1].toInt() and 0xFF != 0x4B ||
            data[offset + 2].toInt() and 0xFF != 0x03 ||
            data[offset + 3].toInt() and 0xFF != 0x04
        ) break

        val compressionMethod = readUShort(data, offset + 8)
        val compressedSize = readUInt(data, offset + 18)
        val uncompressedSize = readUInt(data, offset + 22)
        val nameLength = readUShort(data, offset + 26)
        val extraLength = readUShort(data, offset + 28)

        val nameStart = offset + 30
        val name = data.decodeToString(nameStart, nameStart + nameLength)
        val dataStart = nameStart + nameLength + extraLength

        if (!name.endsWith("/") && compressedSize > 0) {
            val compressedData = data.copyOfRange(dataStart, dataStart + compressedSize)
            val entryData = when (compressionMethod) {
                0 -> compressedData // Store
                8 -> inflateRawDeflate(compressedData, uncompressedSize) // Deflate
                else -> null
            }
            if (entryData != null) {
                result.add(name to entryData)
            }
        }

        offset = dataStart + compressedSize
    }

    return result
}

private fun readUShort(data: ByteArray, offset: Int): Int =
    (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

private fun readUInt(data: ByteArray, offset: Int): Int =
    (data[offset].toInt() and 0xFF) or
        ((data[offset + 1].toInt() and 0xFF) shl 8) or
        ((data[offset + 2].toInt() and 0xFF) shl 16) or
        ((data[offset + 3].toInt() and 0xFF) shl 24)

// 纯 Kotlin 实现的 raw deflate 解压（基于 inflate 算法）
// 对于 CBZ 文件，大多数工具使用 Store 模式（compressionMethod=0），
// 此处提供基础 deflate 支持以覆盖更多场景
private fun inflateRawDeflate(compressed: ByteArray, expectedSize: Int): ByteArray? {
    return try {
        val inflater = RawInflater(compressed)
        inflater.inflate(expectedSize)
    } catch (_: Exception) {
        null
    }
}

// 简化版 inflate 实现，处理 deflate 的 fixed/dynamic Huffman 和 stored blocks
private class RawInflater(private val input: ByteArray) {
    private var pos = 0
    private var bitBuf = 0
    private var bitCount = 0

    fun inflate(expectedSize: Int): ByteArray {
        val output = ByteArray(maxOf(expectedSize, input.size * 2))
        var outPos = 0
        var isFinal = false

        while (!isFinal) {
            isFinal = readBits(1) == 1
            when (readBits(2)) {
                0 -> { // Stored block
                    flushBits()
                    val len = readUShort()
                    readUShort() // nlen (complement, skip)
                    input.copyInto(output, outPos, pos, pos + len)
                    pos += len
                    outPos += len
                }
                1 -> outPos = inflateFixed(output, outPos) // Fixed Huffman
                2 -> outPos = inflateDynamic(output, outPos) // Dynamic Huffman
                else -> return output.copyOfRange(0, outPos)
            }
        }
        return output.copyOfRange(0, outPos)
    }

    private fun readBits(n: Int): Int {
        while (bitCount < n) {
            bitBuf = bitBuf or ((input[pos++].toInt() and 0xFF) shl bitCount)
            bitCount += 8
        }
        val value = bitBuf and ((1 shl n) - 1)
        bitBuf = bitBuf ushr n
        bitCount -= n
        return value
    }

    private fun flushBits() {
        bitBuf = 0
        bitCount = 0
    }

    private fun readUShort(): Int {
        val lo = input[pos++].toInt() and 0xFF
        val hi = input[pos++].toInt() and 0xFF
        return lo or (hi shl 8)
    }

    private fun inflateFixed(output: ByteArray, startPos: Int): Int {
        var outPos = startPos
        while (true) {
            val sym = decodeFixedLitLen()
            if (sym < 256) {
                output[outPos++] = sym.toByte()
            } else if (sym == 256) {
                break
            } else {
                val length = decodeLength(sym)
                val distCode = readBitsReversed(5)
                val distance = decodeDistance(distCode)
                for (i in 0 until length) {
                    output[outPos] = output[outPos - distance]
                    outPos++
                }
            }
        }
        return outPos
    }

    private fun decodeFixedLitLen(): Int {
        // Fixed Huffman: 0-143 → 8 bits, 144-255 → 9 bits, 256-279 → 7 bits, 280-287 → 8 bits
        var code = readBitsReversed(7)
        return when {
            code in 0..23 -> code + 256 // 7-bit codes: 256-279
            else -> {
                code = (code shl 1) or readBits(1)
                when {
                    code in 48..191 -> code - 48 // 8-bit codes: 0-143
                    code in 192..199 -> code - 192 + 280 // 8-bit codes: 280-287
                    else -> {
                        code = (code shl 1) or readBits(1)
                        code - 400 + 144 // 9-bit codes: 144-255
                    }
                }
            }
        }
    }

    private fun readBitsReversed(n: Int): Int {
        var value = readBits(n)
        var reversed = 0
        for (i in 0 until n) {
            reversed = (reversed shl 1) or (value and 1)
            value = value ushr 1
        }
        return reversed
    }

    private val lengthBase = intArrayOf(
        3, 4, 5, 6, 7, 8, 9, 10, 11, 13, 15, 17, 19, 23, 27, 31,
        35, 43, 51, 59, 67, 83, 99, 115, 131, 163, 195, 227, 258,
    )
    private val lengthExtra = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2,
        3, 3, 3, 3, 4, 4, 4, 4, 5, 5, 5, 5, 0,
    )
    private val distBase = intArrayOf(
        1, 2, 3, 4, 5, 7, 9, 13, 17, 25, 33, 49, 65, 97, 129, 193,
        257, 385, 513, 769, 1025, 1537, 2049, 3073, 4097, 6145, 8193, 12289, 16385, 24577,
    )
    private val distExtra = intArrayOf(
        0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6,
        7, 7, 8, 8, 9, 9, 10, 10, 11, 11, 12, 12, 13, 13,
    )

    private fun decodeLength(sym: Int): Int {
        val idx = sym - 257
        return lengthBase[idx] + readBits(lengthExtra[idx])
    }

    private fun decodeDistance(code: Int): Int {
        return distBase[code] + readBits(distExtra[code])
    }

    private fun inflateDynamic(output: ByteArray, startPos: Int): Int {
        val hlit = readBits(5) + 257
        val hdist = readBits(5) + 1
        val hclen = readBits(4) + 4

        val codeLenOrder = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)
        val codeLenLengths = IntArray(19)
        for (i in 0 until hclen) {
            codeLenLengths[codeLenOrder[i]] = readBits(3)
        }
        val codeLenTree = buildHuffmanTree(codeLenLengths)

        val lengths = IntArray(hlit + hdist)
        var i = 0
        while (i < lengths.size) {
            val sym = decodeHuffman(codeLenTree)
            when {
                sym < 16 -> lengths[i++] = sym
                sym == 16 -> {
                    val rep = readBits(2) + 3
                    val prev = if (i > 0) lengths[i - 1] else 0
                    repeat(rep) { lengths[i++] = prev }
                }
                sym == 17 -> {
                    val rep = readBits(3) + 3
                    repeat(rep) { lengths[i++] = 0 }
                }
                sym == 18 -> {
                    val rep = readBits(7) + 11
                    repeat(rep) { lengths[i++] = 0 }
                }
            }
        }

        val litLenTree = buildHuffmanTree(lengths.copyOfRange(0, hlit))
        val distTree = buildHuffmanTree(lengths.copyOfRange(hlit, hlit + hdist))

        var outPos = startPos
        while (true) {
            val sym = decodeHuffman(litLenTree)
            if (sym < 256) {
                output[outPos++] = sym.toByte()
            } else if (sym == 256) {
                break
            } else {
                val length = decodeLength(sym)
                val distCode = decodeHuffman(distTree)
                val distance = decodeDistance(distCode)
                for (j in 0 until length) {
                    output[outPos] = output[outPos - distance]
                    outPos++
                }
            }
        }
        return outPos
    }

    // Huffman 树节点：叶子节点 value >= 0，内部节点 value = -1
    private class HuffNode(var value: Int = -1, var left: HuffNode? = null, var right: HuffNode? = null)

    private fun buildHuffmanTree(lengths: IntArray): HuffNode {
        val root = HuffNode()
        val maxLen = lengths.max()
        if (maxLen == 0) return root

        // 按 code length 分配 Huffman 编码
        val blCount = IntArray(maxLen + 1)
        for (len in lengths) if (len > 0) blCount[len]++

        val nextCode = IntArray(maxLen + 1)
        var code = 0
        for (bits in 1..maxLen) {
            code = (code + blCount[bits - 1]) shl 1
            nextCode[bits] = code
        }

        for (sym in lengths.indices) {
            val len = lengths[sym]
            if (len == 0) continue
            var c = nextCode[len]++
            var node = root
            for (bit in len - 1 downTo 0) {
                val b = (c ushr bit) and 1
                if (b == 0) {
                    if (node.left == null) node.left = HuffNode()
                    node = node.left!!
                } else {
                    if (node.right == null) node.right = HuffNode()
                    node = node.right!!
                }
            }
            node.value = sym
        }
        return root
    }

    private fun decodeHuffman(tree: HuffNode): Int {
        var node = tree
        while (node.value == -1) {
            node = if (readBits(1) == 0) node.left!! else node.right!!
        }
        return node.value
    }
}
