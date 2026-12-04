package com.culinary.feature.inventory

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.culinary.core.designsystem.component.StatusTone
import com.culinary.core.domain.model.BatchLifecycleStatus
import com.culinary.core.domain.model.IssueRole
import com.culinary.core.domain.model.LedgerEntryType
import com.culinary.core.domain.model.PrintStatus
import com.culinary.core.domain.model.StockStatus
import com.culinary.core.domain.model.TemporaryStatus

/** 库存 v9 的统一文案与格式化；页面不各自硬编码中文。 */
object InventoryText {
    fun stockStatus(status: StockStatus): String =
        when (status) {
            StockStatus.NORMAL -> "正常"
            StockStatus.LOW -> "低库存"
            StockStatus.OUT -> "不足"
        }

    fun stockTone(status: StockStatus): StatusTone =
        when (status) {
            StockStatus.NORMAL -> StatusTone.Success
            StockStatus.LOW -> StatusTone.Warning
            StockStatus.OUT -> StatusTone.Danger
        }

    fun batchStatus(status: BatchLifecycleStatus): String =
        when (status) {
            BatchLifecycleStatus.ACTIVE -> "正常"
            BatchLifecycleStatus.FROZEN -> "已冻结"
            BatchLifecycleStatus.RECYCLED -> "回收站"
            BatchLifecycleStatus.DEPLETED -> "已耗尽"
            BatchLifecycleStatus.EXPIRED -> "已过期"
            BatchLifecycleStatus.DISCARDED -> "已报废"
        }

    fun batchTone(status: BatchLifecycleStatus): StatusTone =
        when (status) {
            BatchLifecycleStatus.ACTIVE -> StatusTone.Success
            BatchLifecycleStatus.FROZEN -> StatusTone.Warning
            BatchLifecycleStatus.RECYCLED -> StatusTone.Neutral
            BatchLifecycleStatus.DEPLETED, BatchLifecycleStatus.EXPIRED, BatchLifecycleStatus.DISCARDED ->
                StatusTone.Danger
        }

    fun ledgerType(type: LedgerEntryType): String =
        when (type) {
            LedgerEntryType.PURCHASE_RECEIPT -> "入库"
            LedgerEntryType.PRODUCTION_ISSUE -> "出库"
            LedgerEntryType.RESERVE -> "预留"
            LedgerEntryType.RELEASE -> "释放"
            LedgerEntryType.ADJUSTMENT_IN -> "盘盈"
            LedgerEntryType.ADJUSTMENT_OUT -> "盘亏"
            LedgerEntryType.WASTE -> "损耗"
            LedgerEntryType.TRANSFER_OUT -> "调出"
            LedgerEntryType.TRANSFER_IN -> "调入"
            LedgerEntryType.RETURN -> "退货"
            LedgerEntryType.VOID_RECEIPT -> "冲销"
            LedgerEntryType.FREEZE -> "冻结"
            LedgerEntryType.UNFREEZE -> "解冻"
            LedgerEntryType.LOCATION_TRANSFER -> "库位转移"
        }

    fun issueRole(role: IssueRole): String =
        when (role) {
            IssueRole.INGREDIENT -> "食材"
            IssueRole.SAUCE -> "酱汁现货"
            IssueRole.SAUCE_GAP -> "酱汁补料"
        }

    fun printStatus(status: PrintStatus): String =
        when (status) {
            PrintStatus.PENDING -> "待打印"
            PrintStatus.PRINTED -> "已打印"
            PrintStatus.FAILED -> "打印失败"
        }

    fun temporaryStatus(status: TemporaryStatus): String =
        when (status) {
            TemporaryStatus.NORMAL -> "正常"
            TemporaryStatus.REMIND -> "需处理"
            TemporaryStatus.PENDING -> "待处理"
        }
}

