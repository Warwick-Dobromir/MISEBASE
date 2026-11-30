# CULINARY 文档索引

**文档编号**：GOV-INDEX
**版本**：`0.36.0`
**状态**：`Review`
**日期**：2026-11-05
**维护人**：首席架构师 / 技术负责人

---

## 1. 交付物总表

任务书要求 17 项交付物。本索引把它们映射到可维护的文档文件；其中“ER 图 + 数据字典”拆为两份文件，因此实际文件数为 18，但交付物仍为 17 项。

| # | 交付物 | 文档 | 版本 | 状态 | 主要读者 |
|---|---|---|---|---|---|
| 1 | 产品需求基线 | [P01 产品需求基线](../01-product/P01-PRODUCT-BASELINE.md) | 0.1.1 | Superseded（§4.2/§6.2 部分） | 产品、架构、测试 |
| 2 | 已确认需求与待确认事项清单 | [P02 需求与待确认清单](../01-product/P02-REQUIREMENTS-OPEN-ITEMS.md) | 0.1.0 | Review | 产品、架构 |
| 3 | 技术选型对比与最终决策 | [A01 技术选型](../02-architecture/A01-TECH-STACK-DECISION.md) | 0.1.0 | Review | 架构、开发 |
| 4 | 软件整体架构设计书 | [A02 整体架构](../02-architecture/A02-SYSTEM-ARCHITECTURE.md) | 0.1.0 | Review | 全体 |
| 5 | 模块职责与依赖关系说明 | [A03 模块与依赖](../02-architecture/A03-MODULE-DEPENDENCIES.md) | 0.1.0 | Review | 开发 |
| 6 | 核心业务流程设计 | [A04 业务流程](../02-architecture/A04-BUSINESS-FLOWS.md) | 0.1.0 | Review | 产品、开发、测试 |
| 7 | 数据库 ER 图与数据字典 | [A05 ER 图](../02-architecture/A05-DATA-MODEL-ER.md) + [A06 数据字典](../02-architecture/A06-DATA-DICTIONARY.md) | 0.1.0 | Review | 开发、测试 |
| 8 | 数据版本与迁移设计 | [A07 版本与迁移](../02-architecture/A07-VERSIONING-MIGRATION.md) | 0.1.0 | Review | 开发、测试 |
| 9 | 代码规范与工程目录规范 | [E01 代码与目录规范](../03-engineering/E01-CODE-DIRECTORY-STANDARDS.md) | 0.1.0 | Review | 开发 |
| 10 | 数据库并发与事务安全方案 | [E02 并发与事务](../03-engineering/E02-DATABASE-CONCURRENCY.md) | 0.1.0 | Review | 开发、测试 |
| 11 | 异常处理与日志规范 | [E03 异常与日志](../03-engineering/E03-ERROR-LOGGING.md) | 0.1.0 | Review | 开发 |
| 12 | 代码回档与版本管理方案 | [E04 Git 与回档](../03-engineering/E04-GIT-ROLLBACK.md) | 0.1.0 | Review | 开发 |
| 13 | 数据备份与恢复方案 | [E05 备份与恢复](../03-engineering/E05-BACKUP-RESTORE.md) | 0.1.0 | Review | 开发、测试 |
| 14 | 自动化测试与验收标准 | [E06 测试与验收](../03-engineering/E06-TESTING-ACCEPTANCE.md) | 0.1.0 | Review | 开发、测试 |
| 15 | 框架搭建实施顺序 | [R01 框架实施顺序](../04-readiness/R01-FRAMEWORK-SEQUENCE.md) | 0.1.0 | Review | 开发 |
| 16 | 开发环境与依赖清单 | [R02 环境与依赖](../04-readiness/R02-ENVIRONMENT-DEPENDENCIES.md) | 0.1.0 | Review | 开发 |
| 17 | 框架制作前置检查清单 | [R03 前置检查清单](../04-readiness/R03-PREFLIGHT-CHECKLIST.md) | 0.1.0 | Review | 项目负责人 |
| — | 框架制作启动报告 | [R04 启动报告](../04-readiness/R04-FRAMEWORK-START-REPORT.md) | 0.1.0 | Review | 项目负责人 |
| 附 | 依赖兼容性验证 | [V01 技术验证](../04-readiness/V01-DEPENDENCY-VALIDATION.md) | 0.1.0 | Review | 开发 |

## 2. 治理与决策文件

