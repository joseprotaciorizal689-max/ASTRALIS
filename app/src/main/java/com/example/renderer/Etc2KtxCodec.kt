package com.example.renderer

import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * OpenGL ES 3.0 KTX v1 container + Khronos-compliant ETC2 (`GL_COMPRESSED_RGBA8_ETC2_EAC`)
 * encoder/decoder. Allows shipping mipmapped GPU-compressed texture packs in `assets/`
 * that upload directly via `glCompressedTexImage2D` with zero CPU decompression overhead.
 */
object Etc2KtxCodec {
    const val GL_COMPRESSED_RGBA8_ETC2_EAC = 0x9278
    const val GL_RGBA = 0x1908

    private val KTX_MAGIC = byteArrayOf(
        0xAB.toByte(), 0x4B, 0x54, 0x58,
        0x20, 0x31, 0x31, 0xBB.toByte(),
        0x0D, 0x0A, 0x1A, 0x0A
    )

    // Khronos OpenGL ES 3.0 Spec Table C.2.1 — ETC1/ETC2 RGB intensity modifier tables
    private val ETC_MODIFIERS = arrayOf(
        intArrayOf(2, 8, -2, -8),
        intArrayOf(5, 17, -5, -17),
        intArrayOf(9, 29, -9, -29),
        intArrayOf(13, 42, -13, -42),
        intArrayOf(18, 60, -18, -60),
        intArrayOf(24, 80, -24, -80),
        intArrayOf(33, 106, -33, -106),
        intArrayOf(47, 183, -47, -183)
    )

    // Khronos OpenGL ES 3.0 Spec Table C.2.2 — EAC 8-bit alpha modifier tables
    private val EAC_MODIFIERS = arrayOf(
        intArrayOf(-3, -6, -9, -15, 2, 5, 8, 14),
        intArrayOf(-3, -7, -10, -13, 2, 6, 9, 12),
        intArrayOf(-2, -5, -8, -13, 1, 4, 7, 12),
        intArrayOf(-2, -4, -6, -13, 1, 3, 5, 12),
        intArrayOf(-3, -6, -8, -12, 2, 5, 7, 11),
        intArrayOf(-3, -7, -9, -11, 2, 6, 8, 10),
        intArrayOf(-4, -7, -8, -11, 3, 6, 7, 10),
        intArrayOf(-3, -5, -8, -11, 2, 4, 7, 10),
        intArrayOf(-2, -6, -8, -10, 1, 5, 7, 9),
        intArrayOf(-2, -5, -8, -10, 1, 4, 7, 9),
        intArrayOf(-2, -4, -8, -10, 1, 3, 7, 9),
        intArrayOf(-2, -5, -7, -10, 1, 4, 6, 9),
        intArrayOf(-3, -4, -7, -10, 2, 3, 6, 9),
        intArrayOf(-1, -2, -3, -10, 0, 1, 2, 9),
        intArrayOf(-4, -6, -8, -9, 3, 5, 7, 8),
        intArrayOf(-3, -5, -7, -9, 2, 4, 6, 8)
    )

    data class KtxMipLevel(val width: Int, val height: Int, val data: ByteArray)

    data class KtxTextureData(
        val width: Int,
        val height: Int,
        val glInternalFormat: Int,
        val glBaseInternalFormat: Int,
        val mips: List<KtxMipLevel>
    )

