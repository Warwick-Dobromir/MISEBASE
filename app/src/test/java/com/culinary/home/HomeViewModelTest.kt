package com.culinary.home

import androidx.room.Room
import com.culinary.core.database.CulinaryDatabase
import com.culinary.core.database.entity.PurchaseOrderEntity
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 首页计划状态与 Room 采购摘要：计划可切换，采购记录从数据库读取。 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeViewModelTest {
    private lateinit var database: CulinaryDatabase

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        database =
            Room
                .inMemoryDatabaseBuilder(
                    RuntimeEnvironment.getApplication(),
                    CulinaryDatabase::class.java,
                ).allowMainThreadQueries()
                .build()

        runBlocking {
            repeat(3) { index ->
                database.purchaseOrderDao().insert(
                    PurchaseOrderEntity(
                        id = "home-purchase-$index",
                        code = "PO-HOME-$index",
                        notes = "测试采购单 $index",
                        createdAt = 1_700_000_000_000L + index,
                        updatedAt = 1_700_000_000_000L + index,
                    ),
                )
            }
        }
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    private fun createViewModel(): HomeViewModel {
        val viewModel = HomeViewModel(database)
        runBlocking {
            viewModel.uiState.first { it.purchases.size == 3 }
        }
        return viewModel
    }

    @Test
    fun `starts with four incomplete plans and three database purchase records`() {
        val viewModel = createViewModel()

        val state = viewModel.uiState.value
        assertThat(state.plans).hasSize(4)
        assertThat(state.plans.map { it.completed }).containsExactly(false, false, false, false)
        assertThat(state.purchases).hasSize(3)
        assertThat(state.completedPlanCount).isEqualTo(0)
        assertThat(state.totalPlanCount).isEqualTo(4)
        assertThat(state.planProgress).isEqualTo(0f)
    }

    @Test
    fun `toggle marks a plan complete and updates count and progress`() {
        val viewModel = createViewModel()

        viewModel.togglePlan("stock")

        val state = viewModel.uiState.value
        assertThat(state.plans.first { it.id == "stock" }.completed).isTrue()
        assertThat(state.completedPlanCount).isEqualTo(1)
        assertThat(state.planProgress).isEqualTo(0.25f)
    }

    @Test
    fun `toggle again cancels completion`() {
        val viewModel = createViewModel()

        viewModel.togglePlan("stock")
        viewModel.togglePlan("stock")

        val state = viewModel.uiState.value
        assertThat(state.plans.first { it.id == "stock" }.completed).isFalse()
        assertThat(state.completedPlanCount).isEqualTo(0)
        assertThat(state.planProgress).isEqualTo(0f)
    }

    @Test
    fun `unknown plan id does not change state`() {
        val viewModel = createViewModel()

        viewModel.togglePlan("not-a-plan")

        assertThat(viewModel.uiState.value.completedPlanCount).isEqualTo(0)
    }
}