| 文档 | 用途 |
|---|---|
| [交付清单与校验记录](DELIVERY-MANIFEST.md) | 17 项交付物、SHA-256、完整性检查与开工门禁快照 |
| [决策登记册](DECISION-REGISTER.md) | 所有需要签收的架构/产品决策，含默认值与影响 |
| [A03A 模块拆分审查提案](../02-architecture/A03A-MODULE-DECOMPOSITION-REVIEW.md) | G2 的 15 模块历史；MISEBASE 13 模块目标见 §13 与 MB-D-003 |
| [G1 最终复核包](../04-readiness/G1-REVIEW-PACKET.md) | D-004/D-011/G5 证据汇总与签收选项 |
| [E05 修订复核包](../03-engineering/E05-REVISION-REVIEW.md) | E05 0.4.0 五项修订、哈希结构、journal 与测试 |
| [G1 归档核验与 G2 准入报告](../04-readiness/G1-ARCHIVE-AUDIT.md) | 17 份文档、ER/字典、技术栈、并发、备份、测试、环境的 8 项核验 |
| [R08 G1 最终定点修订报告](../04-readiness/R08-FINAL-REVISION-REPORT.md) | R01 0.2.2、七项 PROPOSED 门禁、状态统一（历史） |
| [R09 G1→G2 最终交接说明](../04-readiness/R09-G1-TO-G2-HANDOFF.md) | 项目定位、G1 签收、15 模块、技术栈、待办决策、G2 范围与前置条件 |
| [D012 Hilt 补充材料](../04-readiness/D012-HILT-SUPPLEMENT.md) | D-012 多模块聚合、运行期注入、依赖路由、不兼容边界、坐标迁移证据 |
| [R10 G2 阶段 1 授权记录](../04-readiness/R10-G2-START-AUTHORIZATION.md) | D-012 接受、G2 授权范围、Git 基线与退出条件 |
| [R11 G2 阶段 1 完成报告](../04-readiness/R11-G2-STAGE1-REPORT.md) | 15 模块骨架、构建/质量/安装实测、偏差与遗留 |
| [R12 G2 阶段 2 完成报告](../04-readiness/R12-G2-STAGE2-REPORT.md) | 核心契约、领域规则、24 个 JVM 测试、D-005 边界 |
| [R13 G2 阶段 3 完成报告](../04-readiness/R13-G2-STAGE3-REPORT.md) | Room v1 31 表、约束与触发器、77 例测试、快照/计划删除策略、迁移阻塞项 |
| [R14 G2 阶段 4 完成报告](../04-readiness/R14-G2-STAGE4-REPORT.md) | 数据层、事务协调、图片存储、E05 备份/恢复骨架、34 例测试 |
| [R15 G2 阶段 5 完成报告](../04-readiness/R15-G2-STAGE5-REPORT.md) | 平台调度/权限/SAF/扫码解码、19 例测试、设备验证延后 |
| [R16 G2 阶段 6 完成报告](../04-readiness/R16-G2-STAGE6-REPORT.md) | 导航、启动门禁/恢复、崩溃日志、调试入口、设备证据 |
| [R17 G2 阶段 7 完成报告](../04-readiness/R17-G2-STAGE7-REPORT.md) | 食材 CRUD 全链路、设备 E2E、167 例测试 |
| [R18 G2 阶段 8 完成报告](../04-readiness/R18-G2-STAGE8-REPORT.md) | 算法验证：展开/汇总/缺口/快照、200 节点基准 |
| [R19 G2 阶段 9 完成报告](../04-readiness/R19-G2-STAGE9-REPORT.md) | 质量门禁：CI、迁移、R8、恢复演练、离线、基线 |
| [ADR-001 原生 Android](../adr/ADR-001-NATIVE-ANDROID.md) | 平台与 UI 技术栈 |
| [ADR-002 Room/SQLite](../adr/ADR-002-ROOM-SQLITE.md) | 本地数据库与数据访问 |
| [ADR-003 分层模块化](../adr/ADR-003-LAYERED-MODULES.md) | 分层、模块边界与依赖规则 |
| [ADR-004 版本与快照](../adr/ADR-004-VERSIONING-SNAPSHOT.md) | 配方版本、计划快照、历史不可变 |
| [ADR-005 单位换算](../adr/ADR-005-UNIT-CONVERSION.md) | 单位维度与“禁止无依据换算” |
| [ADR-006 库存台账](../adr/ADR-006-INVENTORY-LEDGER.md) | 批次、预留、流水、不可直接改数 |
| [ADR-007 备份格式](../adr/ADR-007-BACKUP-FORMAT.md) | 备份容器、校验、恢复与迁移 |
| [ADR-008 Hilt](../adr/ADR-008-HILT.md) | 依赖注入 |
| [ADR-009 扫码方案](../adr/ADR-009-BARCODE-SCANNING.md) | CameraX + ML Kit，本地优先 |
| [ADR-010 暂不做同步](../adr/ADR-010-NO-SYNC-YET.md) | 历史决策；云身份与员工协作范围已由 ADR-011 局部取代 |
| [ADR-011 在线身份与员工协作](../adr/ADR-011-IDENTITY-ORGANIZATION-CHAT.md) | 首次在线初始化、管理员邀请制、多门店/多岗位、离线授权与聊天 outbox |
| [A-G2-001 G2 收档文件](A-G2-001-G2-ARCHIVE.md) | G2 基线、验收证据与遗留；§14 Errata 更正测试数 188→197 |
| [MB-DECISIONS 决策登记册](../05-handover/MB-S0-07-DECISION-REGISTER.md) | MISEBASE 18 项决策；13 项 ACCEPTED、5 项 PROPOSED；G2-S1 测试口径 |

### 2.1 MISEBASE Stage 1 文档（2026-11-04）