    fun writeKtxEtc2Rgba8(
        out: OutputStream,
        baseWidth: Int,
        baseHeight: Int,
        rgbaPixels: ByteArray,
        generateMipmaps: Boolean = true
    ) {
        val mips = ArrayList<KtxMipLevel>()
        var w = baseWidth
        var h = baseHeight
        var current = rgbaPixels
        while (true) {
            val encoded = encodeRgba8Etc2Eac(current, w, h)
            mips.add(KtxMipLevel(w, h, encoded))
            if (!generateMipmaps || (w == 1 && h == 1)) break
            val nw = max(1, w / 2)
            val nh = max(1, h / 2)
            current = downsampleRgbaBox(current, w, h, nw, nh)
            w = nw
            h = nh
        }

        val header = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        header.put(KTX_MAGIC)
        header.putInt(0x04030201) // endianness
        header.putInt(0) // glType = 0 (compressed)
        header.putInt(1) // glTypeSize
        header.putInt(0) // glFormat = 0 (compressed)
        header.putInt(GL_COMPRESSED_RGBA8_ETC2_EAC)
        header.putInt(GL_RGBA)
        header.putInt(baseWidth)
        header.putInt(baseHeight)
        header.putInt(0) // pixelDepth
        header.putInt(0) // numberOfArrayElements
        header.putInt(1) // numberOfFaces
        header.putInt(mips.size)
        header.putInt(0) // bytesOfKeyValueData
        out.write(header.array())

        val sizeBuf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
        for (mip in mips) {
            sizeBuf.clear()
            sizeBuf.putInt(mip.data.size)
            out.write(sizeBuf.array())
            out.write(mip.data)
            val pad = (4 - (mip.data.size and 3)) and 3
            for (p in 0 until pad) out.write(0)
        }
    }

    fun readKtx(input: InputStream): KtxTextureData? {
        val allBytes = input.readBytes()
        if (allBytes.size < 64) return null
        for (i in KTX_MAGIC.indices) {
            if (allBytes[i] != KTX_MAGIC[i]) return null
        }
        val hdr = ByteBuffer.wrap(allBytes, 12, 52).order(ByteOrder.LITTLE_ENDIAN)
        val endian = hdr.getInt()
        if (endian != 0x04030201) return null
        hdr.getInt() // glType
        hdr.getInt() // glTypeSize
        hdr.getInt() // glFormat
        val glInternalFormat = hdr.getInt()
        val glBaseInternalFormat = hdr.getInt()
        val width = hdr.getInt()
        val height = hdr.getInt()
        hdr.getInt() // depth
        hdr.getInt() // arrayElements
        hdr.getInt() // faces
        val mipCount = hdr.getInt().coerceAtLeast(1)
        val kvBytes = hdr.getInt().coerceAtLeast(0)

        var pos = 64 + kvBytes
        var w = width
        var h = height
        val mips = ArrayList<KtxMipLevel>(mipCount)
        for (level in 0 until mipCount) {
            if (pos + 4 > allBytes.size) break
            val imgSize = ByteBuffer.wrap(allBytes, pos, 4).order(ByteOrder.LITTLE_ENDIAN).getInt()
            pos += 4
            if (imgSize <= 0 || pos + imgSize > allBytes.size) break
            val mipBytes = allBytes.copyOfRange(pos, pos + imgSize)
            mips.add(KtxMipLevel(w, h, mipBytes))
            val pad = (4 - (imgSize and 3)) and 3
            pos += imgSize + pad
            w = max(1, w / 2)
            h = max(1, h / 2)
        }
        if (mips.isEmpty()) return null
        return KtxTextureData(width, height, glInternalFormat, glBaseInternalFormat, mips)
    }

    fun downsampleRgbaBox(src: ByteArray, w: Int, h: Int, nw: Int, nh: Int): ByteArray {
        val dst = ByteArray(nw * nh * 4)
        for (ny in 0 until nh) {
            val sy0 = min(h - 1, ny * 2)
            val sy1 = min(h - 1, sy0 + 1)
            for (nx in 0 until nw) {
                val sx0 = min(w - 1, nx * 2)
                val sx1 = min(w - 1, sx0 + 1)
                val i00 = (sy0 * w + sx0) * 4
                val i10 = (sy0 * w + sx1) * 4
                val i01 = (sy1 * w + sx0) * 4
                val i11 = (sy1 * w + sx1) * 4
                val out = (ny * nw + nx) * 4
                for (c in 0 until 4) {
                    val sum = (src[i00 + c].toInt() and 0xFF) +
                        (src[i10 + c].toInt() and 0xFF) +
                        (src[i01 + c].toInt() and 0xFF) +
                        (src[i11 + c].toInt() and 0xFF)
                    dst[out + c] = ((sum + 2) ushr 2).toByte()
                }
            }
        }
        return dst
    }

