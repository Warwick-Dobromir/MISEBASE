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
