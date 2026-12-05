# MISEBASE → AVELOR-DEV 数据迁移专项交付进度书

> **记录日期：** 2026-12-05  
> **仓库：** `Warwick-Dobromir/MISEBASE`  
> **工作分支：** `main`  
> **本报告对应代码基线：** `a4dc73a67615df83162cbfc507200a70686b9c01`  
> **报告性质：** 工程实施阶段交付进度记录；不是迁移验收报告，也不是正式数据迁移授权。

## 一、当前结论

本专项已进入迁移代码实施阶段。当前代码已覆盖备份归档、归档校验、数据库恢复、图片资产恢复、恢复日志/回滚以及本地身份状态清理等关键实现方向；独立 APK 工作流已成功产出 Debug APK，并通过原 MISEBASE 签名证书校验。

**当前不能认定迁移专项已交付完成。** 同一提交上的 CI 工作流失败，且专项级完整测试、恢复中断演练、目标环境隔离验证、真实设备安装启动验证及真实数据迁移验收均未完成。当前仅证明 APK 工程构建成功，不证明迁移功能已经可安全投入使用。

## 二、仓库与提交状态

- 分支：`main`
- 本报告基线提交：`a4dc73a67615df83162cbfc507200a70686b9c01`
- 最近修复提交：
  - `42f6ca1bc4169840ec81edc4192e8cb81abdd156`：移除 `ImageAssetDao` 的重复 Hilt Provider 注册，并补齐 `BackupConcurrencyTest` 构造依赖。
  - `a4dc73a67615df83162cbfc507200a70686b9c01`：修复测试文件 import 顺序。
- 本报告仅写入 MISEBASE 仓库；不修改 AVELOR-DEV。
- 本专项未执行正式数据导出、正式数据导入或真实迁移验收。

## 三、代码实施范围

当前主线中已存在并纳入本专项实施的核心代码包括：

| 领域 | 主要实现文件 | 当前进度判断 |
|---|---|---|
| 数据库一致性快照 | `QuiescedDatabaseSnapshotter.kt`、`WriteBarrier.kt` | 已有实现，仍需专项测试与故障场景验收 |
| 备份归档与清单 | `BackupArchiveWriter.kt`、`BackupManifest.kt` | 已有实现，仍需完整性与兼容性验收 |
| 归档验证 | `BackupArchiveVerifier.kt`、`RestorePrecheck.kt` | 已有实现，仍需安全边界和异常输入验收 |
| 数据库恢复 | `DatabaseRestorer.kt`、`RestoreExecutor.kt` | 已有实现，仍需回滚和中断恢复验收 |
| 数据库与图片资产联合恢复 | `RestoreBundleExecutor.kt` | 已有实现，尚不能据此认定跨文件系统事务已验收 |
| 图片资产归档 | `AutoBackupRunnerImpl.kt`、图片存储相关实现 | 已接入相关处理，仍需核实所有业务持久文件是否均纳入 |
| 恢复日志与恢复状态 | `RestoreJournal.kt`、`RestoreJournalStore.kt` | 已有实现，仍需验证重启恢复及日志一致性 |
| 本地身份状态清理 | `MigrationIdentitySanitizer.kt` | 已有实现，仍需验证会话、凭据与目标环境隔离 |
| 依赖注入 | `BackupModule.kt` 及相关 DI 文件 | 已修复已发现的重复 Provider 问题，仍需完整构建验证 |

以上“已有实现”仅表示代码已进入当前仓库，不代表所有分支逻辑、异常路径或数据边界均已测试通过。

## 四、自动化构建与测试结果

本报告已查询 GitHub Actions 对基线提交 `a4dc73a67615df83162cbfc507200a70686b9c01` 的实际执行结果。

### 4.1 独立 APK 构建

<badge color="success">成功</badge>