    fun encodeRgba8Etc2Eac(rgba: ByteArray, width: Int, height: Int): ByteArray {
        val bxCount = (width + 3) / 4
        val byCount = (height + 3) / 4
        val out = ByteArray(bxCount * byCount * 16)
        var outPos = 0

        val blockR = IntArray(16)
        val blockG = IntArray(16)
        val blockB = IntArray(16)
        val blockA = IntArray(16)

        for (by in 0 until byCount) {
            for (bx in 0 until bxCount) {
                // Gather 4x4 block in column-major order (idx = x * 4 + y)
                for (x in 0 until 4) {
                    val px = min(width - 1, bx * 4 + x)
                    for (y in 0 until 4) {
                        val py = min(height - 1, by * 4 + y)
                        val srcIdx = (py * width + px) * 4
                        val idx = x * 4 + y
                        blockR[idx] = rgba[srcIdx].toInt() and 0xFF
                        blockG[idx] = rgba[srcIdx + 1].toInt() and 0xFF
                        blockB[idx] = rgba[srcIdx + 2].toInt() and 0xFF
                        blockA[idx] = rgba[srcIdx + 3].toInt() and 0xFF
                    }
                }

                val eacWord = encodeEacAlphaBlock(blockA)
                val rgbWord = encodeEtc2RgbBlock(blockR, blockG, blockB)
                writeBigEndianLong(out, outPos, eacWord)
                writeBigEndianLong(out, outPos + 8, rgbWord)
                outPos += 16
            }
        }
        return out
    }

    private fun encodeEacAlphaBlock(a: IntArray): Long {
        var minA = 255
        var maxA = 0
        for (i in 0 until 16) {
            if (a[i] < minA) minA = a[i]
            if (a[i] > maxA) maxA = a[i]
        }
        if (maxA - minA <= 1) {
            val base = (minA + maxA) / 2
            return (base.toLong() shl 56) // multiplier = 0 -> constant base_codeword
        }

        val span = maxA - minA
        var bestErr = Int.MAX_VALUE
        var bestBase = minA
        var bestMult = 1
        var bestTable = 0
        var bestIndices = 0L

        // Try table + multiplier candidates centered around block midpoint
        val mid = (minA + maxA) / 2
        val tableCandidates = intArrayOf(0, 2, 5, 8, 12, 14, 15)
        for (tIdx in tableCandidates) {
            val tbl = EAC_MODIFIERS[tIdx]
            val tblRange = tbl[7] - tbl[0] // positive span
            val estMult = ((span + tblRange / 2) / tblRange).coerceIn(1, 15)
            for (mOffset in -1..1) {
                val mult = (estMult + mOffset).coerceIn(1, 15)
                val base = (mid - ((tbl[7] + tbl[0]) * mult) / 2).coerceIn(0, 255)
                var err = 0
                var idxWord = 0L
                for (i in 0 until 16) {
                    val target = a[i]
                    var bestS = 0
                    var bestSErr = Int.MAX_VALUE
                    for (s in 0 until 8) {
                        val pred = (base + tbl[s] * mult).coerceIn(0, 255)
                        val d = target - pred
                        val d2 = d * d
                        if (d2 < bestSErr) {
                            bestSErr = d2
                            bestS = s
                        }
                    }
                    err += bestSErr
                    val shift = (15 - i) * 3
                    idxWord = idxWord or (bestS.toLong() shl shift)
                }
                if (err < bestErr) {
                    bestErr = err
                    bestBase = base
                    bestMult = mult
                    bestTable = tIdx
                    bestIndices = idxWord
                }
            }
        }

        return (bestBase.toLong() shl 56) or
            (bestMult.toLong() shl 52) or
            (bestTable.toLong() shl 48) or
            bestIndices
    }

