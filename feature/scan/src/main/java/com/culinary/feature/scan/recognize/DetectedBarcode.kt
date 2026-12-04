package com.culinary.feature.scan.recognize

import com.culinary.core.domain.barcode.ScanCapture

/** One ML Kit result with its bounds normalized to the upright input image. */
internal data class DetectedBarcode(
    val capture: ScanCapture,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val frameWidth: Int,
    val frameHeight: Int,
)
