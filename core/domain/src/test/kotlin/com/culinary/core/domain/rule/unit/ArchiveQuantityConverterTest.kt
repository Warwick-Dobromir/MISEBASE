package com.culinary.core.domain.rule.unit

import com.culinary.core.common.Outcome
import com.culinary.core.domain.model.IngredientId
import com.culinary.core.domain.model.IngredientUnitConversion
import com.culinary.core.domain.model.InventoryArchive
import com.culinary.core.domain.model.Quantity
import com.culinary.core.domain.model.Unit
import com.culinary.core.domain.model.UnitDimension
import com.culinary.core.domain.model.UnitId
import com.culinary.core.domain.repository.UnitRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ArchiveQuantityConverterTest {
    @Test
    fun `three level conversion resolves purchase quantity through issue unit and stores stock unit`() =
        runBlocking {
            val converter = ArchiveQuantityConverter(units)
            val result = converter.convertForArchive(
                quantity = Quantity(1.0, carton),
                archive = archiveWithIssueUnit,
                links = emptyList(),
            )

            assertThat(success(result).unit.id).isEqualTo(box.id)
            assertThat(success(result).amount).isWithin(1e-9).of(2.0)
        }

    @Test
    fun `three level conversion bridges an existing purchase to stock equation`() =
        runBlocking {
            val archive = archiveWithIssueUnit.copy(unitConversion = "1 箱 = 2 盒")
            val result = ArchiveQuantityConverter(units).convertForArchive(
                quantity = Quantity(1.0, carton),
                archive = archive,
                links = emptyList(),
            )

            assertThat(success(result).unit.id).isEqualTo(box.id)
            assertThat(success(result).amount).isWithin(1e-9).of(2.0)
        }

    @Test
    fun `three level conversion preserves a quantity already expressed in stock unit`() =
        runBlocking {
            val result = ArchiveQuantityConverter(units).convertForArchive(
                quantity = Quantity(2.0, box),
                archive = archiveWithIssueUnit,
                links = emptyList(),
            )

            assertThat(success(result).unit.id).isEqualTo(box.id)
            assertThat(success(result).amount).isWithin(1e-9).of(2.0)
        }

    @Test
    fun `three level issue quantity converts back to original stock unit`() =
        runBlocking {
            val result = ArchiveQuantityConverter(units).convertForArchive(
                quantity = Quantity(2.0, grain),
                archive = archiveWithIssueUnit,
                links = emptyList(),
            )

            assertThat(success(result).unit.id).isEqualTo(box.id)
            assertThat(success(result).amount).isWithin(1e-9).of(2.0 / 7.0)
        }

    @Test
    fun `two level archive keeps legacy stock unit conversion`() =
        runBlocking {
            val archive = InventoryArchive(
                id = "archive-two-level",
                name = "普通库存",
                stockUnit = box,
                unitConversion = "1 箱 = 2 盒",
            )
            val result = ArchiveQuantityConverter(units).convertForArchive(
                quantity = Quantity(1.0, carton),
                archive = archive,
                links = emptyList(),
            )

            assertThat(success(result).unit.id).isEqualTo(box.id)
            assertThat(success(result).amount).isWithin(1e-9).of(2.0)
        }

    private fun success(result: Outcome<Quantity>): Quantity =
        (result as? Outcome.Success)?.value ?: error("Expected success, got $result")

    private val archiveWithIssueUnit =
        InventoryArchive(
            id = "archive-three-level",
            name = "七粒装",
            stockUnit = box,
            issueUnitId = grain.id.value,
            issueUnitsPerStockUnit = 7.0,
            unitConversion = "1 箱 = 14 粒",
        )

    private class FakeUnitRepository(
        private val values: List<Unit>,
    ) : UnitRepository {
        override suspend fun all(): List<Unit> = values

        override suspend fun allIncludingInactive(): List<Unit> = values

        override suspend fun find(id: UnitId): Unit? = values.firstOrNull { it.id == id }

        override suspend fun create(unit: Unit) = kotlin.Unit

        override suspend fun update(unit: Unit) = kotlin.Unit

        override suspend fun setActive(id: UnitId, active: Boolean) = kotlin.Unit

        override suspend fun conversionsFor(ingredientId: IngredientId): List<IngredientUnitConversion> = emptyList()
    }

    private companion object {
        val box = Unit(UnitId("u-box"), "box", "盒", "盒", UnitDimension.COUNT, 1.0, true, false, 0)
        val grain = Unit(UnitId("u-grain"), "grain", "粒", "粒", UnitDimension.COUNT, 1.0, false, false, 0)
        val carton = Unit(UnitId("u-carton"), "carton", "箱", "箱", UnitDimension.COUNT, 1.0, false, false, 0)
        val units = FakeUnitRepository(listOf(box, grain, carton))
    }
}