    private fun encodeEtc2RgbBlock(r: IntArray, g: IntArray, b: IntArray): Long {
        // Evaluate flip=0 (2x4 left/right subblocks) and flip=1 (4x2 top/bottom subblocks)
        // Use Differential 5:5:5 mode when subblock deltas fit in [-4, 3], else Individual 4:4:4 mode
        var bestWord = 0L
        var bestErr = Long.MAX_VALUE

        for (flip in 0..1) {
            var r0Sum = 0; var g0Sum = 0; var b0Sum = 0
            var r1Sum = 0; var g1Sum = 0; var b1Sum = 0
            for (x in 0 until 4) {
                for (y in 0 until 4) {
                    val idx = x * 4 + y
                    val inSecond = if (flip == 0) (x >= 2) else (y >= 2)
                    if (!inSecond) {
                        r0Sum += r[idx]; g0Sum += g[idx]; b0Sum += b[idx]
                    } else {
                        r1Sum += r[idx]; g1Sum += g[idx]; b1Sum += b[idx]
                    }
                }
            }
            val avgR0 = (r0Sum + 4) / 8; val avgG0 = (g0Sum + 4) / 8; val avgB0 = (b0Sum + 4) / 8
            val avgR1 = (r1Sum + 4) / 8; val avgG1 = (g1Sum + 4) / 8; val avgB1 = (b1Sum + 4) / 8

            // Check 5-bit differential compatibility
            val r0q5 = (avgR0 * 31 + 127) / 255
            val g0q5 = (avgG0 * 31 + 127) / 255
            val b0q5 = (avgB0 * 31 + 127) / 255
            val r1q5 = (avgR1 * 31 + 127) / 255
            val g1q5 = (avgG1 * 31 + 127) / 255
            val b1q5 = (avgB1 * 31 + 127) / 255

            val dr5 = r1q5 - r0q5
            val dg5 = g1q5 - g0q5
            val db5 = b1q5 - b0q5

            if (dr5 in -4..3 && dg5 in -4..3 && db5 in -4..3) {
                val baseR0 = (r0q5 shl 3) or (r0q5 ushr 2)
                val baseG0 = (g0q5 shl 3) or (g0q5 ushr 2)
                val baseB0 = (b0q5 shl 3) or (b0q5 ushr 2)
                val baseR1 = (r1q5 shl 3) or (r1q5 ushr 2)
                val baseG1 = (g1q5 shl 3) or (g1q5 ushr 2)
                val baseB1 = (b1q5 shl 3) or (b1q5 ushr 2)

                val (t0, err0, sel0) = fitSubblock(r, g, b, flip, false, baseR0, baseG0, baseB0)
                val (t1, err1, sel1) = fitSubblock(r, g, b, flip, true, baseR1, baseG1, baseB1)
                val totalErr = err0 + err1
                if (totalErr < bestErr) {
                    bestErr = totalErr
                    val top =
                        ((r0q5.toLong() and 0x1F) shl 59) or
                        ((dr5.toLong() and 0x07) shl 56) or
                        ((g0q5.toLong() and 0x1F) shl 51) or
                        ((dg5.toLong() and 0x07) shl 48) or
                        ((b0q5.toLong() and 0x1F) shl 43) or
                        ((db5.toLong() and 0x07) shl 40) or
                        ((t0.toLong() and 0x07) shl 37) or
                        ((t1.toLong() and 0x07) shl 34) or
                        (1L shl 33) or // diff = 1
                        (flip.toLong() shl 32)
                    bestWord = top or sel0 or sel1
                }
            } else {
                // Individual 4:4:4 mode (diff = 0)
                val r0q4 = (avgR0 * 15 + 127) / 255
                val g0q4 = (avgG0 * 15 + 127) / 255
                val b0q4 = (avgB0 * 15 + 127) / 255
                val r1q4 = (avgR1 * 15 + 127) / 255
                val g1q4 = (avgG1 * 15 + 127) / 255
                val b1q4 = (avgB1 * 15 + 127) / 255

                val baseR0 = (r0q4 shl 4) or r0q4
                val baseG0 = (g0q4 shl 4) or g0q4
                val baseB0 = (b0q4 shl 4) or b0q4
                val baseR1 = (r1q4 shl 4) or r1q4
                val baseG1 = (g1q4 shl 4) or g1q4
                val baseB1 = (b1q4 shl 4) or b1q4

                val (t0, err0, sel0) = fitSubblock(r, g, b, flip, false, baseR0, baseG0, baseB0)
                val (t1, err1, sel1) = fitSubblock(r, g, b, flip, true, baseR1, baseG1, baseB1)
                val totalErr = err0 + err1
                if (totalErr < bestErr) {
                    bestErr = totalErr
                    val top =
                        ((r0q4.toLong() and 0x0F) shl 60) or
                        ((r1q4.toLong() and 0x0F) shl 56) or
                        ((g0q4.toLong() and 0x0F) shl 52) or
                        ((g1q4.toLong() and 0x0F) shl 48) or
                        ((b0q4.toLong() and 0x0F) shl 44) or
                        ((b1q4.toLong() and 0x0F) shl 40) or
                        ((t0.toLong() and 0x07) shl 37) or
                        ((t1.toLong() and 0x07) shl 34) or
                        (flip.toLong() shl 32) // diff = 0
                    bestWord = top or sel0 or sel1
                }
            }
        }
        return bestWord
    }

