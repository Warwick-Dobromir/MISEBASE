package com.culinary.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.culinary.core.common.Outcome
import com.culinary.core.data.kitchen.ArchiveCategorySeeder
import com.culinary.core.data.kitchen.KitchenSeedImporter
import com.culinary.core.data.startup.RecoveryReason
import com.culinary.core.data.startup.StartupCoordinator
import com.culinary.core.data.startup.StartupState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 启动状态持有者。
 *
 * 只做状态编排与重试触发；数据库打开/版本判断在 [StartupCoordinator]。
 */
@HiltViewModel
class StartupViewModel
    @Inject
    constructor(
        private val coordinator: StartupCoordinator,
        private val seedImporter: KitchenSeedImporter,
        private val categorySeeder: ArchiveCategorySeeder,
    ) : ViewModel() {
        private val _state = MutableStateFlow<StartupState?>(null)
        val state: StateFlow<StartupState?> = _state.asStateFlow()

        init {
            start()
        }

        fun retry() = start()

        private fun start() {
            _state.value = null
            viewModelScope.launch {
                var resolvedStartup = coordinator.start()
                if (resolvedStartup is StartupState.Ready) {
                    // 种子导入是幂等前置步骤；分类依赖种子档案的 category 字符串。
                    seedImporter.ensureImported()
                    when (val seeded = categorySeeder.ensureSeeded()) {
                        is Outcome.Success -> Unit
                        is Outcome.Failure -> {
                            // 分类初始化失败不能伪装成 Ready，否则用户只会看到空目录且无从诊断。
                            val causeDetail =
                                generateSequence(seeded.error.cause) { it.cause }
                                    .take(4)
                                    .joinToString(" <- ") { cause ->
                                        "${cause::class.java.simpleName}: ${cause.message.orEmpty()}"
                                    }
                            resolvedStartup =
                                StartupState.Recovery(
                                    reason = RecoveryReason.CATEGORY_SEED_FAILED,
                                    detail =
                                        buildString {
                                            append(seeded.error.code)
                                            append(": ")
                                            append(causeDetail.ifBlank { seeded.error.toString() })
                                        },
                                )
                        }
                    }
                }
                _state.value = resolvedStartup
            }
        }
    }
