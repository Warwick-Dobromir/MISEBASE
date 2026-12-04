package com.culinary.feature.scan.recognize

internal sealed interface BarcodeMultiCodeDecision {
    data class Single(val candidate: DetectedBarcode) : BarcodeMultiCodeDecision
    data class Multiple(val candidates: List<DetectedBarcode>) : BarcodeMultiCodeDecision
}

/** Collect all codes briefly, prefer linear retail codes, and surface ambiguity for tap selection. */
internal class BarcodeMultiCodeConsensus(
    private val observationWindowMillis: Long = DEFAULT_OBSERVATION_WINDOW_MILLIS,
    private val minimumFrameMatches: Int = DEFAULT_MINIMUM_FRAME_MATCHES,
) {
    private data class CandidateCount(var count: Int, var latest: DetectedBarcode)
    private val candidates = linkedMapOf<String, CandidateCount>()
    private var startedAt: Long? = null
    private var confirmed = false

    init {
        require(observationWindowMillis > 0)
        require(minimumFrameMatches > 0)
    }

    @Synchronized
    fun offer(frame: List<DetectedBarcode>, nowMillis: Long): BarcodeMultiCodeDecision? {
        if (confirmed) return null
        val validFrame = frame.filter { BarcodeChecksumValidator.isValid(it.capture) }
        if (validFrame.isNotEmpty() && startedAt == null) startedAt = nowMillis
        validFrame
            .distinctBy { "${it.capture.format.orEmpty()}:${it.capture.normalizedValue}" }
            .forEach { detected ->
            val key = "${detected.capture.format.orEmpty()}:${detected.capture.normalizedValue}"
            val previous = candidates[key]
            if (previous == null) candidates[key] = CandidateCount(1, detected)
            else {
                previous.count += 1
                previous.latest = detected
            }
        }
        if (nowMillis - (startedAt ?: nowMillis) < observationWindowMillis) return null
        val stable = candidates.values.filter { it.count >= minimumFrameMatches }.map { it.latest }
        val linear = stable.filter { it.capture.format in LINEAR_FORMATS }
        val preferred = if (linear.isNotEmpty()) linear else stable
        if (preferred.isEmpty()) {
            reset()
            return null
        }
        confirmed = true
        return if (preferred.size == 1) BarcodeMultiCodeDecision.Single(preferred.single())
        else BarcodeMultiCodeDecision.Multiple(preferred)
    }

    @Synchronized
    fun reset() {
        candidates.clear()
        startedAt = null
        confirmed = false
    }

    private companion object {
        const val DEFAULT_OBSERVATION_WINDOW_MILLIS = 550L
        const val DEFAULT_MINIMUM_FRAME_MATCHES = 2
        val LINEAR_FORMATS = setOf("EAN13", "EAN8", "UPC_A", "UPC_E", "CODE128", "CODE39", "CODE93", "CODABAR", "ITF")
    }
}