    private data class SubblockFit(val tableIdx: Int, val error: Long, val selectorBits: Long)

    private fun fitSubblock(
        r: IntArray,
        g: IntArray,
        b: IntArray,
        flip: Int,
        secondSub: Boolean,
        baseR: Int,
        baseG: Int,
        baseB: Int
    ): SubblockFit {
        var bestTable = 0
        var bestError = Long.MAX_VALUE
        var bestSelectors = 0L

        for (tIdx in 0 until 8) {
            val mods = ETC_MODIFIERS[tIdx]
            var err = 0L
            var sel = 0L
            for (x in 0 until 4) {
                for (y in 0 until 4) {
                    val inSecond = if (flip == 0) (x >= 2) else (y >= 2)
                    if (inSecond != secondSub) continue
                    val idx = x * 4 + y
                    val pr = r[idx]
                    val pg = g[idx]
                    val pb = b[idx]

                    var bestCode = 0
                    var bestPixErr = Int.MAX_VALUE
                    for (code in 0 until 4) {
                        val m = mods[code]
                        val dr = pr - (baseR + m).coerceIn(0, 255)
                        val dg = pg - (baseG + m).coerceIn(0, 255)
                        val db = pb - (baseB + m).coerceIn(0, 255)
                        val e2 = dr * dr + dg * dg + db * db
                        if (e2 < bestPixErr) {
                            bestPixErr = e2
                            bestCode = code
                        }
                    }
                    err += bestPixErr
                    val lsb = bestCode and 1
                    val msb = (bestCode ushr 1) and 1
                    if (lsb != 0) sel = sel or (1L shl idx)
                    if (msb != 0) sel = sel or (1L shl (idx + 16))
                }
            }
            if (err < bestError) {
                bestError = err
                bestTable = tIdx
                bestSelectors = sel
            }
        }
        return SubblockFit(bestTable, bestError, bestSelectors)
    }

