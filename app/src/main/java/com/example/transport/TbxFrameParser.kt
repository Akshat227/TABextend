package com.example.transport

import com.example.decoder.AnnexBNalScanner
import com.example.decoder.H264AccessUnit
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Parses incoming byte chunks into H264AccessUnit packets.
 * Supports both TabExtend TBX1 24-byte framed packets and raw Annex-B streams.
 */
class TbxFrameParser {
  companion object {
    val TBX_MAGIC = byteArrayOf('T'.code.toByte(), 'B'.code.toByte(), 'X'.code.toByte(), '1'.code.toByte())
    const val HEADER_SIZE = 24
    const val MAX_PAYLOAD_BYTES = 8 * 1024 * 1024 // 8 MiB sanity limit
    const val FLAG_KEYFRAME = 1 shl 0
    const val FLAG_CONFIG = 1 shl 1
    const val FLAG_JSON_META = 1 shl 2
  }

  private val buffer = ByteArrayOutputStream(64 * 1024)
  private var rawSequence = 0
  private var detectedMode: Mode = Mode.UNKNOWN

  private enum class Mode {
    UNKNOWN,
    TBX1,
    RAW_ANNEX_B,
  }

  fun feed(chunk: ByteArray, length: Int = chunk.size): List<H264AccessUnit> {
    if (length <= 0) return emptyList()
    buffer.write(chunk, 0, length)
    val out = mutableListOf<H264AccessUnit>()

    while (true) {
      val current = buffer.toByteArray()
      if (detectedMode == Mode.UNKNOWN) {
        if (current.size < 4) break
        detectedMode =
          if (current[0] == TBX_MAGIC[0] &&
            current[1] == TBX_MAGIC[1] &&
            current[2] == TBX_MAGIC[2] &&
            current[3] == TBX_MAGIC[3]
          ) {
            Mode.TBX1
          } else {
            Mode.RAW_ANNEX_B
          }
      }

      if (detectedMode == Mode.TBX1) {
        if (current.size < HEADER_SIZE) break
        val headerBuf = ByteBuffer.wrap(current, 0, HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
        val m0 = headerBuf.get()
        val m1 = headerBuf.get()
        val m2 = headerBuf.get()
        val m3 = headerBuf.get()
        if (m0 != TBX_MAGIC[0] || m1 != TBX_MAGIC[1] || m2 != TBX_MAGIC[2] || m3 != TBX_MAGIC[3]) {
          // Resynchronize if stream corrupted; drop 1 byte.
          consumePrefix(current, 1)
          continue
        }
        val flags = headerBuf.int
        val sequence = headerBuf.int
        val captureTsUs = headerBuf.long
        val payloadLen = headerBuf.int
        if (payloadLen <= 0 || payloadLen > MAX_PAYLOAD_BYTES) {
          consumePrefix(current, HEADER_SIZE)
          continue
        }
        val totalLen = HEADER_SIZE + payloadLen
        if (current.size < totalLen) break

        val payload = current.copyOfRange(HEADER_SIZE, totalLen)
        consumePrefix(current, totalLen)

        if ((flags and FLAG_JSON_META) == 0) {
          out +=
            H264AccessUnit(
              data = payload,
              captureTimestampUs = captureTsUs,
              receivedTimeNs = System.nanoTime(),
              isKeyFrame = (flags and FLAG_KEYFRAME) != 0 || AnnexBNalScanner.containsIdr(payload),
              isCodecConfig = (flags and FLAG_CONFIG) != 0 || AnnexBNalScanner.containsSpsOrPps(payload),
              sequence = sequence,
            )
        }
      } else {
        // RAW_ANNEX_B mode: split on start codes once a complete NALU boundary is visible.
        val slices = AnnexBNalScanner.findNalSlices(current)
        if (slices.size < 2) {
          if (current.size > MAX_PAYLOAD_BYTES) {
            buffer.reset()
          }
          break
        }
        val completedCount = slices.size - 1
        val lastCompletedEnd = slices[completedCount - 1].endOffset
        for (i in 0 until completedCount) {
          val s = slices[i]
          val nalu = s.toByteArray(current)
          out +=
            H264AccessUnit(
              data = nalu,
              captureTimestampUs = System.nanoTime() / 1000L,
              receivedTimeNs = System.nanoTime(),
              isKeyFrame = s.nalType == 5,
              isCodecConfig = s.nalType == 7 || s.nalType == 8,
              sequence = rawSequence++,
            )
        }
        consumePrefix(current, lastCompletedEnd)
      }
    }
    return out
  }

  /**
   * Parses a discrete packet (such as one WebSocket binary message) that already
   * represents a full TBX1 frame or one Annex-B access unit.
   */
  fun parseSinglePacket(packet: ByteArray): H264AccessUnit? {
    if (packet.size >= HEADER_SIZE &&
      packet[0] == TBX_MAGIC[0] &&
      packet[1] == TBX_MAGIC[1] &&
      packet[2] == TBX_MAGIC[2] &&
      packet[3] == TBX_MAGIC[3]
    ) {
      val header = ByteBuffer.wrap(packet, 0, HEADER_SIZE).order(ByteOrder.BIG_ENDIAN)
      header.position(4)
      val flags = header.int
      val sequence = header.int
      val captureTsUs = header.long
      val payloadLen = header.int
      if (payloadLen <= 0 || HEADER_SIZE + payloadLen > packet.size) return null
      if ((flags and FLAG_JSON_META) != 0) return null
      val payload = packet.copyOfRange(HEADER_SIZE, HEADER_SIZE + payloadLen)
      return H264AccessUnit(
        data = payload,
        captureTimestampUs = captureTsUs,
        receivedTimeNs = System.nanoTime(),
        isKeyFrame = (flags and FLAG_KEYFRAME) != 0 || AnnexBNalScanner.containsIdr(payload),
        isCodecConfig = (flags and FLAG_CONFIG) != 0 || AnnexBNalScanner.containsSpsOrPps(payload),
        sequence = sequence,
      )
    }

    if (AnnexBNalScanner.findNalSlices(packet).isEmpty()) return null
    return H264AccessUnit(
      data = packet,
      captureTimestampUs = System.nanoTime() / 1000L,
      receivedTimeNs = System.nanoTime(),
      isKeyFrame = AnnexBNalScanner.containsIdr(packet),
      isCodecConfig = AnnexBNalScanner.containsSpsOrPps(packet),
      sequence = rawSequence++,
    )
  }

  fun reset() {
    buffer.reset()
    detectedMode = Mode.UNKNOWN
    rawSequence = 0
  }

  private fun consumePrefix(full: ByteArray, count: Int) {
    buffer.reset()
    if (count < full.size) {
      buffer.write(full, count, full.size - count)
    }
  }
}
