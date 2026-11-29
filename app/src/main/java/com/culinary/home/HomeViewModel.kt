package com.culinary.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.database.CulinaryDatabase
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/**
 * 首页状态持有者（HOME-001）。
 *
 * 当前阶段首页只使用本地演示数据：计划勾选是内存状态，采购单为只读列表。
 * 这里不读取也不写入 Room，避免模拟数据污染正式数据库。
 */
@HiltViewModel
class HomeViewModel
    @Inject
    constructor(private val database: CulinaryDatabase) : ViewModel() {
        private val _uiState = MutableStateFlow(HomeUiState())
        val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

        init { refreshPurchases() }

        fun refreshPurchases() {
            viewModelScope.launch {
                val records = database.purchaseOrderDao().listAll().take(3).map { order ->
                    val created = Instant.ofEpochMilli(order.createdAt).atZone(ZoneId.systemDefault())
                    HomePurchaseRecord(
                        id = order.id,
                        name = order.notes?.substringBefore("\\n")?.takeIf { it.isNotBlank() } ?: order.code,
                        createdDate = created.format(DateTimeFormatter.ofPattern("yyyy.MM.dd")),
                        createdTime = created.format(DateTimeFormatter.ofPattern("HH:mm")),
                        status = when (order.status.name) {
                            "ORDERED" -> "已下单"
                            "PARTIALLY_RECEIVED" -> "部分到货"
                            "RECEIVED" -> "已完成"
                            "CANCELLED" -> "已取消"
                            else -> "待采购"
                        },
                    )
                }
                _uiState.update { it.copy(purchases = records) }
            }
        }

        /** 点击圆圈或计划文字均可切换完成状态；未知 id 不改变任何数据。 */
        fun togglePlan(planId: String) {
            _uiState.update { state ->
                state.copy(
                    plans =
                        state.plans.map { plan ->
                            if (plan.id == planId) plan.copy(completed = !plan.completed) else plan
                        },
                )
            }
        }
    }
