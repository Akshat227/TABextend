package com.example

import com.example.core.model.ConnectionConfig
import com.example.core.model.TransportMode
import com.example.decoder.AnnexBNalScanner
import com.example.decoder.BoundedFrameQueue
import com.example.decoder.CodecCapabilityInfo
import com.example.decoder.CodecDetector
import com.example.decoder.H264AccessUnit
import com.example.diagnostics.FrameStatsTracker
import com.example.transport.ReconnectBackoff
import com.example.transport.TbxFrameParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TabExtendCoreUnitTest {

  @Test
  fun codecDetector_classifiesMediaTekAsHardware_andGoogleAsSoftware() {
    val mtk = CodecDetector.classifyByName("OMX.MTK.VIDEO.DECODER.AVC")
    assertTrue(mtk.first)
    assertFalse(mtk.second)

    val swGoogle = CodecDetector.classifyByName("OMX.google.h264.decoder")
    assertFalse(swGoogle.first)
    assertTrue(swGoogle.second)

    val swC2 = CodecDetector.classifyByName("c2.android.avc.decoder")
    assertFalse(swC2.first)
    assertTrue(swC2.second)
  }

  @Test
  fun selectBestDecoder_prefersHardwareAndRespectsFallbackFlag() {
    val swOnly =
      CodecCapabilityInfo(
        name = "OMX.google.h264.decoder",
        isHardwareAccelerated = false,
        isSoftwareOnly = true,
        maxWidth = 1920,
        maxHeight = 1080,
        maxFrameRate = 30,
        maxBitrateBps = 10_000_000,
        supports1280x800At30 = true,
        supports1920x1080At60 = false,
        supportedProfiles = listOf("Baseline"),
        supportsLowLatencyFeature = false,
        detectionSource = "test",
      )
    val hw =
      swOnly.copy(
        name = "OMX.MTK.VIDEO.DECODER.AVC",
        isHardwareAccelerated = true,
        isSoftwareOnly = false,
      )

    assertEquals(hw.name, CodecDetector.selectBestDecoder(listOf(swOnly, hw), null, true)?.name)
    assertNull(CodecDetector.selectBestDecoder(listOf(swOnly), null, allowSoftwareFallback = false))
    assertEquals(swOnly.name, CodecDetector.selectBestDecoder(listOf(swOnly), null, allowSoftwareFallback = true)?.name)
  }

  @Test
  fun boundedFrameQueue_preservesSpsPpsAndKeyframesWhenDroppingStaleInterFrames() {
    val queue = BoundedFrameQueue(capacity = 3)
    val sps = H264AccessUnit(byteArrayOf(0, 0, 0, 1, 0x67), 100, 100, isKeyFrame = false, isCodecConfig = true, sequence = 1)
    val idr = H264AccessUnit(byteArrayOf(0, 0, 0, 1, 0x65), 200, 200, isKeyFrame = true, isCodecConfig = false, sequence = 2)
    val p1 = H264AccessUnit(byteArrayOf(0, 0, 0, 1, 0x41), 300, 300, isKeyFrame = false, isCodecConfig = false, sequence = 3)
    val p2 = H264AccessUnit(byteArrayOf(0, 0, 0, 1, 0x41), 400, 400, isKeyFrame = false, isCodecConfig = false, sequence = 4)

    queue.enqueue(sps)
    queue.enqueue(idr)
    queue.enqueue(p1)
    queue.enqueue(p2) // Triggers drop of p1 (non-config, non-IDR)

    assertEquals(3, queue.size())
    assertEquals(1L, queue.droppedCount())
    assertEquals(1, queue.poll(10)?.sequence)
    assertEquals(2, queue.poll(10)?.sequence)
    assertEquals(4, queue.poll(10)?.sequence)
  }

  @Test
  fun tbxFrameParser_parsesSplitChunksAndExtractsFlags() {
    val payload = byteArrayOf(0, 0, 0, 1, 0x65, 0x88.toByte(), 0x84.toByte())
    val pkt = ByteBuffer.allocate(TbxFrameParser.HEADER_SIZE + payload.size).order(ByteOrder.BIG_ENDIAN)
    pkt.put(TbxFrameParser.TBX_MAGIC)
    pkt.putInt(TbxFrameParser.FLAG_KEYFRAME)
    pkt.putInt(42)
    pkt.putLong(123_456_789L)
    pkt.putInt(payload.size)
    pkt.put(payload)

    val bytes = pkt.array()
    val parser = TbxFrameParser()

    assertTrue(parser.feed(bytes.copyOfRange(0, 10)).isEmpty())
    val parsed = parser.feed(bytes.copyOfRange(10, bytes.size))
    assertEquals(1, parsed.size)
    assertEquals(42, parsed[0].sequence)
    assertEquals(123_456_789L, parsed[0].captureTimestampUs)
    assertTrue(parsed[0].isKeyFrame)
    assertTrue(parsed[0].data.contentEquals(payload))
  }

  @Test
  fun annexBNalScanner_extractsSpsPpsAndDetectsIdr() {
    val stream =
      byteArrayOf(
        0, 0, 0, 1, 0x67, 0x42, 0x00, 0x1F,
        0, 0, 0, 1, 0x68, 0xCE.toByte(), 0x3C, 0x80.toByte(),
        0, 0, 1, 0x65, 0x88.toByte(),
      )
    val (sps, pps) = AnnexBNalScanner.extractSpsAndPps(stream)
    assertNotNull(sps)
    assertNotNull(pps)
    assertTrue(AnnexBNalScanner.containsSpsOrPps(stream))
    assertTrue(AnnexBNalScanner.containsIdr(stream))
  }

  @Test
  fun statsTracker_computesPercentilesAndCounts() {
    val tracker = FrameStatsTracker(latencyWindowSize = 10)
    tracker.onDecoderConfigured("OMX.MTK.VIDEO.DECODER.AVC", true, 1280, 800)
    repeat(5) { idx ->
      tracker.onAccessUnitReceived(4096, queueDepth = 1, droppedQueue = 0)
      tracker.onFrameDecoded(((idx + 1) * 2_000_000L), queueDepth = 0, droppedQueue = 0)
    }
    val snap = tracker.snapshot.value
    assertEquals(5L, snap.framesReceived)
    assertEquals(5L, snap.framesDecoded)
    assertTrue(snap.decodeP50Ms >= 5.9f)
    assertTrue(snap.decodeP95Ms >= snap.decodeP50Ms)
  }

  @Test
  fun connectionValidation_andBackoffSchedule() {
    assertNotNull(ConnectionConfig(host = "   ", port = 54120).validate())
    assertNotNull(ConnectionConfig(host = "192.168.1.50", port = 70000).validate())
    assertNull(ConnectionConfig(host = "192.168.1.50", port = 54120).validate())
    assertNull(ConnectionConfig(host = "", port = 0, transportMode = TransportMode.LOCAL_CODEC_SELFTEST).validate())

    assertEquals(500L, ReconnectBackoff.delayForAttempt(1))
    assertEquals(1000L, ReconnectBackoff.delayForAttempt(2))
    assertEquals(2000L, ReconnectBackoff.delayForAttempt(3))
    assertEquals(4000L, ReconnectBackoff.delayForAttempt(4))
    assertEquals(8000L, ReconnectBackoff.delayForAttempt(5))
    assertEquals(8000L, ReconnectBackoff.delayForAttempt(9))
  }
}