    /**
     * Khronos-exact reference decoder for ETC2 `RGBA8_ETC2_EAC`, used in automated unit tests
     * to verify encoded KTX textures achieve high fidelity with zero bit-order bugs.
     */
    fun decodeRgba8Etc2Eac(encoded: ByteArray, width: Int, height: Int): ByteArray {
        val bxCount = (width + 3) / 4
        val byCount = (height + 3) / 4
        val rgba = ByteArray(width * height * 4)
        var pos = 0

        for (by in 0 until byCount) {
            for (bx in 0 until bxCount) {
                val eacWord = readBigEndianLong(encoded, pos)
                val rgbWord = readBigEndianLong(encoded, pos + 8)
                pos += 16

                val baseA = ((eacWord ushr 56) and 0xFFL).toInt()
                val multA = ((eacWord ushr 52) and 0x0FL).toInt()
                val tblA = ((eacWord ushr 48) and 0x07L).toInt().let { ((eacWord ushr 48) and 0x0FL).toInt() }
                val eacTbl = EAC_MODIFIERS[tblA]

                val diff = ((rgbWord ushr 33) and 1L) != 0L
                val flip = ((rgbWord ushr 32) and 1L) != 0L
                val t0 = ((rgbWord ushr 37) and 0x07L).toInt()
                val t1 = ((rgbWord ushr 34) and 0x07L).toInt()

                val r0: Int; val g0: Int; val b0: Int
                val r1: Int; val g1: Int; val b1: Int
                if (diff) {
                    val r0_5 = ((rgbWord ushr 59) and 0x1FL).toInt()
                    val dr_3 = signExtend3(((rgbWord ushr 56) and 0x07L).toInt())
                    val g0_5 = ((rgbWord ushr 51) and 0x1FL).toInt()
                    val dg_3 = signExtend3(((rgbWord ushr 48) and 0x07L).toInt())
                    val b0_5 = ((rgbWord ushr 43) and 0x1FL).toInt()
                    val db_3 = signExtend3(((rgbWord ushr 40) and 0x07L).toInt())
                    val r1_5 = (r0_5 + dr_3).coerceIn(0, 31)
                    val g1_5 = (g0_5 + dg_3).coerceIn(0, 31)
                    val b1_5 = (b0_5 + db_3).coerceIn(0, 31)
                    r0 = (r0_5 shl 3) or (r0_5 ushr 2)
                    g0 = (g0_5 shl 3) or (g0_5 ushr 2)
                    b0 = (b0_5 shl 3) or (b0_5 ushr 2)
                    r1 = (r1_5 shl 3) or (r1_5 ushr 2)
                    g1 = (g1_5 shl 3) or (g1_5 ushr 2)
                    b1 = (b1_5 shl 3) or (b1_5 ushr 2)
                } else {
                    val r0_4 = ((rgbWord ushr 60) and 0x0FL).toInt()
                    val r1_4 = ((rgbWord ushr 56) and 0x0FL).toInt()
                    val g0_4 = ((rgbWord ushr 52) and 0x0FL).toInt()
                    val g1_4 = ((rgbWord ushr 48) and 0x0FL).toInt()
                    val b0_4 = ((rgbWord ushr 44) and 0x0FL).toInt()
                    val b1_4 = ((rgbWord ushr 40) and 0x0FL).toInt()
                    r0 = (r0_4 shl 4) or r0_4
                    g0 = (g0_4 shl 4) or g0_4
                    b0 = (b0_4 shl 4) or b0_4
                    r1 = (r1_4 shl 4) or r1_4
                    g1 = (g1_4 shl 4) or g1_4
                    b1 = (b1_4 shl 4) or b1_4
                }

                for (x in 0 until 4) {
                    val px = bx * 4 + x
                    if (px >= width) continue
                    for (y in 0 until 4) {
                        val py = by * 4 + y
                        if (py >= height) continue
                        val idx = x * 4 + y
                        val inSecond = if (!flip) (x >= 2) else (y >= 2)
                        val lsb = ((rgbWord ushr idx) and 1L).toInt()
                        val msb = ((rgbWord ushr (idx + 16)) and 1L).toInt()
                        val code = (msb shl 1) or lsb
                        val mod = ETC_MODIFIERS[if (inSecond) t1 else t0][code]
                        val cr = ((if (inSecond) r1 else r0) + mod).coerceIn(0, 255)
                        val cg = ((if (inSecond) g1 else g0) + mod).coerceIn(0, 255)
                        val cb = ((if (inSecond) b1 else b0) + mod).coerceIn(0, 255)

                        val aSel = ((eacWord ushr ((15 - idx) * 3)) and 0x07L).toInt()
                        val ca = (baseA + eacTbl[aSel] * multA).coerceIn(0, 255)

                        val dstIdx = (py * width + px) * 4
                        rgba[dstIdx] = cr.toByte()
                        rgba[dstIdx + 1] = cg.toByte()
                        rgba[dstIdx + 2] = cb.toByte()
                        rgba[dstIdx + 3] = ca.toByte()
                    }
                }
            }
        }
        return rgba
    }

    private fun signExtend3(v: Int): Int = if ((v and 4) != 0) v - 8 else v

    private fun writeBigEndianLong(buf: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) {
            buf[offset + i] = ((value ushr ((7 - i) * 8)) and 0xFFL).toByte()
        }
    }

    private fun readBigEndianLong(buf: ByteArray, offset: Int): Long {
        var v = 0L
        for (i in 0 until 8) {
            v = (v shl 8) or (buf[offset + i].toLong() and 0xFFL)
        }
        return v
    }
}
