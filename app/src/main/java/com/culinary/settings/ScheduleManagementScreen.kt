package com.culinary.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.culinary.core.designsystem.icon.CulinaryIcons
import com.culinary.core.designsystem.theme.CulinarySpacing
import com.culinary.identity.StaffApprovalViewModel
import java.time.LocalDate

internal data class DemoShift(
    val id: String,
    val dateIndex: Int,
    val employee: String,
    val position: String,
    val department: String,
    val shiftName: String,
    val start: String,
    val end: String,
)

internal val demoShifts =
    listOf(
        DemoShift("fo-01", 0, "陈晓", "前厅服务员", "前厅", "早班", "09:30", "17:30"),
        DemoShift("kt-01", 0, "周宁", "热厨", "后厨", "早班", "09:00", "17:00"),
        DemoShift("mg-01", 0, "林在川", "店长 · 主厨", "管理", "管理班", "10:00", "22:00"),
        DemoShift("fo-02", 0, "许安", "前厅领班", "前厅", "晚班", "14:00", "22:00"),
        DemoShift("kt-02", 0, "顾言", "冷厨", "后厨", "晚班", "14:00", "22:00"),
        DemoShift("fo-03", 1, "陈晓", "前厅服务员", "前厅", "早班", "09:30", "17:30"),
        DemoShift("kt-03", 1, "周宁", "热厨", "后厨", "中班", "11:00", "19:00"),
        DemoShift("mg-02", 1, "林在川", "店长 · 主厨", "管理", "管理班", "10:00", "22:00"),
        DemoShift("fo-04", 1, "许安", "前厅领班", "前厅", "晚班", "14:00", "22:00"),
        DemoShift("kt-04", 1, "顾言", "冷厨", "后厨", "晚班", "14:00", "22:00"),
        DemoShift("fo-05", 2, "陈晓", "前厅服务员", "前厅", "休息", "—", "—"),
        DemoShift("kt-05", 2, "周宁", "热厨", "后厨", "早班", "09:00", "17:00"),
        DemoShift("mg-03", 2, "林在川", "店长 · 主厨", "管理", "管理班", "10:00", "20:00"),
        DemoShift("fo-06", 2, "许安", "前厅领班", "前厅", "早班", "09:30", "17:30"),
        DemoShift("kt-06", 2, "顾言", "冷厨", "后厨", "晚班", "14:00", "22:00"),
        DemoShift("fo-07", 3, "陈晓", "前厅服务员", "前厅", "晚班", "14:00", "22:00"),
        DemoShift("kt-07", 3, "周宁", "热厨", "后厨", "早班", "09:00", "17:00"),
        DemoShift("mg-04", 3, "林在川", "店长 · 主厨", "管理", "管理班", "10:00", "22:00"),
        DemoShift("fo-08", 3, "许安", "前厅领班", "前厅", "早班", "09:30", "17:30"),
        DemoShift("kt-08", 3, "顾言", "冷厨", "后厨", "休息", "—", "—"),
        DemoShift("fo-09", 4, "陈晓", "前厅服务员", "前厅", "早班", "09:30", "17:30"),
        DemoShift("kt-09", 4, "周宁", "热厨", "后厨", "晚班", "14:00", "22:00"),
        DemoShift("mg-05", 4, "林在川", "店长 · 主厨", "管理", "管理班", "10:00", "22:00"),
        DemoShift("fo-10", 4, "许安", "前厅领班", "前厅", "休息", "—", "—"),
        DemoShift("kt-10", 4, "顾言", "冷厨", "后厨", "早班", "09:00", "17:00"),
        DemoShift("fo-11", 5, "陈晓", "前厅服务员", "前厅", "晚班", "14:00", "22:00"),
        DemoShift("kt-11", 5, "周宁", "热厨", "后厨", "早班", "09:00", "17:00"),
        DemoShift("mg-06", 5, "林在川", "店长 · 主厨", "管理", "管理班", "10:00", "18:00"),
        DemoShift("fo-12", 5, "许安", "前厅领班", "前厅", "早班", "09:30", "17:30"),
        DemoShift("kt-12", 5, "顾言", "冷厨", "后厨", "晚班", "14:00", "22:00"),
        DemoShift("fo-13", 6, "陈晓", "前厅服务员", "前厅", "休息", "—", "—"),
        DemoShift("kt-13", 6, "周宁", "热厨", "后厨", "休息", "—", "—"),
        DemoShift("mg-07", 6, "林在川", "店长 · 主厨", "管理", "管理班", "10:00", "18:00"),
        DemoShift("fo-14", 6, "许安", "前厅领班", "前厅", "晚班", "14:00", "22:00"),
        DemoShift("kt-14", 6, "顾言", "冷厨", "后厨", "早班", "09:00", "17:00"),
    )

