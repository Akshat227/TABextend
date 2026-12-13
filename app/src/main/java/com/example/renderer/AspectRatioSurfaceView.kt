package com.example.renderer

import android.content.Context
import android.util.AttributeSet
import android.view.SurfaceView
import android.view.View

/**
 * SurfaceView that preserves the decoded video's aspect ratio inside both
 * landscape and portrait tablet orientations without Bitmap conversion.
 */
class AspectRatioSurfaceView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : SurfaceView(context, attrs) {

  private var videoWidth = 16
  private var videoHeight = 10

  fun setVideoAspectRatio(width: Int, height: Int) {
    if (width <= 0 || height <= 0) return
    if (videoWidth == width && videoHeight == height) return
    videoWidth = width
    videoHeight = height
    requestLayout()
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val specWidth = View.MeasureSpec.getSize(widthMeasureSpec)
    val specHeight = View.MeasureSpec.getSize(heightMeasureSpec)
    if (specWidth <= 0 || specHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
      super.onMeasure(widthMeasureSpec, heightMeasureSpec)
      return
    }

    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()
    val viewRatio = specWidth.toFloat() / specHeight.toFloat()

    val measuredW: Int
    val measuredH: Int
    if (viewRatio > videoRatio) {
      measuredH = specHeight
      measuredW = (specHeight * videoRatio).toInt().coerceAtLeast(1)
    } else {
      measuredW = specWidth
      measuredH = (specWidth / videoRatio).toInt().coerceAtLeast(1)
    }
    setMeasuredDimension(measuredW, measuredH)
  }
}