| 文档 | 用途 |
|---|---|
| [MB-S1-01 执行报告](../06-stage1/MB-S1-01-EXECUTION-REPORT.md) | Stage 1 目标、变更、测试、构建、Git、风险、未决 |
| [MB-S1-02 模块调整](../06-stage1/MB-S1-02-MODULE-ADJUSTMENT.md) | 15→13 前后清单、依赖图、构建与回档 |
| [MB-S1-03 依赖检查](../06-stage1/MB-S1-03-DEPENDENCY-CHECK.md) | 配置化检查、源码 import 扫描、拓扑排序、违规注入 |
| [MB-S1-04 休眠表](../06-stage1/MB-S1-04-DORMANT-TABLES.md) | 11 表 DORMANT 清单、引用扫描、禁止规则 |
| [MB-S1-05 迁移准备物](../06-stage1/MB-S1-05-MIGRATION-READINESS.md) | 迁移规范、测试模板、备份/回滚验证、回档点；未实施 |
| [MB-S1-06 备份缺口分析](../06-stage1/MB-S1-06-BACKUP-GAP-ANALYSIS.md) | S0-R-02/R-10/R-11 测试缺口、修复方案、验证方案 |
| [MB-S1-07 UI 隔离基础](../06-stage1/MB-S1-07-UI-ISOLATION.md) | Compose/ViewModel/Domain/Data 分层约束；未开发页面 |
| [MB-S1-08 文档修正记录](../06-stage1/MB-S1-08-DOC-CORRECTIONS.md) | MB-D-018 修正项与历史正文不变证明 |
| [MB-S1-09 审查回执](../06-stage1/MB-S1-09-REVIEW-RECEIPT.md) | 导航边界、实际起点、diff/status、仪器化测试与备份状态补记 |
| [MB-S1-10 Stage 1 关闭记录](../06-stage1/MB-S1-10-STAGE1-CLOSE-RECORD.md) | 审查通过、关闭前 HEAD、决策状态、关闭标签与未决事项 |

### 2.2 MISEBASE Stage 2 文档（2026-11-04，Stage 2 CLOSED）

| 文档 | 用途 |
|---|---|
| [MB-S2-01 执行报告](../07-stage2/MB-S2-01-EXECUTION-REPORT.md) | 前置检查、领域模型、规则、Repository、测试、Git、风险；状态 `CLOSED` |
| [MB-S2-02 领域模型说明](../07-stage2/MB-S2-02-DOMAIN-MODEL.md) | 值对象、档案/版本、草稿、库存、需求/缺口、计算记录与 Schema 差距 |
| [MB-S2-03 规则与测试矩阵](../07-stage2/MB-S2-03-RULES-TEST-MATRIX.md) | 每条规则到测试类/用例的映射；264 例 / 0 失败 |
| [MB-S2-04 Repository 契约](../07-stage2/MB-S2-04-REPOSITORY-CONTRACTS.md) | 端口、实现、DAO 增量、fake、契约测试、事务边界 |
| [MB-S2-05 决策映射](../07-stage2/MB-S2-05-DECISION-MAPPING.md) | MB-D-013/014/015/016/017 的落地与 Schema 变更请求 |
| [MB-S2-06 关闭记录](../07-stage2/MB-S2-06-STAGE2-CLOSE-RECORD.md) | 审查结论（有条件通过）、关闭前 HEAD、Schema 请求、关闭标签与未决事项 |

### 2.3 设计与 Schema 变更（2026-11-04）

| 文档 | 用途 |
|---|---|
| [UI 设计书 2.0.0](../design/MISEBASE-UI-DESIGN-SPEC.md) | Editorial Minimalism + Swiss（MB-D-008 Rev.2）；N3 导航不变；色彩/字体/间距/图标/组件与页面骨架基线 |
| [MB-SC-00 Schema 变更授权](../08-schema-change/MB-SC-00-AUTHORIZATION.md) | 授权独立 Schema 变更任务；两项变更合并、执行顺序与工程边界；已由 MB-SC-01～07 实施，报告 `Review` |
| [MB-SC-01 迁移方案](../08-schema-change/MB-SC-01-MIGRATION-PLAN.md) | v1→v2 表、列、约束、索引、外键、影响范围、迁移算法与回滚边界 |
| [MB-SC-02 迁移测试记录](../08-schema-change/MB-SC-02-MIGRATION-TEST-RECORD.md) | JVM 空库/真实数据迁移、完整性、休眠表、androidTest 编译状态 |
| [MB-SC-03 备份恢复验证](../08-schema-change/MB-SC-03-BACKUP-RESTORE-VERIFICATION.md) | 既有备份接口生成 v2 归档 → 校验 → 恢复 → 数据读取；无实现变更 |
| [MB-SC-04 回滚验证](../08-schema-change/MB-SC-04-ROLLBACK-VERIFICATION.md) | 仅支持备份恢复、不支持原地降级；v1 备份恢复与重新迁移验证 |
| [MB-SC-05 DTO/Mapper/Repository](../08-schema-change/MB-SC-05-DTO-MAPPER-REPOSITORY.md) | `servings` 映射、计算记录 Room 实现、契约语义与未做事项 |
| [MB-SC-06 执行报告](../08-schema-change/MB-SC-06-EXECUTION-REPORT.md) | Schema v2 执行摘要、测试/构建、Git、风险与审查条件；状态 `CLOSED`（有条件通过） |
| [MB-SC-07 休眠表证明](../08-schema-change/MB-SC-07-DORMANT-TABLES-PROOF.md) | 11 张表结构前后一致、索引重建、0 处新业务引用与旧脚本误报 |
| [MB-SC-CLOSE-001 关闭记录](../08-schema-change/MB-SC-CLOSE-001-SCHEMA-CHANGE-CLOSURE.md) | Schema 变更有条件通过、关闭 HEAD/标签、保留项与不进入 Stage 3 声明 |

