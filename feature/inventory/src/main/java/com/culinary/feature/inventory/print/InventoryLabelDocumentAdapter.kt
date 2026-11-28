package com.culinary.feature.inventory.print

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.util.Log
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.oned.Code128Writer
import kotlin.math.ceil
import kotlin.math.min

enum class InventoryLabelKind {
    MANAGEMENT,
    BARCODE,
}

data class InventoryLabelPlan(
    val kind: InventoryLabelKind,
    val productName: String,
    val englishName: String? = null,
    val brand: String? = null,
    val specification: String? = null,
    val supplierBatchCode: String? = null,
    val productionDate: String? = null,
    val expiryDate: String? = null,
    val receivedAt: String,
    val batchCode: String,
) {
    val widthMm: Int get() = if (kind == InventoryLabelKind.MANAGEMENT) 70 else 50
    val heightMm: Int get() = if (kind == InventoryLabelKind.MANAGEMENT) 50 else 30

    init {
        require(batchCode.length == 8) { "批次编码必须为 8 位。" }
    }
}

/** 独立实体标签 PDF；不复用小票排版，避免影响入库/出库单。 */
class InventoryLabelDocumentAdapter(
    context: Context,
    private val plan: InventoryLabelPlan,
    jobName: String,
) : PrintDocumentAdapter() {
    private val tag = "${context.packageName}.print"
    private val displayName = jobName.trim().ifEmpty { "MISEBASE 批次标签" }
    private val regular = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        typeface = Typeface.DEFAULT
    }
    private val bold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        typeface = Typeface.DEFAULT_BOLD
    }

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal?,
        callback: PrintDocumentAdapter.LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        try {
            val info = PrintDocumentInfo.Builder(displayName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(1)
                .build()
            callback.onLayoutFinished(info, attributesFor(plan).mediaSize != oldAttributes?.mediaSize)
        } catch (error: RuntimeException) {
            Log.w(tag, "[$displayName] 标签排版失败", error)
            callback.onLayoutFailed(error.message ?: "标签排版失败")
        }
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: PrintDocumentAdapter.WriteResultCallback,
    ) {
        var document: PdfDocument? = null
        try {
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            val pdf = PdfDocument()
            document = pdf
            val page = pdf.startPage(
                PdfDocument.PageInfo.Builder(pageWidthPoints(), pageHeightPoints(), 1).create(),
            )
            try {
                drawLabel(page.canvas)
            } finally {
                pdf.finishPage(page)
            }
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output ->
                pdf.writeTo(output)
                output.flush()
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (error: Exception) {
            Log.w(tag, "[$displayName] 标签 PDF 生成失败", error)
            callback.onWriteFailed(error.message ?: "标签生成失败")
        } finally {
            document?.close()
        }
    }

    private fun drawLabel(canvas: Canvas) {
        val width = pageWidthPoints()
        val height = pageHeightPoints()
        val margin = 6f
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        if (plan.kind == InventoryLabelKind.MANAGEMENT) {
            drawManagementLabel(canvas, width.toFloat(), height.toFloat(), margin)
        } else {
            drawBarcodeLabel(canvas, width.toFloat(), height.toFloat(), margin)
        }
        canvas.restore()
    }

    private fun drawManagementLabel(canvas: Canvas, width: Float, height: Float, margin: Float) {
        drawText(canvas, "MISEBASE", margin, 14f, 9f, bold)
        drawTextRight(canvas, "BATCH INVENTORY RECORD", width - margin, 13.5f, 4.6f, regular)
        drawText(canvas, plan.productName, margin, 29f, 11f, bold)
        val identity = listOfNotNull(
            plan.brand?.takeIf(String::isNotBlank),
            plan.englishName?.takeIf(String::isNotBlank),
            plan.specification?.takeIf(String::isNotBlank),
        ).joinToString("  ")
        drawText(canvas, identity, margin, 39f, 5.4f, regular)
        line(canvas, margin, 44f, width - margin, 44f)

        val hasDate = plan.productionDate != null || plan.expiryDate != null
        plan.productionDate?.let { drawText(canvas, "生产 MFG  $it", margin, 55f, 6.2f, regular) }
        plan.expiryDate?.let { drawText(canvas, "到期 EXP  $it", width * 0.52f, 55f, 6.2f, regular) }
        var metadataBaseline = if (hasDate) 66f else 57f
        drawText(canvas, "入库 RECEIVED  ${plan.receivedAt}", margin, metadataBaseline, 6.2f, regular)
        plan.supplierBatchCode?.takeIf { it.isNotBlank() }?.let { supplierCode ->
            metadataBaseline += 9f
            drawText(canvas, "供应商批号 LOT  $supplierCode", margin, metadataBaseline, 5.8f, regular)
        }

        val codeBaseline = metadataBaseline + 14f
        val barcodeTop = codeBaseline + 5f
        val barcodeHeight = min(24f, height - 20f - barcodeTop)
        drawText(canvas, "批次编码 / BATCH ID", margin, codeBaseline, 5.2f, regular)
        drawTextRight(canvas, plan.batchCode, width - margin, codeBaseline, 10f, bold)
        drawBarcode(canvas, margin + 4f, barcodeTop, width - margin * 2f - 8f, barcodeHeight)
        drawText(canvas, "入库人签字", margin, height - 10f, 5.8f, regular)
        line(canvas, margin + 31f, height - 7f, width - margin, height - 7f)
    }

    private fun drawBarcodeLabel(canvas: Canvas, width: Float, height: Float, margin: Float) {
        drawText(canvas, "MISEBASE", margin, 15f, 9f, bold)
        drawTextRight(canvas, "BATCH ID", width - margin, 14.5f, 5f, regular)
        line(canvas, margin, 20f, width - margin, 20f)
        drawTextCentered(canvas, plan.batchCode, width / 2f, 36f, 11f, bold)
        drawBarcode(canvas, margin, 43f, width - margin * 2f, min(27f, height - 49f))
    }

    private fun drawBarcode(canvas: Canvas, left: Float, top: Float, width: Float, height: Float) {
        val matrix = Code128Writer().encode(
            plan.batchCode,
            BarcodeFormat.CODE_128,
            1,
            1,
            mapOf(EncodeHintType.MARGIN to 10),
        )
        val moduleWidth = width / matrix.width.toFloat()
        val barcodePaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = false
        }
        for (x in 0 until matrix.width) {
            if (matrix.get(x, 0)) {
                canvas.drawRect(
                    left + x * moduleWidth,
                    top,
                    left + (x + 1) * moduleWidth,
                    top + height,
                    barcodePaint,
                )
            }
        }
    }

    private fun drawText(canvas: Canvas, value: String, x: Float, baseline: Float, size: Float, paint: Paint) {
        if (value.isBlank()) return
        paint.textSize = size
        var fitted = size
        while (paint.measureText(value) > pageWidthPoints() - x - 6f && fitted > 4.2f) {
            fitted -= 0.3f
            paint.textSize = fitted
        }
        canvas.drawText(value, x, baseline, paint)
    }

    private fun drawTextRight(canvas: Canvas, value: String, right: Float, baseline: Float, size: Float, paint: Paint) {
        paint.textSize = size
        canvas.drawText(value, right - paint.measureText(value), baseline, paint)
    }

    private fun drawTextCentered(
        canvas: Canvas,
        value: String,
        center: Float,
        baseline: Float,
        size: Float,
        paint: Paint,
    ) {
        paint.textSize = size
        canvas.drawText(value, center - paint.measureText(value) / 2f, baseline, paint)
    }

    private fun line(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        canvas.drawLine(x1, y1, x2, y2, regular.apply { strokeWidth = 0.45f })
    }

    private fun pageWidthPoints(): Int = ceil(plan.widthMm * POINTS_PER_MM).toInt()
    private fun pageHeightPoints(): Int = ceil(plan.heightMm * POINTS_PER_MM).toInt()

    companion object {
        private const val POINTS_PER_MM = 72f / 25.4f
        private const val MILS_PER_MM = 1000.0 / 25.4

        fun attributesFor(plan: InventoryLabelPlan): PrintAttributes {
            val media = PrintAttributes.MediaSize(
                "misebase_label_${plan.widthMm}x${plan.heightMm}",
                "MISEBASE ${plan.widthMm}×${plan.heightMm}mm",
                (plan.widthMm * MILS_PER_MM).toInt(),
                (plan.heightMm * MILS_PER_MM).toInt(),
            )
            return PrintAttributes.Builder()
                .setMediaSize(media)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
                .build()
        }
    }
}