/**
 * 管理端排班样式与交互预览。
 * 使用内存中的虚拟种子；不读写 Room、Supabase 或正式排班数据。
 */
@Composable
fun ScheduleManagementRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StaffApprovalViewModel = hiltViewModel(),
) {
    val approvalState by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(approvalState.organizationId, approvalState.selectedStoreId) {
        if (approvalState.organizationId != null && approvalState.selectedStoreId != null) viewModel.reloadSchedule()
    }
    val shifts = remember { mutableStateListOf<DemoShift>() }
    LaunchedEffect(approvalState.schedule) {
        if (approvalState.schedule.isNotEmpty()) {
            shifts.clear()
            approvalState.schedule.forEach { item ->
                val index =
                    runCatching {
                        java.time.temporal.ChronoUnit.DAYS
                            .between(
                                LocalDate.of(2026, 12, 1),
                                LocalDate.parse(item.date),
                            ).toInt()
                    }.getOrDefault(-1)
                if (index in 0..6) {
                    shifts.add(
                        DemoShift(
                            item.id,
                            index,
                            item.employeeName,
                            item.position,
                            item.department,
                            if (item.status == "LEAVE") "请假" else item.shiftName,
                            item.start,
                            item.end,
                        ),
                    )
                }
            }
        }
    }
    var selectedDay by rememberSaveable { mutableStateOf(0) }
    var department by rememberSaveable { mutableStateOf("全部") }
    var selectedShiftId by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editStart by rememberSaveable { mutableStateOf("") }
    var editEnd by rememberSaveable { mutableStateOf("") }

    val weekStart = LocalDate.of(2026, 12, 1)
    val visibleShifts =
        shifts.filter {
            it.dateIndex == selectedDay && (department == "全部" || it.department == department)
        }
    val burgundy = MaterialTheme.colorScheme.secondary

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CulinarySpacing.pageHorizontal),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = CulinarySpacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = CulinaryIcons.Back,
                contentDescription = "返回",
                tint = burgundy,
                modifier = Modifier.clickable(onClick = onBack).padding(end = 16.dp),
            )
            Column {
                Text(
                    text = "排班管理",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.sp),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "SCHEDULE MANAGEMENT",
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                    letterSpacing = 1.2.sp,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(CulinarySpacing.lg))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    "排班周期　/　SCHEDULE PERIOD",
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                )
                Text(
                    "2026年 12月",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "01 — 07 DECEMBER",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    letterSpacing = 1.sp,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .clickable { selectedDay = (selectedDay - 1).coerceAtLeast(0) }
                            .padding(horizontal = 10.dp),
                )
                Text(
                    "›",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .clickable { selectedDay = (selectedDay + 1).coerceAtMost(6) }
                            .padding(horizontal = 10.dp),
                )
            }
        }

        Spacer(Modifier.height(CulinarySpacing.lg))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val weekdays = listOf("周二", "周三", "周四", "周五", "周六", "周日", "周一")
            weekdays.forEachIndexed { index, label ->
                val date = weekStart.plusDays(index.toLong())
                val selected = selectedDay == index
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable {
                                selectedDay = index
                                selectedShiftId = null
                                editing = false
                            }.background(
                                if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.background
                                },
                            ).padding(vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color =
                            if (selected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                    Text(
                        date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (selected) burgundy else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    )
                    Text(
                        if (selected) "●" else "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = burgundy,
                    )
                }
            }
        }

        Spacer(Modifier.height(CulinarySpacing.lg))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("人员排班", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "STAFF ROSTER",
                    style = MaterialTheme.typography.labelSmall,
                    color = burgundy,
                    letterSpacing = 1.sp,
                )
            }
            Text(
                "+ 新增排班",
                style = MaterialTheme.typography.bodyMedium,
                color = burgundy,
                modifier =
                    Modifier.clickable {
                        val id = "demo-${shifts.size + 1}"
                        val team = if (department == "全部" || department == "管理") "前厅" else department
                        shifts.add(
                            DemoShift(
                                id = id,
                                dateIndex = selectedDay,
                                employee = "待安排",
                                position = "待分配岗位",
                                department = team,
                                shiftName = "待安排",
                                start = "09:00",
                                end = "17:00",
                            ),
                        )
                        selectedShiftId = id
                        editStart = "09:00"
                        editEnd = "17:00"
                        editing = true
                    },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(bottom = 10.dp)) {
            listOf("全部", "前厅", "后厨", "管理").forEach { item ->
                Text(
                    text = if (department == item) "· $item" else item,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (department == item) burgundy else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier.clickable {
                            department = item
                            selectedShiftId = null
                            editing = false
                        },
                )
            }
        }

        visibleShifts.forEach { shift ->
            val selected = selectedShiftId == shift.id
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedShiftId = if (selected) null else shift.id
                            editing = false
                        }.padding(vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            shift.employee,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            shift.position,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(shift.shiftName, style = MaterialTheme.typography.labelMedium, color = burgundy)
                        Text(
                            if (shift.start == "—") "休息日" else "${shift.start} — ${shift.end}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (selected) {
                    HorizontalDivider(Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    if (editing) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            TimeEditField("开始", editStart, { editStart = it }, Modifier.weight(1f))
                            TimeEditField("结束", editEnd, { editEnd = it }, Modifier.weight(1f))
                            Text(
                                "完成",
                                color = burgundy,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier =
                                    Modifier
                                        .align(Alignment.CenterVertically)
                                        .clickable {
                                            val index = shifts.indexOfFirst { it.id == shift.id }
                                            if (index >=
                                                0
                                            ) {
                                                shifts[index] = shifts[index].copy(start = editStart, end = editEnd)
                                            }
                                            editing = false
                                        }.padding(bottom = 4.dp),
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${shift.department}　/　${shift.shiftName}　/　${shift.start}–${shift.end}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "编辑",
                                style = MaterialTheme.typography.bodyMedium,
                                color = burgundy,
                                modifier =
                                    Modifier.clickable {
                                        editStart = shift.start
                                        editEnd = shift.end
                                        editing = true
                                    },
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        if (visibleShifts.isEmpty()) {
            Text(
                "当天暂无排班",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 28.dp),
            )
        }

        Spacer(Modifier.height(CulinarySpacing.lg))
        Text(
            "当日概览　/　DAILY OVERVIEW",
            style = MaterialTheme.typography.labelSmall,
            color = burgundy,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.height(CulinarySpacing.sm))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SummaryValue("排班人数", visibleShifts.size.toString())
            SummaryValue("前厅", visibleShifts.count { it.department == "前厅" }.toString())
            SummaryValue("后厨", visibleShifts.count { it.department == "后厨" }.toString())
            SummaryValue("休息", visibleShifts.count { it.shiftName == "休息" }.toString())
        }
        Spacer(Modifier.height(CulinarySpacing.lg))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = CulinarySpacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("调班申请", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(
                    "SHIFT CHANGE REQUESTS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("02 项待处理", style = MaterialTheme.typography.bodyMedium, color = burgundy)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            if (approvalState.schedule.any { it.isDemo }) "DEMO SEED　/　测试种子已写入云端排班数据" else "CLOUD ROSTER　/　云端正式排班数据",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = CulinarySpacing.lg),
        )
    }
}

@Composable
private fun TimeEditField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            decorationBox = { inner ->
                Column {
                    inner()
                    Spacer(Modifier.height(5.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.secondary)
                }
            },
        )
    }
}

@Composable
private fun SummaryValue(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
        )
    }
}
