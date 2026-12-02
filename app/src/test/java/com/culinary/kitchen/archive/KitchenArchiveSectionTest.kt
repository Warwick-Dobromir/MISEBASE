package com.culinary.kitchen.archive

import com.culinary.core.data.kitchen.KitchenArchiveKind
import com.culinary.kitchen.KitchenCategory
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** 厨房可见资料库契约：只允许酱汁、食材、菜谱三个入口。 */
class KitchenArchiveSectionTest {
    @Test
    fun `six kitchen libraries are exposed in their declared order`() {
        val sections = KitchenArchiveSection.entries

        assertThat(sections).hasSize(6)
        assertThat(sections.map(KitchenArchiveSection::kind))
            .containsExactly(
                KitchenArchiveKind.SAUCE,
                KitchenArchiveKind.INGREDIENT,
                KitchenArchiveKind.RECIPE,
                KitchenArchiveKind.COCKTAIL,
                KitchenArchiveKind.SEASONAL_MENU,
                KitchenArchiveKind.HISTORICAL_MENU,
            ).inOrder()
        assertThat(sections.map(KitchenArchiveSection::routeValue)).containsNoDuplicates()
        assertThat(sections.map(KitchenArchiveSection::titleRes)).containsNoDuplicates()
    }

    @Test
    fun `every kitchen category maps to one visible library section`() {
        val sections = KitchenCategory.entries.map(KitchenCategory::toArchiveSection)

        assertThat(sections).containsExactlyElementsIn(KitchenArchiveSection.entries).inOrder()
    }

    @Test
    fun `hidden reference record kinds remain type-safe but are not library sections`() {
        assertThat(KitchenArchiveKind.TECHNIQUE.toReferenceType()).isNotNull()
        assertThat(KitchenArchiveKind.PRODUCTION_STANDARD.toReferenceType()).isNotNull()
        assertThat(KitchenArchiveKind.STORAGE_STANDARD.toReferenceType()).isNotNull()
    }
}