- Workflow：Android APK Release
- Run ID：`47529353729`
- Job ID：`145702921961`
- 构建任务：`:app:assembleDebug -PdebugWithReleaseSigning=true`
- 结果：`BUILD SUCCESSFUL`
- APK Artifact：`MISEBASE-debug-apk-2157`
- Artifact ID：`15936871967`
- Artifact 压缩包大小：72,192,700 bytes（约 72.2 MB）
- 下载入口：[GitHub Actions APK Artifact](https://github.com/Warwick-Dobromir/MISEBASE/actions/runs/47529353729/artifacts/15936871967)
- 工作流记录：[Android APK Release Run](https://github.com/Warwick-Dobromir/MISEBASE/actions/runs/47529353729)

**签名验证：通过。**

- 实际证书 SHA-256：`5ca41959d9f450cdc851dcb9f052ac9130aaeab71c64062173a699355056af61`
- 与预期原 MISEBASE 签名证书指纹一致。
- 本次构建未更换签名证书。

**Room Schema：** 工作流另行导出 `AVELOR-room-schema-v26`，Artifact ID：`15936309078`。这只证明 Schema 导出任务成功，不等同于数据库迁移验收成功。

注意：Artifact 是 GitHub Actions 产物压缩包，不是已在真实设备安装验证的结论。当前没有本次 APK 的真实手机安装、启动及升级验证记录。

### 4.2 CI 与自动化诊断

<badge color="danger">失败</badge>

- Workflow：ci
- Run ID：`47529353704`
- Job ID：`145704211171`
- 工作流记录：[CI Run](https://github.com/Warwick-Dobromir/MISEBASE/actions/runs/47529353704)

当前失败至少包含以下明确问题：

1. **ktlint 检查失败**
   - `:app:ktlintMainSourceSetCheck`
   - `:core:database:ktlintAndroidTestSourceSetCheck`
   - 涉及 app 历史文件的长行、wildcard import、换行/格式问题，以及 database AndroidTest 文件格式问题。需要区分历史基线问题与本专项引入问题，不能通过删除测试或降低检查标准掩盖。

2. **Domain 测试编译失败**
   - 文件：`core/domain/src/test/kotlin/com/culinary/core/domain/usecase/inventory/StocktakeConfirmTest.kt`
   - 位置：第 111 行
   - 错误：`Unresolved reference 'Piece'`
   - 该错误在本次 CI 的主测试任务和独立诊断任务中均出现。此前已在迁移起始基线发现同类问题；仍需以基线对照确认归属，并作最小修复。

3. **独立库存回归诊断失败**
   - `Inventory archive save persistence regression test`
   - `Three-level archive unit conversion regression test`
   - 当前工作流摘要显示两项失败；需读取对应步骤日志并定位实际断言/编译原因，不能仅凭任务名称推断具体根因。

4. **部分独立诊断通过**
   - Scan module tests and style：通过
   - Core data category regression tests：通过
   - Inventory package conversion test：通过

CI 的失败意味着当前提交尚未取得完整自动化质量门禁通过。APK 工作流与 CI 工作流独立执行；APK 成功不覆盖 CI 失败。

## 五、交付状态矩阵

| 交付项 | 状态 | 说明 |
|---|---|---|
| 迁移备份/恢复核心代码 | 已实施 | 需继续代码审查及专项测试 |
| 图片资产纳入备份与恢复 | 已实施，待验收 | 需验证引用完整性、缺失文件及回滚 |
| DB + 文件联合恢复 | 已实施，待验收 | 需验证中途失败、磁盘空间不足、回滚失败 |
| 本地身份状态清理 | 已实施，待验收 | 需验证凭据不迁移、目标端身份不被覆盖 |
| 恢复中断后的启动恢复 | 待确认/验收 | 必须证明 Room 首次打开前执行恢复检查 |
| 完整 CI | 未通过 | ktlint、Piece 编译错误及库存诊断失败 |
| 独立 APK 构建 | 已通过 | Debug APK 已产出 |
| 原签名证书一致性 | 已通过 | SHA-256 指纹一致 |
| Room Schema v26 导出 | 已通过 | 仅为产物导出，不代表迁移验证 |
| 真实设备安装/启动 | 未验证 | 当前无设备验收证据 |
| MISEBASE → AVELOR-DEV 环境隔离 | 未验收 | 需核对后端环境、安装标识、会话与身份状态 |
| 正式数据迁移 | 未执行 | 未授权、未执行 |
| 迁移后数据完整性验收 | 未执行 | 需在后续明确授权及安全条件满足后执行 |

## 六、尚需完成的关键验收

后续工作应按以下顺序完成，不应跳过质量门槛：

1. 修复并复验 CI：先处理 `Piece` 测试编译错误、库存回归诊断失败，再处理 ktlint；纯格式修复不得改变业务行为，不得删除测试或降低规则。
2. 完成迁移专项代码审查：覆盖 ZIP entry 与路径安全、文件大小/总量限制、hash/CRC、Manifest v1/v2 兼容、PARTIAL 二次确认、数据库表计数及 Schema 对应关系。
3. 完成联合恢复故障测试：验证数据库已替换但图片尚未安装时中断、回滚失败、备份缺失、磁盘空间不足、进程被杀及重启恢复。
4. 验证启动恢复时序：确认恢复检查在 Room 首次打开之前执行；核对 DB Journal 与 Bundle Journal 状态的一致性。
5. 验证身份与环境隔离：不迁移本地认证凭据、Token、活动会话；不覆盖目标端 install ID；确认目标后端环境与身份状态安全。
6. 盘点全部业务持久文件：确认图片之外的文件资产是否存在，逐项决定归档范围，不能只因图片已接入就认定文件迁移完整。
7. 完成真实设备安装/启动和升级验证。
8. 在单独授权后，制定只读源数据检查、备份校验、目标环境预检、正式导入、导入后计数/hash 对账及失败回退方案。未满足前述条件前，不执行正式数据迁移。

## 七、执行边界与保护要求

- 继续仅在 `MISEBASE/main` 工作；不创建开发分支，不复制仓库。
- 不修改 `AVELOR-DEV`。
- 不擅自升级应用版本，不修改 applicationId、签名证书、自动更新机制。
- CI 与 APK 构建保持独立；CI 失败时仍应独立尝试 APK 构建。
- 不删除测试、不降低质量门禁，不以“构建成功”替代功能验收。
- 未经单独授权，不执行真实数据导出、导入或迁移。
- 每次更新主分支前重新读取 HEAD，并以 expected SHA 防止覆盖并发提交。

## 八、交付结论

截至本报告基线提交：

- **工程产物：** 已成功构建并上传 APK，原签名证书校验通过。
- **迁移实现：** 核心代码已进入实施阶段，但仍需完成专项代码审查与故障场景验收。
- **自动化质量：** CI 未通过，当前不能视为工程质量门禁完成。
- **真实迁移：** 尚未执行，未对 AVELOR-DEV 写入任何正式迁移数据。

因此，本阶段状态应记录为：

**“迁移核心代码已实施；APK 构建与签名验证通过；CI 失败待修复；迁移专项验收未完成；正式数据迁移未执行。”**

本文件仅记录截至上述提交和对应 Actions 运行的事实。后续代码或工作流变化应更新本报告，不得沿用过期状态。
