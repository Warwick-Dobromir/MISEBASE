package com.culinary.kitchen.archive

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.data.kitchen.KitchenArchiveCategory
import com.culinary.core.data.kitchen.KitchenArchiveEntry
import com.culinary.core.data.kitchen.KitchenArchiveKind
import com.culinary.core.data.kitchen.KitchenArchiveReader
import com.culinary.core.domain.model.ArchiveLibrary
import com.culinary.core.domain.repository.ArchiveCategoryRepository
import com.culinary.diagnostics.FailureLogStore
import com.culinary.navigation.LIBRARY_TAB_ARG
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ArchiveCategoryFeedback(
    val message: String? = null,
    val error: String? = null,
)

data class ArchiveLibraryUiState(
    val entries: List<KitchenArchiveEntry> = emptyList(),
    val categories: List<KitchenArchiveCategory> = emptyList(),
    val isLoading: Boolean = true,
    val loadFailed: Boolean = false,
    val categoryMessage: String? = null,
    val categoryError: String? = null,
    val categorySortSaveVersion: Int = 0,
)

/** 六库目录状态：当前库档案 + 分类树；分类/搜索状态由页面 SavedState 保存。 */
@HiltViewModel
class ArchiveLibraryViewModel
    @Inject
    constructor(
        private val savedStateHandle: SavedStateHandle,
        @ApplicationContext private val context: Context,
        reader: KitchenArchiveReader,
        private val categoryRepository: ArchiveCategoryRepository,
    ) : ViewModel() {
        private val section =
            KitchenArchiveSection.fromRoute(savedStateHandle.get<String>(LIBRARY_TAB_ARG))
                ?: KitchenArchiveSection.SAUCES

        /**
         * 详情页入栈时目录组合可能暂时销毁；将滚动位置保存在当前目录 ViewModel 的
         * SavedStateHandle 中，返回时按资料库、分类和搜索条件恢复。
         */
        fun getScrollPosition(
            categoryId: String?,
            searchQuery: String?,
        ): Pair<Int, Int> {
            val key = scrollPositionKey(categoryId, searchQuery)
            val index = savedStateHandle.get<Int>("${key}_index") ?: 0
            val offset = savedStateHandle.get<Int>("${key}_offset") ?: 0
            return index.coerceAtLeast(0) to offset.coerceAtLeast(0)
        }

        fun saveScrollPosition(
            categoryId: String?,
            searchQuery: String?,
            index: Int,
            offset: Int,
        ) {
            val key = scrollPositionKey(categoryId, searchQuery)
            savedStateHandle["${key}_index"] = index.coerceAtLeast(0)
            savedStateHandle["${key}_offset"] = offset.coerceAtLeast(0)
        }

        private fun scrollPositionKey(
            categoryId: String?,
            searchQuery: String?,
        ): String {
            val categoryKey = categoryId ?: "root"
            val modeKey = searchQuery?.let { "search_${it.hashCode()}" } ?: "list"
            return "archive_scroll_${section.name}_${categoryKey}_$modeKey"
        }

        /** 在当前资料库根目录或指定分类下新建子库；厨房首页不提供分类编辑入口。 */
        fun createSubcategory(
            parentId: String?,
            name: String,
        ) {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) {
                setCategoryFeedback()
                return
            }
            viewModelScope.launch {
                val library =
                    when (section.kind) {
                        KitchenArchiveKind.SAUCE -> ArchiveLibrary.SAUCE
                        KitchenArchiveKind.INGREDIENT -> ArchiveLibrary.INGREDIENT
                        KitchenArchiveKind.RECIPE -> ArchiveLibrary.RECIPE
                        KitchenArchiveKind.COCKTAIL -> ArchiveLibrary.COCKTAIL
                        KitchenArchiveKind.SEASONAL_MENU -> ArchiveLibrary.SEASONAL_MENU
                        KitchenArchiveKind.HISTORICAL_MENU -> ArchiveLibrary.HISTORICAL_MENU
                        else -> return@launch
                    }
                when (
                    val result =
                        categoryRepository.createCategory(
                            library = library,
                            parentId = parentId,
                            name = trimmed,
                        )
                ) {
                    is Outcome.Success ->
                        setCategoryFeedback(message = "已新建子库「${result.value.name}」")
                    is Outcome.Failure ->
                        setCategoryFeedback(error = "新建子库失败：${result.error}")
                }
            }
        }

        fun renameSubcategory(
            id: String,
            name: String,
        ) {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) {
                setCategoryFeedback(error = "分类名称不能为空")
                return
            }
            viewModelScope.launch {
                when (val result = categoryRepository.renameCategory(id, trimmed)) {
                    is Outcome.Success ->
                        setCategoryFeedback(message = "已重命名为「${result.value.name}」")
                    is Outcome.Failure ->
                        setCategoryFeedback(error = "重命名失败：${result.error}")
                }
            }
        }

        fun deleteSubcategory(id: String) {
            viewModelScope.launch {
                when (val result = categoryRepository.deleteCategory(id)) {
                    is Outcome.Success -> setCategoryFeedback(message = "子库已删除")
                    is Outcome.Failure -> setCategoryFeedback(error = "删除失败：${result.error}")
                }
            }
        }

        fun reorderSubcategories(orderedIds: List<String>) {
            viewModelScope.launch {
                when (val result = categoryRepository.reorderCategories(orderedIds)) {
                    is Outcome.Success -> {
                        setCategoryFeedback(message = null)
                        categorySortSaveVersion.value += 1
                    }
                    is Outcome.Failure -> setCategoryFeedback(error = "排序失败：${result.error}")
                }
            }
        }

        private val categoryFeedback = MutableStateFlow<ArchiveCategoryFeedback?>(null)
        private val categorySortSaveVersion = MutableStateFlow(0)

        private fun setCategoryFeedback(
            message: String? = null,
            error: String? = null,
        ) {
            categoryFeedback.value = ArchiveCategoryFeedback(message = message, error = error)
            if (error != null) FailureLogStore.record(context, "厨房资料库分类", error)
        }

        val uiState: StateFlow<ArchiveLibraryUiState> =
            combine(
                reader.observeEntries(),
                reader.observeCategories(section.kind),
                categoryFeedback,
                categorySortSaveVersion,
            ) { entries, categories, feedback, sortSaveVersion ->
                ArchiveLibraryUiState(
                    entries = entries,
                    categories = categories,
                    isLoading = false,
                    categoryMessage = feedback?.message,
                    categoryError = feedback?.error,
                    categorySortSaveVersion = sortSaveVersion,
                )
            }.catch {
                emit(ArchiveLibraryUiState(isLoading = false, loadFailed = true))
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = ArchiveLibraryUiState(),
            )
    }