/** 统一格式化库存档案的两级/三级余额；三级显示为整包装 + 零散领用单位。 */
fun formatInventoryStockQuantity(
    amount: Double,
    stockUnitSymbol: String,
    issueUnitSymbol: String? = null,
    issueUnitsPerStockUnit: Double? = null,
): String {
    val factor = issueUnitsPerStockUnit
    if (issueUnitSymbol.isNullOrBlank() || factor == null || !factor.isFinite() || factor <= 0.0) {
        return "${formatAmount(amount)} $stockUnitSymbol"
    }
    if (amount <= 1e-9) return "0$stockUnitSymbol"
    val wholePackages = kotlin.math.floor(amount + 1e-9)
    val rawLoose = (amount - wholePackages).coerceAtLeast(0.0) * factor
    val nearestWhole = kotlin.math.round(rawLoose)
    val loose = if (kotlin.math.abs(rawLoose - nearestWhole) <= 1e-5) nearestWhole else rawLoose
    val packageText = if (wholePackages > 0.0) "${formatAmount(wholePackages)}$stockUnitSymbol" else ""
    val looseText = if (loose > 1e-7) "${formatAmount(loose)}$issueUnitSymbol" else ""
    return when {
        packageText.isNotEmpty() && looseText.isNotEmpty() -> "$packageText＋$looseText"
        packageText.isNotEmpty() -> packageText
        looseText.isNotEmpty() -> looseText
        else -> "0$stockUnitSymbol"
    }
}

/** 通过流水的最小单位快照，将账面余额显示为整包装 + 零散领用单位。 */
fun formatLedgerStockBalance(
    amount: Double,
    entry: com.culinary.core.domain.model.InventoryLedgerEntry,
): String {
    val operation = entry.operationQuantity
    val operationUnit = entry.operationUnitSymbol
    val stockDelta = entry.onHandDelta
    if (operation == null || operationUnit.isNullOrBlank() ||
        kotlin.math.abs(stockDelta) <= 1e-12 || kotlin.math.abs(operation) <= 1e-12
    ) {
        return "${formatAmount(amount)} ${entry.stockUnit.symbol}"
    }
    val factor = kotlin.math.abs(operation / stockDelta)
    if (!factor.isFinite() || factor <= 0.0) return "${formatAmount(amount)} ${entry.stockUnit.symbol}"
    val rawIssueUnits = amount * factor
    val nearestWhole = kotlin.math.round(rawIssueUnits)
    val totalIssueUnits = if (kotlin.math.abs(rawIssueUnits - nearestWhole) <= 1e-5) nearestWhole else rawIssueUnits
    val wholeStockUnits = kotlin.math.floor(totalIssueUnits / factor + 1e-9)
    val remainder = totalIssueUnits - wholeStockUnits * factor
    return when {
        kotlin.math.abs(remainder) <= 1e-6 -> "${formatAmount(wholeStockUnits)} ${entry.stockUnit.symbol}"
        wholeStockUnits <= 0.0 -> "${formatAmount(totalIssueUnits)} $operationUnit"
        else -> "${formatAmount(wholeStockUnits)} ${entry.stockUnit.symbol} + ${formatAmount(remainder)} $operationUnit"
    }
}

/** 流水的操作量/单位优先于库存基准量/单位。 */
fun formatLedgerOperationQuantity(entry: com.culinary.core.domain.model.InventoryLedgerEntry): String {
    val quantity = entry.operationQuantity ?: entry.onHandDelta
    return when {
        quantity > 0.0 -> "+${formatAmount(quantity)}"
        quantity < 0.0 -> formatAmount(quantity)
        else -> "0"
    }
}

fun ledgerOperationUnit(entry: com.culinary.core.domain.model.InventoryLedgerEntry): String =
    entry.operationUnitSymbol?.takeIf { it.isNotBlank() } ?: entry.stockUnit.symbol

/** 换算系数按十进制原值显示，不向用户暴露 Double 的 .0 后缀。 */
internal fun formatInventoryFactor(value: Double): String =
    java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()

/** 数量文本：去掉多余的 0，保留单位。 */
@Composable
fun QuantityInline(
    amount: Double,
    symbol: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = "${formatAmount(amount)} $symbol",
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier,
    )
}
