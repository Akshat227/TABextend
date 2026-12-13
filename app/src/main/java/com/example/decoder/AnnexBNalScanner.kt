package com.example.decoder

/**
 * Parses H.264 Annex-B byte streams (0x000001 / 0x00000001 start codes)
 * without copying pixel data.
 */
object AnnexBNalScanner {

  data class NalSlice(
    val startOffset: Int,
    val scLength: Int,
    val endOffset: Int,
    val nalType: Int,
  ) {
    fun toByteArray(source: ByteArray): ByteArray = source.copyOfRange(startOffset, endOffset)
  }

  fun findNalSlices(data: ByteArray): List<NalSlice> {
    val starts = mutableListOf<Pair<Int, Int>>()
    var i = 0
    while (i + 2 < data.size) {
      if (data[i].toInt() == 0 && data[i + 1].toInt() == 0) {
        if (data[i + 2].toInt() == 1) {
          starts += i to 3
          i += 3
          continue
        } else if (i + 3 < data.size && data[i + 2].toInt() == 0 && data[i + 3].toInt() == 1) {
          starts += i to 4
          i += 4
          continue
        }
      }
      i++
    }
    if (starts.isEmpty()) return emptyList()

    val slices = ArrayList<NalSlice>(starts.size)
    for (idx in starts.indices) {
      val (pos, scLen) = starts[idx]
      val end = if (idx + 1 < starts.size) starts[idx + 1].first else data.size
      val headerOffset = pos + scLen
      val nalType = if (headerOffset < end) (data[headerOffset].toInt() and 0x1F) else 0
      slices += NalSlice(pos, scLen, end, nalType)
    }
    return slices
  }

  fun containsSpsOrPps(data: ByteArray): Boolean =
    findNalSlices(data).any { it.nalType == 7 || it.nalType == 8 }

  fun containsIdr(data: ByteArray): Boolean =
    findNalSlices(data).any { it.nalType == 5 }

  fun extractSpsAndPps(data: ByteArray): Pair<ByteArray?, ByteArray?> {
    var sps: ByteArray? = null
    var pps: ByteArray? = null
    for (slice in findNalSlices(data)) {
      when (slice.nalType) {
        7 -> sps = slice.toByteArray(data)
        8 -> pps = slice.toByteArray(data)
      }
    }
    return sps to pps
  }
}