### 2.4 MISEBASE Stage 3 文档（2026-11-04，状态 Review）

| 文档 | 用途 |
|---|---|
| [MB-S3-01 执行报告](../09-stage3/MB-S3-01-EXECUTION-REPORT.md) | 前置检查、设计系统、导航、三库、SAUCE 映射、事务、测试、Git、风险；状态 `Review` |
| [MB-S3-02 档案库页面说明](../09-stage3/MB-S3-02-ARCHIVE-PAGES.md) | 酱汁/食材/菜谱页面、路由、状态、版本与已知限制 |
| [MB-S3-03 测试矩阵](../09-stage3/MB-S3-03-TEST-MATRIX.md) | 344 例 / 0 失败；新增套件与需求覆盖映射 |
| [MB-S3-04 决策映射](../09-stage3/MB-S3-04-DECISION-MAPPING.md) | MB-D-008/009/013/015 落地；6 项 PROPOSED 边界 |
| [MB-S3-05 设计系统](../09-stage3/MB-S3-05-DESIGN-SYSTEM.md) | 色彩、字阶、间距、圆角、组件、图标与测试 |
| [MB-S3-06 导航结构](../09-stage3/MB-S3-06-NAVIGATION.md) | N1 五入口、顶栏设置、路由、占位与测试 |
| [MB-S3-07 事务边界](../09-stage3/MB-S3-07-REPOSITORY-TRANSACTION-BOUNDARY.md) | 写用例清单、Repository 片段、失败语义与测试 |
| [MB-S3-08 SAUCE 映射](../09-stage3/MB-S3-08-SAUCE-MAPPING.md) | 从 `CUL-REP-004` 到固定酱汁版本；未改表结构 |
| [MB-S3-09 检查点回执](../09-stage3/MB-S3-09-CHECKPOINT-RECEIPT.md) | Stage 3 检查点标签对象哈希与解析提交 |
| [MB-S3-CLOSE-001 关闭记录](../09-stage3/MB-S3-CLOSE-001-STAGE3-CLOSE-RECORD.md) | Stage 3 有条件通过、关闭 HEAD、关闭/Stage 4 起点标签、7 项保留项；不进入 Stage 4 |

### 2.4A MISEBASE Stage 4 文档（2026-11-05，状态 CLOSED）

| 文档 | 用途 |
|---|---|
| [MB-S4-01 执行报告](../11-stage4/MB-S4-01-EXECUTION-REPORT.md) | 前置检查、库存、需求/采购/记录、酱汁展开、编辑器保护、导航、测试、Git、风险；状态 `CLOSED`（有条件通过） |
| [MB-S4-02 库存页面说明](../11-stage4/MB-S4-02-INVENTORY-PAGES.md) | 总览/详情/入库/出库/调整/流水路由、字段、状态与限制 |
| [MB-S4-03 需求汇总与缺口](../11-stage4/MB-S4-03-REQUIREMENT-GAP.md) | 份数缩放、汇总、可用库存、必需/可选缺口 |
| [MB-S4-04 采购清单](../11-stage4/MB-S4-04-PURCHASE-LIST.md) | 即时计算、不落采购单表、稳定排序、CSV |
| [MB-S4-05 计算记录业务接线](../11-stage4/MB-S4-05-CALCULATION-RECORD.md) | 确认时写入、不可变、payload hash、回放、事务 |
| [MB-S4-06 酱汁图展开](../11-stage4/MB-S4-06-SAUCE-EXPANSION.md) | 递归、循环、缺失、可选、单位与测试 |
| [MB-S4-07 编辑器组成行限制](../11-stage4/MB-S4-07-EDITOR-COMPONENT-LIMITS.md) | 子菜谱/子酱汁行只读保留与回写 |
| [MB-S4-08 测试矩阵](../11-stage4/MB-S4-08-TEST-MATRIX.md) | 416 唯一用例 / 0 失败；新增套件与需求覆盖；状态 `CLOSED` |
| [MB-S4-09 决策映射](../11-stage4/MB-S4-09-DECISION-MAPPING.md) | MB-D-014/015/016/017 落地；5 项 PROPOSED 边界 |
| [MB-S4-10 检查点回执](../11-stage4/MB-S4-10-CHECKPOINT-RECEIPT.md) | Stage 4 检查点标签对象哈希与解析提交 |
| [MB-S4-CLOSE-001 关闭记录](../11-stage4/MB-S4-CLOSE-RECORD.md) | 有条件通过、关闭提交/标签、保留项、S0-04 风险更新、Stage 5 前置与停止声明 |

### 2.4B Stage 5 前置签收文档（2026-11-05）

| 文档 | 用途 |
|---|---|
| [MB-DECISION-SIGN-003 授权记录](../12-stage5/MB-D-004-011-AUTHORIZATION.md) | MB-D-004（新建 `feature:scan`，Stage 5 起 14 模块）与 MB-D-011（真机最低标准/记录要求）签收；与 MB-D-003/009/007 一致性；不构成 Stage 5 开发或真机测试授权 |

