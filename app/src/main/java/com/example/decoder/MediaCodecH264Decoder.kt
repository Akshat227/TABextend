package com.example.decoder

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.Build
import android.view.Surface
import com.example.diagnostics.FrameStatsTracker
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Hardware-first H.264 MediaCodec decoder rendering directly onto a SurfaceView's Surface.
 * Never converts decoded frames into Bitmaps.
 */
class MediaCodecH264Decoder(
  private val statsTracker: FrameStatsTracker,
  private val onVideoSizeChanged: (width: Int, height: Int) -> Unit,
  private val onError: (String) -> Unit,
) {
  private val queue = BoundedFrameQueue(capacity = 4)
  private val running = AtomicBoolean(false)

  @Volatile private var workerThread: Thread? = null
  @Volatile private var activeSurface: Surface? = null
  @Volatile private var selectedCodec: CodecCapabilityInfo? = null
  @Volatile private var configuredWidth: Int = 1280
  @Volatile private var configuredHeight: Int = 800

  fun start(
    surface: Surface,
    codec: CodecCapabilityInfo,
    initialWidth: Int,
    initialHeight: Int,
  ) {
    stop()
    activeSurface = surface
    selectedCodec = codec
    configuredWidth = initialWidth.coerceAtLeast(16)
    configuredHeight = initialHeight.coerceAtLeast(16)
    running.set(true)

    workerThread =
      thread(
        start = true,
        isDaemon = true,
        name = "TabExtend-H264Decode",
        priority = Thread.MAX_PRIORITY,
      ) {
        runDecodeLoop(surface, codec, configuredWidth, configuredHeight)
      }
  }

  fun submitAccessUnit(unit: H264AccessUnit) {
    if (!running.get()) return
    queue.enqueue(unit)
    statsTracker.onAccessUnitReceived(
      byteCount = unit.data.size,
      queueDepth = queue.size(),
      droppedQueue = queue.droppedCount(),
    )
  }

  fun stop() {
    running.set(false)
    queue.close()
    workerThread?.let { t ->
      try {
        t.join(1500)
      } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
      }
    }
    workerThread = null
    activeSurface = null
  }

  private fun runDecodeLoop(
    surface: Surface,
    codecInfo: CodecCapabilityInfo,
    initialWidth: Int,
    initialHeight: Int,
  ) {
    var codec: MediaCodec? = null
    var cachedSps: ByteArray? = null
    var cachedPps: ByteArray? = null
    var awaitingIdr = true
    var configFed = false
    val bufferInfo = MediaCodec.BufferInfo()
    val pendingDecodeStartNs = HashMap<Long, Long>(8)

    try {
      codec = createAndConfigureCodec(codecInfo, surface, initialWidth, initialHeight)
      statsTracker.onDecoderConfigured(
        name = codecInfo.name,
        isHardware = codecInfo.isHardwareAccelerated,
        width = initialWidth,
        height = initialHeight,
      )

      while (running.get()) {
        val unit = queue.poll(timeoutMs = 15)
        if (unit != null) {
          val (newSps, newPps) = AnnexBNalScanner.extractSpsAndPps(unit.data)
          var spsPpsUpdated = false
          if (newSps != null && !newSps.contentEquals(cachedSps)) {
            cachedSps = newSps
            spsPpsUpdated = true
          }
          if (newPps != null && !newPps.contentEquals(cachedPps)) {
            cachedPps = newPps
            spsPpsUpdated = true
          }

          if (spsPpsUpdated && cachedSps != null && cachedPps != null && !configFed) {
            val csd = ByteArray(cachedSps.size + cachedPps.size)
            System.arraycopy(cachedSps, 0, csd, 0, cachedSps.size)
            System.arraycopy(cachedPps, 0, csd, cachedSps.size, cachedPps.size)
            queueInputBufferBlocking(
              codec = codec,
              data = csd,
              ptsUs = unit.captureTimestampUs,
              flags = MediaCodec.BUFFER_FLAG_CODEC_CONFIG,
            )
            configFed = true
          }

          val isIdr = unit.isKeyFrame || AnnexBNalScanner.containsIdr(unit.data)
          if (awaitingIdr) {
            if (!isIdr) {
              statsTracker.onDecoderDrop(queue.size(), queue.droppedCount())
              drainOutput(codec, bufferInfo, pendingDecodeStartNs)
              continue
            }
            awaitingIdr = false
          }

          if (!unit.isCodecConfig || isIdr) {
            val ptsUs = if (unit.captureTimestampUs > 0L) unit.captureTimestampUs else System.nanoTime() / 1000L
            pendingDecodeStartNs[ptsUs] = System.nanoTime()
            val flags = if (isIdr) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
            queueInputBufferBlocking(
              codec = codec,
              data = unit.data,
              ptsUs = ptsUs,
              flags = flags,
            )
          }
        }

        drainOutput(codec, bufferInfo, pendingDecodeStartNs)
      }
    } catch (t: Throwable) {
      if (running.get()) {
        onError("MediaCodec (${codecInfo.name}) failed: ${t.message ?: t.javaClass.simpleName}")
      }
    } finally {
      try {
        codec?.stop()
      } catch (_: Throwable) {
      }
      try {
        codec?.release()
      } catch (_: Throwable) {
      }
    }
  }

  private fun createAndConfigureCodec(
    codecInfo: CodecCapabilityInfo,
    surface: Surface,
    width: Int,
    height: Int,
  ): MediaCodec {
    val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
      setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, (width * height).coerceAtLeast(256 * 1024))
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && codecInfo.supportsLowLatencyFeature) {
        setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
      }
    }
    val codec = MediaCodec.createByCodecName(codecInfo.name)
    codec.configure(format, surface, null, 0)
    codec.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT)
    codec.start()
    return codec
  }

  private fun queueInputBufferBlocking(
    codec: MediaCodec,
    data: ByteArray,
    ptsUs: Long,
    flags: Int,
  ) {
    var attempts = 0
    while (running.get() && attempts < 20) {
      val inputIndex = codec.dequeueInputBuffer(5_000)
      if (inputIndex >= 0) {
        val inputBuffer: ByteBuffer? = codec.getInputBuffer(inputIndex)
        if (inputBuffer != null) {
          inputBuffer.clear()
          if (data.size <= inputBuffer.capacity()) {
            inputBuffer.put(data)
            codec.queueInputBuffer(inputIndex, 0, data.size, ptsUs, flags)
          } else {
            // Unusually large frame exceeds input buffer capacity; drop safely.
            codec.queueInputBuffer(inputIndex, 0, 0, ptsUs, 0)
            statsTracker.onDecoderDrop(queue.size(), queue.droppedCount())
          }
        }
        return
      }
      attempts++
    }
    statsTracker.onDecoderDrop(queue.size(), queue.droppedCount())
  }

  private fun drainOutput(
    codec: MediaCodec,
    bufferInfo: MediaCodec.BufferInfo,
    pendingDecodeStartNs: MutableMap<Long, Long>,
  ) {
    while (running.get()) {
      val outIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
      when {
        outIndex >= 0 -> {
          val render = bufferInfo.size > 0
          codec.releaseOutputBuffer(outIndex, render)
          if (render) {
            val startNs = pendingDecodeStartNs.remove(bufferInfo.presentationTimeUs)
            val decodeNs = if (startNs != null) (System.nanoTime() - startNs) else 0L
            statsTracker.onFrameDecoded(decodeNs, queue.size(), queue.droppedCount())
          }
          if (pendingDecodeStartNs.size > 32) {
            pendingDecodeStartNs.clear()
          }
        }
        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
          val outFormat = codec.outputFormat
          val (w, h) = extractCroppedDimensions(outFormat)
          if (w > 0 && h > 0) {
            statsTracker.onVideoSizeChanged(w, h)
            onVideoSizeChanged(w, h)
          }
        }
        else -> return
      }
    }
  }

  internal fun extractCroppedDimensions(format: MediaFormat): Pair<Int, Int> {
    val rawW = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
    val rawH = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
    val hasCrop =
      format.containsKey("crop-left") &&
        format.containsKey("crop-right") &&
        format.containsKey("crop-top") &&
        format.containsKey("crop-bottom")
    return if (hasCrop) {
      val cw = format.getInteger("crop-right") - format.getInteger("crop-left") + 1
      val ch = format.getInteger("crop-bottom") - format.getInteger("crop-top") + 1
      cw to ch
    } else {
      rawW to rawH
    }
  }
}
