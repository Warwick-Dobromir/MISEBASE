package com.culinary.feature.scan

import android.graphics.Bitmap
import com.culinary.core.domain.barcode.ScanCapture

internal data class ScanCodeBounds(val left: Float, val top: Float, val right: Float, val bottom: Float)
internal data class ScanCodeCandidate(val capture: ScanCapture, val bounds: ScanCodeBounds)
internal data class ScanCodeSelection(val image: Bitmap, val candidates: List<ScanCodeCandidate>)