### 2.4C MISEBASE Stage 5 文档（2026-11-05，状态 CLOSED）

| 文档 | 用途 |
|---|---|
| [MB-S5-01 执行报告](../12-stage5/MB-S5-01-EXECUTION-REPORT.md) | 前置检查、模块 13→14、识别核心/去抖、扫码页面、导入确认与事件级幂等、入口切换、审查结论、测试（817/514/0）、Git、风险；状态 `CLOSED` |
| [MB-S5-02 真机验证记录](../12-stage5/MB-S5-02-DEVICE-VERIFICATION.md) | vivo V2429A / Android 16 / API 36；设备、权限三态、条码与二维码解码、连续/重复识别、异常与结论；10 张截图 |
| [MB-S5-03 扫码页面说明](../12-stage5/MB-S5-03-SCAN-PAGES.md) | 页面结构、权限状态机、扫描框/手电筒/返回、去抖与一次性消费、手工输入兜底 |
| [MB-S5-04 识别接口与导入确认](../12-stage5/MB-S5-04-IMPORT-CONTRACT.md) | `core:domain` 端口、products/inventory 实现、事务边界与明确补偿、幂等键、错误文案、未决 |
| [MB-S5-05 测试矩阵](../12-stage5/MB-S5-05-TEST-MATRIX.md) | 514 唯一 / 817 执行 / 0 失败；Stage 5 首轮 +87、MB-S5-002 再 +11；需求覆盖与未覆盖项 |
| [MB-S5-06 决策映射](../12-stage5/MB-S5-06-DECISION-MAPPING.md) | MB-D-004 / MB-D-011 落地证据；MB-D-006/010/012 仍 PROPOSED 的边界；禁止项自查 |
| [MB-S5-07 检查点回执](../12-stage5/MB-S5-07-CHECKPOINT-RECEIPT.md) | `checkpoint/misebase-stage5-20261105` 对象哈希 `42e417f`、解析提交 `0184a14` 与变更范围 |
| [MB-S5-08 重复入库修正](../12-stage5/MB-S5-08-IDEMPOTENCY-FIX.md) | MB-S5-002：事件级幂等键 `scan-import:<条码>:<operation_id>`、修改文件、7 场景测试、真机重复入库与连点证据、回归与风险 |
| [MB-S5-CLOSE-001 关闭记录](../12-stage5/MB-S5-CLOSE-RECORD.md) | 审查结论（通过）、关闭前 HEAD、关闭提交与两个标签、保留项（R1 已修复 / F1–F4）、Stage 6 前置（MB-D-006/010/012）；状态 `CLOSED` |
| [真机截图证据](../12-stage5/evidence/) | 相机预览、手电筒、权限说明/拒绝、相机识别、手工输入、确认页、导入结果、重复拦截、第二码、再次入库与连点 |

### 2.5 备份一致性授权（2026-11-04）

| 文档 | 用途 |
|---|---|
| [MB-D-007 授权与 Stage 4 前置条件](../10-backup/MB-D-007-AUTHORIZATION.md) | MB-D-007 签收（ACCEPTED）、六项技术事项、验收要求、Stage 4 启动条件、工程原则与边界；修复实施见 MB-BK-001/002 |

### 2.6 备份一致性修复（MB-BK-001，2026-11-04）

| 文档 | 用途 |
|---|---|
| [MB-BK-001 执行报告](../10-backup/MB-BK-001-EXECUTION-REPORT.md) | 六项技术事项、前置检查、测试/构建、Git、风险、未决与停止声明；状态 `CLOSED` |
| [MB-BK-001 设计说明](../10-backup/MB-BK-001-BACKUP-CONSISTENCY-DESIGN.md) | 写屏障、WAL checkpoint、Worker 返回语义、恢复原子性、测试矩阵 |
| [MB-BK-001 WAL 验证](../10-backup/MB-BK-001-WAL-VERIFICATION.md) | checkpoint 时机/结果、WAL 未 checkpoint 事务、恢复完整性证据 |
| [MB-BK-001 Worker 记录](../10-backup/MB-BK-001-WORKER-TEST-RECORD.md) | 返回语义、单测、取消清理、Scheduler→Worker 集成 |
| [MB-BK-001 一致性验证](../10-backup/MB-BK-001-CONSISTENCY-VERIFICATION.md) | 备份→校验→恢复→读取、并发写单一逻辑时点 |
| [MB-BK-001 失败与回滚](../10-backup/MB-BK-001-FAILURE-ROLLBACK.md) | 备份失败、取消、恢复回滚、`RECOVERY_REQUIRED` |
| [MB-BK-001 检查点回执](../10-backup/MB-BK-001-CHECKPOINT-RECEIPT.md) | 检查点标签对象哈希与解析提交 |

### 2.7 Schema 版本阻断修复（MB-BK-002，2026-11-04）

| 文档 | 用途 |
|---|---|
| [MB-BK-002 修复报告](../10-backup/MB-BK-002-STARTUP-SCHEMA-FIX.md) | `EXPECTED_SCHEMA_VERSION` 2 对齐、持久化 v2/v1 迁移/ v3 拒绝测试、全量结果与新检查点；状态 `CLOSED` |
| [MB-BK-002 检查点回执](../10-backup/MB-BK-002-CHECKPOINT-RECEIPT.md) | 新检查点标签对象哈希、解析提交与旧标签未移动证明 |
| [MB-BK-001 执行报告（统计更正）](../10-backup/MB-BK-001-EXECUTION-REPORT.md) | 唯一用例口径 344 → 374；本修复后为 376 |

