package com.culinary.cooking

import com.culinary.core.common.KitchenTime
import com.culinary.core.domain.model.KitchenStep

/**
 * 制作模式的一步：重新编号后的制作流程步骤。
 *
 * originalStepNo 保留档案原始序号；number 是从用户选定起点重新开始的流程序号。
 */
data class CookingPlanStep(
    val step: KitchenStep,
    val originalStepNo: Int,
    val number: Int,
    val total: Int,
) {
    val hasTime: Boolean get() = step.timeSeconds > 0
}

/**
 * 从用户选择的步骤开始，保留后续全部工序。
 *
 * 无预设时间的步骤仍属于制作流程，不能因为它们排在最后一个计时步骤之后
 * 就被截断；它们由制作模式的无计时步骤确认流程处理。
 */
object CookingPlan {
    fun build(
        steps: List<KitchenStep>,
        startIndex: Int,
    ): List<CookingPlanStep> {
        if (steps.isEmpty()) return emptyList()
        val start = startIndex.coerceIn(0, steps.lastIndex)
        val included = steps.subList(start, steps.size)
        val total = included.size
        return included.mapIndexed { offset, step ->
            CookingPlanStep(
                step = step,
                originalStepNo = start + offset + 1,
                number = offset + 1,
                total = total,
            )
        }
    }

    /** 进度以所选起点之后的完整工序为基准，无计时步骤同样计入。 */
    fun progress(
        number: Int,
        total: Int,
    ): Float {
        if (total <= 0) return 0f
        return (number.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun presetLabel(seconds: Int): String = if (seconds > 0) "预设时间 · " + KitchenTime.describe(seconds) else "无预设时间"
}
