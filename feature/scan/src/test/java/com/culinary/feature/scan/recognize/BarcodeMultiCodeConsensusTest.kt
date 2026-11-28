package com.culinary.feature.scan.recognize

import com.culinary.core.domain.barcode.ScanCapture
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BarcodeMultiCodeConsensusTest {
    private fun code(value: String, format: String, left: Float = 0.1f) =
        DetectedBarcode(
            capture = ScanCapture(value, format),
            left = left,
            top = 0.2f,
            right = left + 0.2f,
            bottom = 0.4f,
            frameWidth = 1000,
            frameHeight = 1000,
        )

    @Test
    fun `waits for observation window before choosing a lone QR code`() {
        val consensus = BarcodeMultiCodeConsensus()
        val qr = code("trace-value", "QR")

        assertThat(consensus.offer(listOf(qr), 100L)).isNull()
        assertThat(consensus.offer(listOf(qr), 300L)).isNull()
        val result = consensus.offer(listOf(qr), 700L)

        assertThat(result).isInstanceOf(BarcodeMultiCodeDecision.Single::class.java)
        assertThat((result as BarcodeMultiCodeDecision.Single).candidate.capture.format).isEqualTo("QR")
    }

    @Test
    fun `linear barcode wins when QR appears earlier in the observation window`() {
        val consensus = BarcodeMultiCodeConsensus()
        val qr = code("trace-url", "QR")
        val ean = code("6901234567892", "EAN13", left = 0.55f)

        consensus.offer(listOf(qr), 100L)
        consensus.offer(listOf(qr, ean), 300L)
        val result = consensus.offer(listOf(qr, ean), 700L)

        assertThat(result).isInstanceOf(BarcodeMultiCodeDecision.Single::class.java)
        assertThat((result as BarcodeMultiCodeDecision.Single).candidate.capture.format).isEqualTo("EAN13")
    }

    @Test
    fun `multiple linear codes are returned for selection and QR is excluded`() {
        val consensus = BarcodeMultiCodeConsensus()
        val qr = code("trace-url", "QR")
        val eanA = code("6901234567892", "EAN13", left = 0.1f)
        val eanB = code("6901234567885", "EAN13", left = 0.55f)

        repeat(2) { consensus.offer(listOf(qr, eanA, eanB), 100L + it * 200L) }
        val result = consensus.offer(listOf(qr, eanA, eanB), 700L)

        assertThat(result).isInstanceOf(BarcodeMultiCodeDecision.Multiple::class.java)
        assertThat((result as BarcodeMultiCodeDecision.Multiple).candidates.map { it.capture.rawValue })
            .containsExactly("6901234567892", "6901234567885")
    }

    @Test
    fun `multiple QR codes without linear codes are returned for selection`() {
        val consensus = BarcodeMultiCodeConsensus()
        val qrA = code("https://a.example", "QR")
        val qrB = code("https://b.example", "QR", left = 0.55f)

        repeat(2) { consensus.offer(listOf(qrA, qrB), 100L + it * 200L) }
        val result = consensus.offer(listOf(qrA, qrB), 700L)

        assertThat(result).isInstanceOf(BarcodeMultiCodeDecision.Multiple::class.java)
        assertThat((result as BarcodeMultiCodeDecision.Multiple).candidates.map { it.capture.rawValue })
            .containsExactly("https://a.example", "https://b.example")
    }

    @Test
    fun `invalid linear checksum does not block a valid QR code`() {
        val consensus = BarcodeMultiCodeConsensus()
        val invalidEan = code("6901234567893", "EAN13")
        val qr = code("trace-value", "QR", left = 0.55f)

        repeat(2) { consensus.offer(listOf(invalidEan, qr), 100L + it * 200L) }
        val result = consensus.offer(listOf(invalidEan, qr), 700L)

        assertThat(result).isInstanceOf(BarcodeMultiCodeDecision.Single::class.java)
        assertThat((result as BarcodeMultiCodeDecision.Single).candidate.capture.format).isEqualTo("QR")
    }
}
