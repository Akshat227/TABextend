package com.example.transport

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import com.example.core.model.ConnectionConfig
import com.example.decoder.AnnexBNalScanner
import com.example.decoder.CodecCapabilityInfo
import com.example.decoder.H264AccessUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import java.nio.ByteBuffer

/**
 * Diagnostic loopback generator that encodes real YUV420 test frames into an
 * H.264 Annex-B stream using Android's MediaCodec AVC encoder and feeds them
 * directly into the TabExtend MediaCodecH264Decoder + SurfaceView pipeline.
 *
 * Useful for verifying decoder & SurfaceView stability on the Lenovo TB-8304F1
 * without requiring an external Windows server.
 */
class LocalCodecSelfTestReceiver : H264StreamReceiver {

  override fun receive(
    config: ConnectionConfig,
    selectedDecoder: CodecCapabilityInfo,
  ): Flow<ReceiverEvent> =
    flow {
      val width = config.profile.width
      val height = config.profile.height
      val fps = config.profile.fps
      val endpoint = "Loopback H.264 (${width}×${height}@${fps})"
      emit(ReceiverEvent.Connecting(endpoint))

      val encoderSelection = findAvcEncoderAndColorFormat()
      if (encoderSelection == null) {
        emit(ReceiverEvent.Error("No compatible H.264 YUV420 encoder found on this device for self-test.", fatal = true))
        return@flow
      }

      val (encoderName, colorFormat) = encoderSelection
      var encoder: MediaCodec? = null
      try {
        val format =
          MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, colorFormat)
            setInteger(MediaFormat.KEY_BIT_RATE, config.profile.targetBitrateKbps * 1000)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
          }
        encoder = MediaCodec.createByCodecName(encoderName)
        encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        emit(ReceiverEvent.Connected(endpoint))

        val yuvFrame = ByteArray((width * height * 3) / 2)
        val bufferInfo = MediaCodec.BufferInfo()
        val framePeriodMs = (1000L / fps.coerceAtLeast(1)).coerceAtLeast(10L)
        var seq = 0
        var cachedConfig: ByteArray? = null
        val semiPlanar =
          colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar ||
            colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible

        while (currentCoroutineContext().isActive) {
          val t0 = System.nanoTime()
          fillMovingColorBarYuv(yuvFrame, width, height, seq, semiPlanar)

          val inIdx = encoder.dequeueInputBuffer(10_000)
          if (inIdx >= 0) {
            val inBuf: ByteBuffer? = encoder.getInputBuffer(inIdx)
            if (inBuf != null) {
              inBuf.clear()
              val writeSize = minOf(yuvFrame.size, inBuf.capacity())
              inBuf.put(yuvFrame, 0, writeSize)
              val ptsUs = seq * (1_000_000L / fps.coerceAtLeast(1))
              encoder.queueInputBuffer(inIdx, 0, writeSize, ptsUs, 0)
            }
          }

          while (currentCoroutineContext().isActive) {
            val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 5_000)
            if (outIdx < 0) break
            val outBuf: ByteBuffer? = encoder.getOutputBuffer(outIdx)
            if (outBuf != null && bufferInfo.size > 0) {
              val bytes = ByteArray(bufferInfo.size)
              outBuf.position(bufferInfo.offset)
              outBuf.limit(bufferInfo.offset + bufferInfo.size)
              outBuf.get(bytes)

              val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
              val isKey = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0 ||
                AnnexBNalScanner.containsIdr(bytes)

              if (isConfig) {
                cachedConfig = bytes
              }

              val payload =
                if (isKey && cachedConfig != null && !AnnexBNalScanner.containsSpsOrPps(bytes)) {
                  cachedConfig + bytes
                } else {
                  bytes
                }

              emit(
                ReceiverEvent.AccessUnitReceived(
                  H264AccessUnit(
                    data = payload,
                    captureTimestampUs = bufferInfo.presentationTimeUs,
                    receivedTimeNs = System.nanoTime(),
                    isKeyFrame = isKey,
                    isCodecConfig = isConfig,
                    sequence = seq,
                  )
                )
              )
            }
            encoder.releaseOutputBuffer(outIdx, false)
          }

          seq++
          val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
          if (elapsedMs < framePeriodMs) {
            delay(framePeriodMs - elapsedMs)
          }
        }
      } catch (t: Throwable) {
        if (currentCoroutineContext().isActive) {
          emit(ReceiverEvent.Error("Self-test H.264 encoder failed: ${t.message ?: t.javaClass.simpleName}", fatal = true))
        }
      } finally {
        try {
          encoder?.stop()
        } catch (_: Throwable) {
        }
        try {
          encoder?.release()
        } catch (_: Throwable) {
        }
      }
      emit(ReceiverEvent.Disconnected("Self-test stopped"))
    }.flowOn(Dispatchers.Default)

  private fun findAvcEncoderAndColorFormat(): Pair<String, Int>? {
    val preferredFormats =
      intArrayOf(
        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar,
        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar,
        MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
      )
    val infos =
      try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
      } catch (_: Throwable) {
        return null
      }
    for (info in infos) {
      if (!info.isEncoder) continue
      val type =
        info.supportedTypes.firstOrNull {
          it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)
        } ?: continue
      val caps =
        try {
          info.getCapabilitiesForType(type)
        } catch (_: Throwable) {
          continue
        }
      val matchedFormat = preferredFormats.firstOrNull { it in caps.colorFormats }
      if (matchedFormat != null) {
        return info.name to matchedFormat
      }
    }
    return null
  }

  private fun fillMovingColorBarYuv(
    yuv: ByteArray,
    width: Int,
    height: Int,
    frameIndex: Int,
    semiPlanar: Boolean,
  ) {
    val ySize = width * height
    val shift = (frameIndex * 12) % width
    val bandW = (width / 6).coerceAtLeast(1)

    // Smooth dark slate background with a bright cyan/emerald scanning bar for crisp motion check
    for (row in 0 until height) {
      val rowOffset = row * width
      for (col in 0 until width) {
        val shiftedCol = (col + shift) % width
        val barIdx = shiftedCol / bandW
        val luma =
          when {
            row in (height / 2 - 4)..(height / 2 + 4) -> 220
            barIdx == 0 -> 195
            barIdx == 1 -> 125
            else -> 28
          }
        yuv[rowOffset + col] = luma.toByte()
      }
    }

    val uvRows = height / 2
    val uvCols = width / 2
    if (semiPlanar) {
      var idx = ySize
      for (r in 0 until uvRows) {
        for (c in 0 until uvCols) {
          val shiftedCol = ((c * 2) + shift) % width
          val barIdx = shiftedCol / bandW
          val (u, v) = if (barIdx == 0) 170 to 70 else 128 to 128
          if (idx + 1 < yuv.size) {
            yuv[idx++] = u.toByte()
            yuv[idx++] = v.toByte()
          }
        }
      }
    } else {
      val uStart = ySize
      val vStart = ySize + (ySize / 4)
      var idx = 0
      for (r in 0 until uvRows) {
        for (c in 0 until uvCols) {
          val shiftedCol = ((c * 2) + shift) % width
          val barIdx = shiftedCol / bandW
          val (u, v) = if (barIdx == 0) 170 to 70 else 128 to 128
          if (uStart + idx < yuv.size) yuv[uStart + idx] = u.toByte()
          if (vStart + idx < yuv.size) yuv[vStart + idx] = v.toByte()
          idx++
        }
      }
    }
  }
}
