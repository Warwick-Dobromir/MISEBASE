package com.culinary.core.domain.rule.unit

import com.culinary.core.common.CulinaryError
import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.ArchiveProductLink
import com.culinary.core.domain.model.IngredientId
import com.culinary.core.domain.model.Quantity
import com.culinary.core.domain.model.Unit
import com.culinary.core.domain.repository.UnitRepository

/**
 * Converts an archive operation's entered quantity into the archive stock unit.
 *
 * A linked purchase SKU's stock unit is a package unit (for example, box); its
 * archive link ratio is the number of archive stock units contained in one package.
 * Ingredient-level conversions remain the fallback for recipe-style units (for
 * example, egg / piece). A package ratio is never borrowed from an unrelated SKU.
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
            val convertedAmount = quantity.amount * selectedPackage.conversionRatio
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

        // A linked product also defines its package content (for example 1 box = 10 eggs).
        // This is the structured counterpart of the archive's human-readable unit-conversion field.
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
            val convertedAmount = quantity.amount / contentPerArchiveUnit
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

        // Also honor the archive editor's explicit "1 package = N content units" value.
        // Unit names/symbols are resolved against the unit catalog; free text is never guessed.
        val archive = links.firstOrNull()?.let { it } // Keep the lookup scoped to linked products.
        val ingredientId: IngredientId? =
            explicitLink?.product?.ingredientId
                ?: links.map { it.product.ingredientId }.distinct().singleOrNull()
        val conversions = ingredientId?.let { unitRepository.conversionsFor(it) }.orEmpty()
        return unitConverter.convert(quantity, target, conversions, ingredientId)
    }
}
