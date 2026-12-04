package com.culinary.feature.inventory

import com.culinary.core.domain.model.BatchId
import com.culinary.core.domain.model.InventoryLedgerEntry
import com.culinary.core.domain.model.LedgerEntryId
import com.culinary.core.domain.model.LedgerEntryType
import com.culinary.core.domain.model.LocationId
import com.culinary.core.domain.model.Unit
import com.culinary.core.domain.model.UnitDimension
import com.culinary.core.domain.model.UnitId
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.Instant

class InventoryQuantityFormattingTest {
    private val box = Unit(
        id = UnitId("box"),
        code = "box",
        name = "盒",
        symbol = "盒",
        dimension = UnitDimension.COUNT,
        baseFactor = 1.0,
        isBase = false,
        isApproximate = false,
        displayPrecision = 0,
    )

    @Test
    fun `third tier stock formats whole packages and loose issue units`() {
        assertThat(formatInventoryStockQuantity(2.0, "盒", "粒", 7.0)).isEqualTo("2盒")
        assertThat(formatInventoryStockQuantity(1.428571428571, "盒", "粒", 7.0)).isEqualTo("1盒＋3粒")
        assertThat(formatInventoryStockQuantity(0.428571428571, "盒", "粒", 7.0)).isEqualTo("3粒")
    }

    @Test
    fun `two tier stock retains its stock unit formatting`() {
        assertThat(formatInventoryStockQuantity(1.5, "kg")).isEqualTo("1.5 kg")
    }

    @Test
    fun `issue quantity prefill uses integer issue units without a decimal suffix`() {
        assertThat(formatIssueQuantityPrefill(1.0, "piece", 7.0)).isEqualTo("7")
        assertThat(formatIssueQuantityPrefill(1.428571428571, "piece", 7.0)).isEqualTo("10")
        assertThat(formatIssueQuantityPrefill(1.5, "piece", 7.0)).isEqualTo("10")
        assertThat(formatIssueQuantityPrefill(1.0, null, null)).isEqualTo(formatAmount(1.0))
    }

    @Test
    fun `inventory conversion factor hides redundant decimal zeros`() {
        assertThat(formatAmount(7.0)).isEqualTo("7")
        assertThat(formatAmount(7.25)).isEqualTo("7.25")
    }

    @Test
    fun `ledger prefers saved operation quantity and unit over stock unit`() {
        val entry = InventoryLedgerEntry(
            id = LedgerEntryId("ledger-1"),
            batchId = BatchId("batch-1"),
            productId = null,
            locationId = LocationId("location-1"),
            type = LedgerEntryType.PRODUCTION_ISSUE,
            stockUnit = box,
            onHandDelta = -2.0 / 7.0,
            reservedDelta = 0.0,
            onHandAfter = 1.0,
            reservedAfter = 0.0,
            idempotencyKey = "issue-1",
            occurredAt = Instant.EPOCH,
            referenceType = "inventory_issue",
            referenceId = "issue-1",
            operationQuantity = -2.0,
            operationUnitSymbol = "粒",
        )

        assertThat(formatLedgerOperationQuantity(entry)).isEqualTo("-2")
        assertThat(ledgerOperationUnit(entry)).isEqualTo("粒")
        assertThat(formatLedgerStockBalance(1.428571428571, entry)).isEqualTo("1 盒 + 3 粒")
    }
}
