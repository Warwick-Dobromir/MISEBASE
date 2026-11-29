package com.culinary.home

import androidx.annotation.StringRes
import com.culinary.R
import com.culinary.settings.InventoryExpiryAlert

/**
 * 首页一条今日计划。计划列表由计划模块提供，首页仅负责呈现。
 */
data class HomePlan(
    val id: String,
    @StringRes val titleRes: Int? = null,
    val completed: Boolean = false,
    val title: String? = null,
    val kind: String = "WORK",
    val subtitle: String? = null,
    val hasScheduledTime: Boolean = false,
)

/** 持久化采购单在首页的摘要。 */
data class HomePurchaseRecord(
    val id: String,
    val name: String,
    val status: String,
    val createdDate: String,
    val createdTime: String,
)

/** 首页状态；采购记录由 Room 读取，不再使用模拟采购单。 */
data class HomeUiState(
    val plans: List<HomePlan> = HomeMockData.plans,
    val purchases: List<HomePurchaseRecord> = emptyList(),
    val expiryAlert: InventoryExpiryAlert? = null,
) {
    val completedPlanCount: Int
        get() = plans.count { it.completed }

    val totalPlanCount: Int
        get() = plans.size

    val planProgress: Float
        get() = if (totalPlanCount == 0) 0f else completedPlanCount.toFloat() / totalPlanCount
}

/** 今日计划的空白初始占位；采购数据不在此对象中。 */
object HomeMockData {
    val plans: List<HomePlan> =
        listOf(
            HomePlan(id = "stock", titleRes = R.string.home_plan_stock),
            HomePlan(id = "sauce", titleRes = R.string.home_plan_sauce),
            HomePlan(id = "inventory", titleRes = R.string.home_plan_inventory),
            HomePlan(id = "recipes", titleRes = R.string.home_plan_recipes),
        )
}
