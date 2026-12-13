package com.example.decoder

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build

data class CodecCapabilityInfo(
  val name: String,
  val isHardwareAccelerated: Boolean,
  val isSoftwareOnly: Boolean,
  val maxWidth: Int,
  val maxHeight: Int,
  val maxFrameRate: Int,
  val maxBitrateBps: Int,
  val supports1280x800At30: Boolean,
  val supports1920x1080At60: Boolean,
  val supportedProfiles: List<String>,
  val supportsLowLatencyFeature: Boolean,
  val detectionSource: String,
)

/**
 * Probes available H.264/AVC decoders using MediaCodecList with explicit
 * Android 7.0 (API 24) compatibility guards.
 */
object CodecDetector {

  private val softwarePrefixes =
    listOf("omx.google.", "c2.android.", "omx.ffmpeg.", "omx.sec.avc.sw.")

  private val hardwarePrefixes =
    listOf(
      "omx.mtk.",
      "omx.qcom.",
      "omx.exynos.",
      "omx.img.",
      "omx.nvidia.",
      "omx.rk.",
      "omx.amlogic.",
      "omx.hisi.",
      "omx.intel.",
      "c2.mtk.",
      "c2.qti.",
      "c2.exynos.",
    )

  fun detectH264Decoders(): List<CodecCapabilityInfo> {
    val codecInfos =
      try {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
      } catch (_: Throwable) {
        return emptyList()
      }

    val results = mutableListOf<CodecCapabilityInfo>()
    for (info in codecInfos) {
      if (info.isEncoder) continue
      val avcType =
        info.supportedTypes.firstOrNull {
          it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true)
        } ?: continue

      val caps =
        try {
          info.getCapabilitiesForType(avcType)
        } catch (_: Throwable) {
          continue
        }

      val videoCaps = caps.videoCapabilities ?: continue
      val (isHw, isSw, source) = classifyCodec(info)

      val maxW = videoCaps.supportedWidths?.upper ?: 0
      val maxH = videoCaps.supportedHeights?.upper ?: 0
      val maxFps = videoCaps.supportedFrameRates?.upper ?: 30
      val maxBitrate = videoCaps.bitrateRange?.upper ?: 0

      val supports1280x800 =
        try {
          videoCaps.areSizeAndRateSupported(1280, 800, 30.0)
        } catch (_: Throwable) {
          maxW >= 1280 && maxH >= 800 && maxFps >= 30
        }

      val supports1080p60 =
        try {
          videoCaps.areSizeAndRateSupported(1920, 1080, 60.0)
        } catch (_: Throwable) {
          maxW >= 1920 && maxH >= 1080 && maxFps >= 60
        }

      val profiles =
        caps.profileLevels
          .orEmpty()
          .mapNotNull { profileLabel(it.profile) }
          .distinct()

      val lowLatencyFeature =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          try {
            caps.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)
          } catch (_: Throwable) {
            false
          }
        } else {
          false
        }

      results +=
        CodecCapabilityInfo(
          name = info.name,
          isHardwareAccelerated = isHw,
          isSoftwareOnly = isSw,
          maxWidth = maxW,
          maxHeight = maxH,
          maxFrameRate = maxFps,
          maxBitrateBps = maxBitrate,
          supports1280x800At30 = supports1280x800,
          supports1920x1080At60 = supports1080p60,
          supportedProfiles = profiles,
          supportsLowLatencyFeature = lowLatencyFeature,
          detectionSource = source,
        )
    }

    return results.sortedWith(
      compareByDescending<CodecCapabilityInfo> { it.isHardwareAccelerated }
        .thenByDescending { it.supports1280x800At30 }
        .thenBy { it.isSoftwareOnly }
        .thenByDescending { it.maxWidth * it.maxHeight }
        .thenBy { it.name }
    )
  }

  fun selectBestDecoder(
    decoders: List<CodecCapabilityInfo>,
    preferredName: String?,
    allowSoftwareFallback: Boolean,
  ): CodecCapabilityInfo? {
    if (!preferredName.isNullOrBlank()) {
      val preferred = decoders.firstOrNull { it.name == preferredName }
      if (preferred != null && (allowSoftwareFallback || !preferred.isSoftwareOnly)) {
        return preferred
      }
    }
    val hwCandidate = decoders.firstOrNull { it.isHardwareAccelerated }
    if (hwCandidate != null) return hwCandidate
    return if (allowSoftwareFallback) decoders.firstOrNull() else null
  }

  internal fun classifyByName(codecName: String): Triple<Boolean, Boolean, String> {
    val lower = codecName.lowercase()
    if (softwarePrefixes.any { lower.startsWith(it) }) {
      return Triple(false, true, "name-heuristic-sw")
    }
    if (hardwarePrefixes.any { lower.startsWith(it) }) {
      return Triple(true, false, "name-heuristic-hw")
    }
    // Unknown vendor OMX/C2 decoder on API 24-28: assume hardware unless marked .sw.
    val looksSw = lower.contains(".sw.") || lower.contains("software")
    return Triple(!looksSw, looksSw, "name-heuristic-vendor")
  }

  private fun classifyCodec(info: MediaCodecInfo): Triple<Boolean, Boolean, String> {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      return Triple(
        info.isHardwareAccelerated,
        info.isSoftwareOnly,
        "api29-native",
      )
    }
    return classifyByName(info.name)
  }

  private fun profileLabel(profile: Int): String? =
    when (profile) {
      MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline -> "Baseline"
      MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedBaseline -> "Constrained Baseline"
      MediaCodecInfo.CodecProfileLevel.AVCProfileMain -> "Main"
      MediaCodecInfo.CodecProfileLevel.AVCProfileExtended -> "Extended"
      MediaCodecInfo.CodecProfileLevel.AVCProfileHigh -> "High"
      MediaCodecInfo.CodecProfileLevel.AVCProfileConstrainedHigh -> "Constrained High"
      else -> null
    }
}