### 2.8 MB-D-007 关闭记录（2026-11-04）

| 文档 | 用途 |
|---|---|
| [MB-D-007 关闭记录](../10-backup/MB-D-007-CLOSE-RECORD.md) | 审查通过、六项完成摘要、Schema 版本阻断修复、612/376/0 证据、v2 检查点、风险、保留项与 Stage 4 启动条件 |
| [S0-05 负责人签收清单](../05-handover/S0-05-OWNER-SIGNOFF.md) | MB-D-007 更新为 `CLOSED`；Stage 4 强制前置已满足 |
| [MB-S0-07 决策登记册](../05-handover/MB-S0-07-DECISION-REGISTER.md) | MB-D-007 状态 `CLOSED`；签收记录补记关闭结论 |

### 2.9 独立首页 MB-HOME-001（2026-11-05）

| 文档 | 用途 |
|---|---|
| [MB-HOME-001 执行与验收报告](../13-home/MB-HOME-001-EXECUTION-REPORT.md) | 独立首页实现、数据来源映射、Token 迁移、测试与真机截图；导航部分为 N1 历史状态（已由 MB-HOME-002 取代） |
| [首页真机截图（历史 N1）](../13-home/MB-HOME-001-device-home.png) | MB-HOME-001 的 N1 底栏截图，保留为历史证据 |
| [暗色冒烟截图（历史 N1）](../13-home/MB-HOME-001-device-home-dark.png) | 同一真实数据的暗色主题冒烟截图（历史） |
| [首页 UI 层级导出（历史 N1）](../13-home/MB-HOME-001-uiautomator.xml) | MB-HOME-001 的 uiautomator 文本树，历史证据 |

### 2.10 导航重构 MB-HOME-002（2026-11-05）

| 文档 | 用途 |
|---|---|
| [MB-HOME-002 决策记录](../13-home/MB-HOME-002-DECISIONS.md) | 香槟金正式批准（MB-D-008 Rev.1）与 N3 导航（MB-D-009 Rev.2）；设置入底栏、知识库聚合、扫码凸起 |
| [MB-HOME-002 执行报告](../13-home/MB-HOME-002-EXECUTION-REPORT.md) | N3 实现、知识库 Tab、底栏自定义、文件清单、测试与真机截图；状态 `Review` |
| [MB-HOME-002 首页截图](../13-home/MB-HOME-002-device-home.png) | N3 首页，展示中央凸起扫码按钮与五项底栏 |
| [MB-HOME-002 知识库截图](../13-home/MB-HOME-002-device-library.png) | 知识库聚合页，展示酱汁/食材/菜谱 Tab 与真实食材列表 |
| [MB-HOME-002 知识库食材 Tab](../13-home/MB-HOME-002-device-library-ingredients.png) | 切换到食材 Tab 的真实数据截图 |
| [MB-HOME-002 暗色冒烟](../13-home/MB-HOME-002-device-home-dark.png) | N3 底栏与首页的暗色主题冒烟截图 |
| [MB-HOME-002 N3 UI 层级](../13-home/MB-HOME-002-uiautomator.xml) | N3 底栏与知识库页的 uiautomator 文本树 |

### 2.11 首页与导航最终关闭（MB-HOME-CLOSE-001，2026-11-05）

| 文档 | 用途 |
|---|---|
| [MB-HOME-CLOSE-001 关闭记录](../13-home/MB-HOME-CLOSE-RECORD.md) | 审查通过、关闭前 HEAD/status、关闭提交、关闭标签、Stage 6 起点标签冲突与旧标签未移动证据；状态 `CLOSED` |

### 2.12 全局视觉系统重建 MB-UI-001（2026-11-05）

| 文档 | 用途 |
|---|---|
| [MB-UI-001 执行报告](../16-ui/MB-UI-001-EXECUTION-REPORT.md) | Design System 重建、全页面统一、第三方资源评估、构建/测试、21 张截图、遗留问题；状态 `Review` |
| [MB-UI-001 视觉证据](../16-ui/evidence/) | 首页/知识库/三库列表详情编辑/库存/扫码/设置/暗色/1.3× 字体共 21 张 |
| [UI 设计书 2.0.0 §23](../design/MISEBASE-UI-DESIGN-SPEC.md) | 最终色彩令牌（含对比度）、字体、间距、圆角、图标、组件与导航规范 |

### 2.12 Stage 6 最终发布与交付（MB-S6-001，2026-11-05，状态 `Review`）

