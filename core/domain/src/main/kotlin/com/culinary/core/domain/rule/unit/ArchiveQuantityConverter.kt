package com.culinary.core.domain.rule.unit

import com.culinary.core.common.CulinaryError
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.ArchiveProductLink
import com.culinary.core.domain.model.IngredientId
import com.culinary.core.domain.model.Quantity
import com.culinary.core.domain.model.Unit
import com.culinary.core.domain.model.UnitId
import com.culinary.core.domain.repository.UnitRepository
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Converts an archive operation's entered quantity into the archive stock unit.
 *
 * Archive-level conversion text supports one or more explicit equations. The equations
 * are treated as an undirected graph, so reversed input and chained package relations
 * resolve to the same canonical quantity without requiring a database migration.
 */
class ArchiveQuantityConverter(
    private val unitRepository: UnitRepository,
    private val unitConverter: UnitConverter = UnitConverter(),
) {
    suspend fun convert(
        quantity: Quantity,
        target: Unit,
        links: List<ArchiveProductLink>,
        sourceProductId: String? = null,
        archiveUnitConversion: String? = null,
    ): Outcome<Quantity> {
        val explicitLink =
            sourceProductId?.let { id -> links.firstOrNull { it.product.id.value == id } }
        if (sourceProductId != null && explicitLink == null) {
            return Outcome.failure(
                CulinaryError.Validation(
                    field = "sourceProductId",
                    rule = "所选采购商品未关联当前库存档案，不能使用其包装换算关系",
                ),
            )
        }
        if (quantity.unit.id == target.id) {
            return unitConverter.convert(quantity, target)
        }

        val packageCandidates =
            if (explicitLink != null) {
                listOf(explicitLink).filter { it.product.stockUnit.id == quantity.unit.id }
            } else {
                links.filter { it.product.stockUnit.id == quantity.unit.id }
            }
        val selectedPackage =
            when {
                packageCandidates.size == 1 -> packageCandidates.single()
                packageCandidates.size > 1 -> {
                    val defaults = packageCandidates.filter { it.isDefault }
                    if (defaults.size == 1) defaults.single()
                    else {
                        return Outcome.failure(
                            CulinaryError.Validation(
                                field = "sourceProductId",
                                rule = "当前包装单位关联了多个采购商品，请明确选择本次使用的商品",
                            ),
                        )
                    }
                }
                else -> null
            }

        if (selectedPackage != null) {
            val convertedAmount = decimal(quantity.amount).multiply(decimal(selectedPackage.conversionRatio)).toDouble()
            if (!convertedAmount.isFinite() || convertedAmount <= 0.0) {
                return Outcome.failure(
                    CulinaryError.Validation(
                        field = "conversionRatio",
                        rule = "采购包装换算结果无效，请检查商品与库存档案的换算比",
                    ),
                )
            }
            return Outcome.success(Quantity(convertedAmount, target))
        }

        // Archive-level explicit equations take precedence for manual inventory operations.
        if (sourceProductId == null) {
            val resolution = resolveArchiveConversion(archiveUnitConversion, quantity.unit, target)
            if (resolution.conflict) {
                return Outcome.failure(
                    CulinaryError.Validation(
                        field = "unitConversion",
                        rule = "单位换算链存在冲突，请检查重复或互相矛盾的关系",
                    ),
                )
            }
            resolution.factor?.let { factor ->
                val convertedAmount = decimal(quantity.amount).multiply(decimal(factor)).toDouble()
                if (!convertedAmount.isFinite() || convertedAmount <= 0.0) {
                    return Outcome.failure(
                        CulinaryError.Validation(field = "unitConversion", rule = "档案单位换算结果无效"),
                    )
                }
                return Outcome.Success(Quantity(convertedAmount, target))
            }
        }

        // A linked product also defines its package content (for example 1 box = 10 eggs).
        val contentCandidates =
            (if (explicitLink != null) listOf(explicitLink) else links)
                .filter { it.product.contentUnit.id == quantity.unit.id }
                .filter { link ->
                    val contentPerArchiveUnit =
                        link.product.contentQty * link.product.stockToContentFactor / link.conversionRatio
                    contentPerArchiveUnit.isFinite() && contentPerArchiveUnit > 0.0
                }
        val selectedContent =
            when {
                contentCandidates.size == 1 -> contentCandidates.single()
                contentCandidates.size > 1 -> {
                    val defaults = contentCandidates.filter { it.isDefault }
                    if (defaults.size == 1) defaults.single()
                    else return Outcome.failure(
                        CulinaryError.Validation(
                            field = "sourceProductId",
                            rule = "当前内容单位关联了多个采购商品，请明确选择本次使用的商品",
                        ),
                    )
                }
                else -> null
            }
        if (selectedContent != null) {
            val contentPerArchiveUnit =
                selectedContent.product.contentQty *
                    selectedContent.product.stockToContentFactor /
                    selectedContent.conversionRatio
            val convertedAmount =
                decimal(quantity.amount).divide(decimal(contentPerArchiveUnit), 12, RoundingMode.HALF_UP).stripTrailingZeros().toDouble()
            if (!convertedAmount.isFinite() || convertedAmount <= 0.0) {
                return Outcome.failure(
                    CulinaryError.Validation(
                        field = "unitConversion",
                        rule = "商品包装内容换算结果无效，请检查包装数量和关联换算比",
                    ),
                )
            }
            return Outcome.success(Quantity(convertedAmount, target))
        }

        val ingredientId: IngredientId? =
            explicitLink?.product?.ingredientId
                ?: links.map { it.product.ingredientId }.distinct().singleOrNull()
        val conversions = ingredientId?.let { unitRepository.conversionsFor(it) }.orEmpty()
        return unitConverter.convert(quantity, target, conversions, ingredientId)
    }

    private data class ConversionResolution(
        val factor: Double? = null,
        val conflict: Boolean = false,
    )

    /**
     * Returns the number of target units represented by one source unit.
     * Each row may be entered in either direction, e.g. "12 瓶 = 1 盒".
     */
    private suspend fun resolveArchiveConversion(
        expression: String?,
        source: Unit,
        target: Unit,
    ): ConversionResolution {
        val units = unitRepository.all()
        val adjacency = mutableMapOf<UnitId, MutableList<Pair<UnitId, Double>>>()
        val pattern = Regex("""^\s*([0-9]+(?:\.[0-9]+)?)\s*(.+?)\s*=\s*([0-9]+(?:\.[0-9]+)?)\s*(.+?)\s*$""")

        fun resolve(label: String): Unit? =
            units.filter {
                label.trim().equals(it.symbol, ignoreCase = true) ||
                    label.trim().equals(it.name, ignoreCase = true) ||
                    label.trim().equals(it.code, ignoreCase = true)
            }.singleOrNull()

        var invalidRow = false
        expression.orEmpty().lineSequence().forEach { raw ->
            if (raw.isBlank()) return@forEach
            val match = pattern.matchEntire(raw.trim())
            if (match == null) {
                invalidRow = true
                return@forEach
            }
            val leftAmount = match.groupValues[1].toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
            val rightAmount = match.groupValues[3].toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO }
            val leftUnit = resolve(match.groupValues[2])
            val rightUnit = resolve(match.groupValues[4])
            if (leftAmount == null || rightAmount == null || leftUnit == null || rightUnit == null ||
                leftUnit.id == rightUnit.id
            ) {
                invalidRow = true
                return@forEach
            }
            val rightPerLeft = rightAmount.divide(leftAmount, 18, RoundingMode.HALF_UP).toDouble()
            if (!rightPerLeft.isFinite() || rightPerLeft <= 0.0) {
                invalidRow = true
                return@forEach
            }
            adjacency.getOrPut(leftUnit.id) { mutableListOf() }.add(rightUnit.id to rightPerLeft)
            adjacency.getOrPut(rightUnit.id) { mutableListOf() }.add(leftUnit.id to (1.0 / rightPerLeft))
        }

        if (invalidRow) return ConversionResolution(conflict = true)
        if (adjacency.isEmpty()) return ConversionResolution()
        val factors = mutableMapOf(source.id to 1.0)
        val queue = ArrayDeque<UnitId>()
        queue.add(source.id)
        var conflict = false
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            val currentFactor = factors.getValue(current)
            adjacency[current].orEmpty().forEach { (next, edgeFactor) ->
                val candidate = currentFactor * edgeFactor
                if (!candidate.isFinite() || candidate <= 0.0) {
                    conflict = true
                    return@forEach
                }
                val existing = factors[next]
                if (existing == null) {
                    factors[next] = candidate
                    queue.add(next)
                } else {
                    val tolerance = maxOf(1e-9, maxOf(abs(existing), abs(candidate)) * 1e-8)
                    if (abs(existing - candidate) > tolerance) conflict = true
                }
            }
        }
        if (conflict) return ConversionResolution(conflict = true)
        return ConversionResolution(factor = factors[target.id])
    }

    private fun decimal(value: Double): BigDecimal = BigDecimal.valueOf(value)
}
