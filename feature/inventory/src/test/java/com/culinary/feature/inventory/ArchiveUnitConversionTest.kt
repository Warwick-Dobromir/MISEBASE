package com.culinary.feature.inventory

import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.IngredientId
import com.culinary.core.domain.model.IngredientUnitConversion
import com.culinary.core.domain.model.Quantity
import com.culinary.core.domain.model.Unit
import com.culinary.core.domain.model.UnitDimension
import com.culinary.core.domain.model.UnitId
import com.culinary.core.domain.repository.UnitRepository
import com.culinary.core.domain.rule.unit.ArchiveQuantityConverter
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ArchiveUnitConversionTest {

    @Test
    fun `default shelf life converts to days using fixed unit factors`() {
        assertThat(defaultShelfLifeDays("14", "DAY")).isEqualTo("14")
        assertThat(defaultShelfLifeDays("9", "MONTH")).isEqualTo("270")
        assertThat(defaultShelfLifeDays("2", "YEAR")).isEqualTo("730")
    }

    @Test
    fun `default shelf life conversion rejects blank invalid and overflowing values`() {
        assertThat(defaultShelfLifeDays("", "MONTH")).isEmpty()
        assertThat(defaultShelfLifeDays("0", "DAY")).isEmpty()
        assertThat(defaultShelfLifeDays("not-a-number", "YEAR")).isEmpty()
        assertThat(defaultShelfLifeDays("2147483647", "YEAR")).isEmpty()
    }

    @Test
    fun `package unit is inferred from product specification`() {
        val box = Unit(UnitId("box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val gram = Unit(UnitId("g"), "g", "克", "g", UnitDimension.MASS, 1.0, true, false, 0)

        assertThat(inferArchivePackageUnitId("500g/盒", listOf(box, gram))).isEqualTo("box")
        assertThat(inferArchivePackageUnitId("2×500g/盒", listOf(box, gram))).isEqualTo("box")
        assertThat(inferArchivePackageUnitId("500 g / 盒", listOf(box, gram))).isEqualTo("box")
    }

    @Test
    fun `package inference only accepts count dimension units`() {
        val volumeUnitNamedBox = Unit(
            UnitId("box-volume"), "box_volume", "盒", "盒",
            UnitDimension.VOLUME, 1.0, true, false, 0,
        )
        val gram = Unit(UnitId("g"), "g", "克", "g", UnitDimension.MASS, 1.0, true, false, 0)

        assertThat(inferArchivePackageUnitId("500g/盒", listOf(volumeUnitNamedBox, gram))).isNull()
    }

    @Test
    fun `unknown or ambiguous package unit is not inferred`() {
        val box = Unit(UnitId("box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val duplicateBox = Unit(UnitId("box-alt"), "box_alt", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)

        assertThat(inferArchivePackageUnitId("500g/袋", listOf(box))).isNull()
        assertThat(inferArchivePackageUnitId("500g/盒", listOf(box, duplicateBox))).isNull()
    }


    @Test
    fun `third tier issue unit inference remains separate from purchase conversion`() {
        val box = Unit(UnitId("box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val pill = Unit(UnitId("pill"), "pill", "粒", "粒", UnitDimension.COUNT, 1.0, true, false, 0)
        val bottle = Unit(UnitId("bottle"), "bottle", "瓶", "瓶", UnitDimension.COUNT, 1.0, true, false, 0)
        val milliliter = Unit(UnitId("ml"), "ml", "毫升", "ml", UnitDimension.VOLUME, 1.0, true, false, 0)

        assertThat(inferIssueUnitsPerStockUnit("7粒/盒", "pill", "box", listOf(box, pill))).isEqualTo("7")
        assertThat(generateDefaultArchiveConversion("7粒/盒", "box", "box", listOf(box, pill))).isNull()

        assertThat(inferIssueUnitsPerStockUnit("250ml/瓶", "ml", "bottle", listOf(bottle, milliliter)))
            .isEqualTo("250")
        assertThat(generateDefaultArchiveConversion("250ml/瓶", "bottle", "bottle", listOf(bottle, milliliter)))
            .isEqualTo("1 瓶 = 250 ml")
    }

    @Test
    fun `archive conversion turns thirty eggs into three boxes`() = runBlocking {
        val box =
            Unit(UnitId("box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val egg =
            Unit(UnitId("egg"), "egg", "枚", "枚", UnitDimension.COUNT, 1.0, true, false, 0)
        val repository = TestUnitRepository(listOf(box, egg))

        val result =
            ArchiveQuantityConverter(repository).convert(
                quantity = Quantity(30.0, egg),
                target = box,
                links = emptyList(),
                archiveUnitConversion = "1盒=10枚",
            )

        val converted =
            when (result) {
                is Outcome.Success -> result.value
                is Outcome.Failure -> throw AssertionError(result.error.toString())
            }
        assertThat(converted.amount).isWithin(1e-9).of(3.0)
    }

    @Test
    fun `archive conversion resolves a reversed package equation`() = runBlocking {
        val box = Unit(UnitId("box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val bottle = Unit(UnitId("bottle"), "bottle", "瓶", "瓶", UnitDimension.COUNT, 1.0, true, false, 0)
        val repository = TestUnitRepository(listOf(box, bottle))

        val result = ArchiveQuantityConverter(repository).convert(
            quantity = Quantity(12.0, bottle),
            target = box,
            links = emptyList(),
            archiveUnitConversion = "12 瓶 = 1 盒",
        ) as Outcome.Success

        assertThat(result.value.amount).isWithin(1e-9).of(1.0)
    }

    @Test
    fun `archive conversion resolves multiple linked package levels`() = runBlocking {
        val box = Unit(UnitId("box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val bottle = Unit(UnitId("bottle"), "bottle", "瓶", "瓶", UnitDimension.COUNT, 1.0, true, false, 0)
        val milliliter = Unit(UnitId("ml"), "ml", "毫升", "ml", UnitDimension.VOLUME, 1.0, true, false, 0)
        val repository = TestUnitRepository(listOf(box, bottle, milliliter))

        val result = ArchiveQuantityConverter(repository).convert(
            quantity = Quantity(2.0, box),
            target = milliliter,
            links = emptyList(),
            archiveUnitConversion = "1 瓶 = 250 ml\n12 瓶 = 1 盒",
        ) as Outcome.Success

        assertThat(result.value.amount).isWithin(1e-9).of(6000.0)
    }

    @Test
    fun `archive conversion rejects contradictory conversion paths`() = runBlocking {
        val box = Unit(UnitId("box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val bottle = Unit(UnitId("bottle"), "bottle", "瓶", "瓶", UnitDimension.COUNT, 1.0, true, false, 0)
        val milliliter = Unit(UnitId("ml"), "ml", "毫升", "ml", UnitDimension.VOLUME, 1.0, true, false, 0)
        val repository = TestUnitRepository(listOf(box, bottle, milliliter))

        val result = ArchiveQuantityConverter(repository).convert(
            quantity = Quantity(1.0, box),
            target = milliliter,
            links = emptyList(),
            archiveUnitConversion = "1 盒 = 12 瓶\n1 瓶 = 250 ml\n1 盒 = 2000 ml",
        )

        assertThat(result).isInstanceOf(Outcome.Failure::class.java)
    }

    @Test
    fun `successive gram issues preserve the remaining package fraction`() = runBlocking {
        val pack = Unit(UnitId("pack"), "pack", "包", "包", UnitDimension.COUNT, 1.0, true, false, 2)
        val gram = Unit(UnitId("gram"), "g", "克", "g", UnitDimension.MASS, 1.0, true, false, 0)
        val repository = TestUnitRepository(listOf(pack, gram))
        val converter = ArchiveQuantityConverter(repository)

        val first = converter.convert(
            quantity = Quantity(50.0, gram),
            target = pack,
            links = emptyList(),
            archiveUnitConversion = "1包=250g",
        ) as Outcome.Success
        val second = converter.convert(
            quantity = Quantity(300.0, gram),
            target = pack,
            links = emptyList(),
            archiveUnitConversion = "1包=250g",
        ) as Outcome.Success

        assertThat(first.value.amount).isWithin(1e-12).of(0.2)
        assertThat(second.value.amount).isWithin(1e-12).of(1.2)
        assertThat(2.0 - first.value.amount - second.value.amount).isWithin(1e-12).of(0.6)
    }
}

private class TestUnitRepository(
    private val units: List<Unit>,
) : UnitRepository {
    override suspend fun all(): List<Unit> = units

    override suspend fun allIncludingInactive(): List<Unit> = units

    override suspend fun find(id: UnitId): Unit? = units.firstOrNull { it.id == id }

    override suspend fun create(unit: Unit) = kotlin.Unit

    override suspend fun update(unit: Unit) = kotlin.Unit

    override suspend fun setActive(id: UnitId, active: Boolean) = kotlin.Unit

    override suspend fun conversionsFor(ingredientId: IngredientId): List<IngredientUnitConversion> =
        emptyList()
}