| 文档 | 用途 |
|---|---|
| [MB-S6-01 执行报告](../14-stage6/MB-S6-01-EXECUTION-REPORT.md) | 发布结论、决策签收、允许范围符合性、版本/包名、测试汇总、真机结果、交付物与指纹、风险与复核 |
| [MB-S6-02 桌面图标设计](../14-stage6/MB-S6-02-APP-ICON.md) | 自适应图标设计、几何/色值、资源清单、生成脚本、方案对比、真机桌面截图 |
| [MB-S6-03 发布签名与 Keystore](../14-stage6/MB-S6-03-RELEASE-SIGNING.md) | keystore 路径/指纹/备份、`local.properties` 键、签名验证、仓库清洁性与风险 |
| [MB-S6-04 升级与数据安全验证](../14-stage6/MB-S6-04-UPGRADE-DATA-SAFETY.md) | 升级前 SQLite 快照、`install -r` 结果、升级前后对比、签名不匹配对照实验 |
| [MB-S6-06 全量测试结果清单](../14-stage6/MB-S6-06-TEST-RESULTS.md) | 857 执行 / 540 唯一 / 0 失败，按模块与测试类的结果清单、真机用例清单 |
| [发布构建指南](../14-stage6/RELEASE-BUILD-GUIDE.md) | 环境要求、签名恢复、单命令发布、换机复现、常见问题 |
| [图标真机桌面](../14-stage6/evidence/icon-01-launcher-home.png) | 桌面圆形遮罩下的 MISEBASE 图标 |
| [升级前后截图](../14-stage6/evidence/upgrade-01-before-home.png) | 升级前首页（另见 03/04/05/06/07 同目录） |

### 2.13 设置页补全（MB-S6-002，2026-11-05，状态 `Review`）

| 文档 | 用途 |
|---|---|
| [MB-S6-002 执行报告](../15-settings/MB-S6-002-EXECUTION-REPORT.md) | 备份/恢复/诊断/关于四区块、SAF 接线、恢复重启、模拟器用例、测试与 APK 交付 |
| [设置主页面](../15-settings/settings-01-main.png) | 四个区块全貌 |
| [备份成功](../15-settings/settings-02-backup-done.png) | 真实 ZIP 落盘与结果回显 |
| [恢复确认](../15-settings/settings-03-restore-confirm.png) | 高危确认弹窗（覆盖范围 / 重启 / 不可撤销） |
| [恢复完成](../15-settings/settings-04-restore-restart.png) | 恢复成功与重启提示 |
| [诊断与关于](../15-settings/settings-05-diag-about.png) | 版本、schema v2、数据库大小、设备、开源许可入口 |
| [开源许可](../15-settings/settings-06-licenses.png) | 离线内置许可清单 |

## 3. 图表

| 文件 | 内容 |
|---|---|
| [system-architecture.mmd](../diagrams/system-architecture.mmd) | 分层与模块依赖 |
| [er-model.mmd](../diagrams/er-model.mmd) | 核心实体关系 |
| [recipe-plan-flow.mmd](../diagrams/recipe-plan-flow.mmd) | 配方展开到采购的流程 |

图表使用 Mermaid；可在 GitHub、Android Studio Markdown 插件或 VS Code 中直接渲染。

## 4. 阅读路径建议

### 项目负责人签收路径

`R04 启动报告 → DECISION-REGISTER → P02 待确认清单 → R03 前置检查`

### 开发人员上手路径

`P01 产品基线 → A02 整体架构 → A03 模块依赖 → A06 数据字典 → E01 目录规范 → R01 实施顺序`

### 测试人员上手路径

`P01 产品基线 → A04 业务流程 → E06 测试与验收 → E02 并发 → E05 备份恢复`

## 5. 文档维护规则

1. 每份文档顶部必须有：编号、版本、状态、日期、负责人。
2. 修改文档必须更新“变更记录”表；影响架构的修改必须新增 ADR。
3. `Approved` 只能由项目负责人签收；AI 或开发者不得自行把 `Review` 改为 `Approved`。
4. 文档中的“待确认”不得在实现时被静默解释为“已确认”；实现必须引用决策编号。
5. 架构基线版本与 App 版本、数据库 schema 版本、备份格式版本是四个独立版本号，不得混用。

## 6. 变更记录

