package com.culinary.kitchen.archive

import androidx.annotation.StringRes
import com.culinary.R
import com.culinary.core.data.kitchen.KitchenArchiveKind
import com.culinary.core.data.kitchen.KitchenReferenceType
import com.culinary.kitchen.KitchenCategory

/** 厨房可见资料库仅保留酱汁、食材、菜谱。 */
enum class KitchenArchiveSection(
    val routeValue: String,
    val kind: KitchenArchiveKind,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    @StringRes val searchHintRes: Int,
    @StringRes val newLabelRes: Int,
) {
    SAUCES(
        routeValue = "sauces",
        kind = KitchenArchiveKind.SAUCE,
        titleRes = R.string.kitchen_library_title_sauces,
        subtitleRes = R.string.kitchen_library_subtitle_sauces,
        searchHintRes = R.string.kitchen_library_search_sauces,
        newLabelRes = R.string.kitchen_library_new_sauce,
    ),
    INGREDIENTS(
        routeValue = "ingredients",
        kind = KitchenArchiveKind.INGREDIENT,
        titleRes = R.string.kitchen_library_title_ingredients,
        subtitleRes = R.string.kitchen_library_subtitle_ingredients,
        searchHintRes = R.string.kitchen_library_search_ingredients,
        newLabelRes = R.string.kitchen_library_new_ingredient,
    ),
    RECIPES(
        routeValue = "recipes",
        kind = KitchenArchiveKind.RECIPE,
        titleRes = R.string.kitchen_library_title_recipes,
        subtitleRes = R.string.kitchen_library_subtitle_recipes,
        searchHintRes = R.string.kitchen_library_search_recipes,
        newLabelRes = R.string.kitchen_library_new_recipe,
    ),
    COCKTAILS(
        routeValue = "cocktails",
        kind = KitchenArchiveKind.COCKTAIL,
        titleRes = R.string.kitchen_library_title_cocktails,
        subtitleRes = R.string.kitchen_library_subtitle_cocktails,
        searchHintRes = R.string.kitchen_library_search_cocktails,
        newLabelRes = R.string.kitchen_library_new_cocktail,
    ),
    SEASONAL_MENUS(
        routeValue = "seasonal-menus",
        kind = KitchenArchiveKind.SEASONAL_MENU,
        titleRes = R.string.kitchen_library_title_seasonal_menus,
        subtitleRes = R.string.kitchen_library_subtitle_seasonal_menus,
        searchHintRes = R.string.kitchen_library_search_seasonal_menus,
        newLabelRes = R.string.kitchen_library_new_seasonal_menu,
    ),
    HISTORICAL_MENUS(
        routeValue = "historical-menus",
        kind = KitchenArchiveKind.HISTORICAL_MENU,
        titleRes = R.string.kitchen_library_title_historical_menus,
        subtitleRes = R.string.kitchen_library_subtitle_historical_menus,
        searchHintRes = R.string.kitchen_library_search_historical_menus,
        newLabelRes = R.string.kitchen_library_new_historical_menu,
    ),
    ;

    companion object {
        fun fromRoute(value: String?): KitchenArchiveSection? = entries.firstOrNull { it.routeValue == value }
    }
}

@StringRes
fun KitchenArchiveKind.typeLabelRes(): Int =
    when (this) {
        KitchenArchiveKind.SAUCE -> R.string.kitchen_type_sauce
        KitchenArchiveKind.INGREDIENT -> R.string.kitchen_type_ingredient
        KitchenArchiveKind.RECIPE -> R.string.kitchen_type_recipe
        KitchenArchiveKind.TECHNIQUE -> R.string.kitchen_type_technique
        KitchenArchiveKind.PRODUCTION_STANDARD -> R.string.kitchen_type_production_standard
        KitchenArchiveKind.STORAGE_STANDARD -> R.string.kitchen_type_storage_standard
        KitchenArchiveKind.COCKTAIL -> R.string.kitchen_type_cocktail
        KitchenArchiveKind.SEASONAL_MENU -> R.string.kitchen_type_seasonal_menu
        KitchenArchiveKind.HISTORICAL_MENU -> R.string.kitchen_type_historical_menu
    }

@StringRes
fun KitchenReferenceType.typeLabelRes(): Int =
    when (this) {
        KitchenReferenceType.TECHNIQUE -> R.string.kitchen_type_technique
        KitchenReferenceType.PRODUCTION_STANDARD -> R.string.kitchen_type_production_standard
        KitchenReferenceType.STORAGE_STANDARD -> R.string.kitchen_type_storage_standard
    }

fun KitchenReferenceType.archiveKind(): KitchenArchiveKind =
    when (this) {
        KitchenReferenceType.TECHNIQUE -> KitchenArchiveKind.TECHNIQUE
        KitchenReferenceType.PRODUCTION_STANDARD -> KitchenArchiveKind.PRODUCTION_STANDARD
        KitchenReferenceType.STORAGE_STANDARD -> KitchenArchiveKind.STORAGE_STANDARD
    }

fun KitchenArchiveKind.toReferenceType(): KitchenReferenceType? =
    when (this) {
        KitchenArchiveKind.TECHNIQUE -> KitchenReferenceType.TECHNIQUE
        KitchenArchiveKind.PRODUCTION_STANDARD -> KitchenReferenceType.PRODUCTION_STANDARD
        KitchenArchiveKind.STORAGE_STANDARD -> KitchenReferenceType.STORAGE_STANDARD
        KitchenArchiveKind.SAUCE,
        KitchenArchiveKind.INGREDIENT,
        KitchenArchiveKind.RECIPE,
        KitchenArchiveKind.COCKTAIL,
        KitchenArchiveKind.SEASONAL_MENU,
        KitchenArchiveKind.HISTORICAL_MENU,
        -> null
    }

fun KitchenCategory.toArchiveSection(): KitchenArchiveSection =
    when (this) {
        KitchenCategory.SAUCES -> KitchenArchiveSection.SAUCES
        KitchenCategory.INGREDIENTS -> KitchenArchiveSection.INGREDIENTS
        KitchenCategory.RECIPES -> KitchenArchiveSection.RECIPES
        KitchenCategory.COCKTAILS -> KitchenArchiveSection.COCKTAILS
        KitchenCategory.SEASONAL_MENUS -> KitchenArchiveSection.SEASONAL_MENUS
        KitchenCategory.HISTORICAL_MENUS -> KitchenArchiveSection.HISTORICAL_MENUS
    }

/** 菜谱分类在数据层保存为枚举名，展示时统一映射为中文。 */
@StringRes
fun recipeCategoryLabelRes(raw: String?): Int? =
    when (raw) {
        "STOCK" -> R.string.kitchen_recipe_category_stock
        "PREP" -> R.string.kitchen_recipe_category_prep
        "COMPONENT" -> R.string.kitchen_recipe_category_component
        "DISH" -> R.string.kitchen_recipe_category_dish
        "OTHER" -> R.string.kitchen_recipe_category_other
        else -> null
    }