| 版本 | 日期 | 变更 | 作者 |
|---|---|---|---|
| 0.6.0 | 2026-11-04 | 建立文档索引与交付物映射 | 架构组 |
| 0.7.0 | 2026-11-04 | 补 D012-SUP-01、R10、R11（D-012 接受与 G2 阶段 1） | 工程组 |
| 0.8.0 | 2026-11-04 | 补 R12（G2 阶段 2 核心契约） | 工程组 |
| 0.9.0 | 2026-11-04 | 补 R13（G2 阶段 3 数据库 v1） | 工程组 |
| 0.10.0 | 2026-11-04 | 补 R14（G2 阶段 4 数据层） | 工程组 |
| 0.11.0 | 2026-11-04 | 补 R15（G2 阶段 5 平台能力） | 工程组 |
| 0.12.0 | 2026-11-04 | 补 R16（G2 阶段 6 应用外壳） | 工程组 |
| 0.13.0 | 2026-11-04 | 补 R17（G2 阶段 7 食材纵向切片） | 工程组 |
| 0.14.0 | 2026-11-04 | 补 R18（G2 阶段 8 算法验证） | 工程组 |
| 0.15.0 | 2026-11-04 | 补 R19（G2 阶段 9 质量门禁） | 工程组 |
| 0.22.0 | 2026-11-04 | 补 MB-S3-01～09（Stage 3 三大档案库，状态 Review） | 接管工程组 |
| 0.23.0 | 2026-11-04 | MB-S3-CLOSE-001：Stage 3 有条件通过并关闭；补关闭/Stage 4 起点标签与保留项 | 接管工程组 |
| 0.23.1 | 2026-11-04 | UI-07 签收落库：后续新增独立首页、当前不实现、不改变 N1 IA、不构成开发授权；UI 设计书升 1.1.0 | 接管工程组 |
| 0.24.0 | 2026-11-04 | MB-D-007 签收（Stage 4 强制前置）；新增备份一致性授权文档；决策计数 13/18、5 项 PROPOSED | 接管工程组 |
| 0.25.0 | 2026-11-04 | MB-BK-001：新增备份一致性设计、执行报告、WAL/Worker/一致性/失败回滚验证与检查点回执；索引决策计数修正为 13/5 | 接管工程组 |
| 0.26.0 | 2026-11-04 | MB-BK-002：新增 Schema 版本阻断修复报告与检查点回执；索引记录旧标签未移动、新检查点后继关系 | 接管工程组 |
| 0.27.0 | 2026-11-04 | MB-D-007-CLOSE-001：新增关闭记录；S0-05/MB-S0-07/README 更新为 CLOSED；记录关闭标签与 Stage 4 可启动状态 | 接管工程组 |
| 0.16.0 | 2026-11-04 | 新增 A-G2-001 G2 收档文件 | 工程组 |
| 0.17.0 | 2026-11-04 | Stage 1：新增 8 份 Stage 1 文档；记录 P01 Superseded、A03A 13 模块目标、A-G2-001 Errata | 接管工程组 |
| 0.17.1 | 2026-11-04 | Stage 1 审查回执：新增 MB-S1-09；补证据边界 | 接管工程组 |
| 0.17.2 | 2026-11-04 | Stage 1 关闭：新增 MB-S1-10；记录关闭标签 | 接管工程组 |
| 0.18.0 | 2026-11-04 | Stage 2：新增 MB-S2-01～05；执行报告状态 Review；记录 264 例测试与 Schema 变更请求 | 接管工程组 |
| 0.19.0 | 2026-11-04 | Stage 2 关闭：新增 MB-S2-06；报告状态 CLOSED；统一 APK 字节数；记录关闭与 Stage 3 起点标签 | 接管工程组 |
| 0.20.0 | 2026-11-04 | MB-DECISION-SIGN-002：UI 设计书 1.0.0（方向 A/N1）；新增 MB-SC-00 Schema 变更授权 | 接管工程组 |
| 0.21.0 | 2026-11-04 | 新增 MB-SC-01～07 Schema v1→v2 执行/验证文档；报告状态 `Review`；MB-SC-00 标记已实施 | 接管工程组 |
| 0.21.1 | 2026-11-04 | 新增 MB-SC-CLOSE-001；MB-SC-06 改为 `CLOSED`（有条件通过）；补记关闭标签 | 接管工程组 |
| 0.28.0 | 2026-11-05 | Stage 4：新增 MB-S4-01～10（执行报告/页面/需求/采购/计算记录/酱汁展开/编辑器保护/测试矩阵/决策映射/检查点）；状态 `Review`，不关闭 Stage 4 | 接管工程组 |
| 0.29.0 | 2026-11-05 | MB-S4-CLOSE-001：新增关闭记录；MB-S4-01/MB-S4-08 状态改为 `CLOSED`；Stage 4 文档组标记 CLOSED；记录关闭/Stage 5 起点标签；不进入 Stage 5 | 接管工程组 |
| 0.30.0 | 2026-11-05 | MB-DECISION-SIGN-003：新增 MB-D-004/MB-D-011 授权记录；决策计数 15/18，其余 3 项 PROPOSED；明确 Stage 5 起 14 模块、当前仍 13；不创建模块、不进入 Stage 5 | 接管工程组 |
| 0.32.0 | 2026-11-05 | MB-HOME-001：新增首页执行/验收报告与真机截图；UI 设计书升 1.3.0（香槟金 Token 修订待验收）；记录 14 模块与 Schema v2 不变 | 接管工程组 |
| 0.33.0 | 2026-11-05 | MB-HOME-002：新增决策记录、N3 执行报告与首页/知识库截图；UI 设计书升 1.4.0（香槟金批准、N1→N3）；历史 N1 证据标注 | 开发 AI |
| 0.34.0 | 2026-11-05 | MB-HOME-CLOSE-001：新增首页/N3 导航关闭记录；MB-HOME-002 状态改为 `CLOSED`；记录 Stage 6 起点标签已存在且未移动的冲突 | 开发 AI |
| 0.35.0 | 2026-11-05 | MB-S6-001：新增 Stage 6 发布文档 5 份（执行报告/图标/签名/升级数据安全/测试清单）与发布构建指南；记录 v1.0.0 签名 APK、真机升级与图标证据 | 开发 AI |
| 0.36.0 | 2026-11-05 | MB-S6-002：设置页补全（备份/恢复/诊断/关于）；新增执行报告与 6 张模拟器截图；Release APK 交付 D:\A-1\MISEBASE-Final.apk | 开发 AI |
| 0.37.0 | 2026-11-05 | MB-UI-001：UI 设计书升 2.0.0（Editorial + Swiss，MB-D-008 Rev.2）；新增执行报告与 21 张截图；记录设计系统、第三方评估与遗留问题 | 开发 AI |

