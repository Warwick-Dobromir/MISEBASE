# MISEBASE Room Schema v26 迁移交接说明

- **数据库：** `CulinaryDatabase`
- **Room Schema：** 26
- **数据库文件：** `culinary.db`
- **导出 Schema：** `core/database/schemas/com.culinary.core.database.CulinaryDatabase/26.json`
- **Schema identityHash：** `473c311086585d1eb2136b46e18d0f27`
- **Room Entity 数：** 68
- **合成归档 SQLite 表数：** 70（68 张 Room Entity 表 + `android_metadata`、`room_master_table`）
- **代码基线：** `9f9a9255c8658fc70fea5251238f30a94cc2b60f`

Schema JSON 是完整列定义、SQLite 类型、默认值、主键、索引和外键的权威文件。本文概述业务分组和接收端必须保留的关系；不能用本摘要代替 JSON。

## 1. 全部 68 张 Room Entity 表

### 1.1 单位、食材、菜谱、酱汁与商品（19）

- 单位与食材：`unit`、`ingredient`、`ingredient_version`、`ingredient_alias`、`ingredient_unit_conversion`
- 酱汁：`sauce`、`sauce_version`、`sauce_component`
- 菜谱：`recipe`、`recipe_version`、`recipe_component`
- 采购商品：`supplier`、`product`、`barcode`
- 厨房知识：`kitchen_reference`、`kitchen_reference_content`、`kitchen_relation`、`kitchen_studio_record`
- 工作计划：`work_plan`

### 1.2 库存与库位（19）

`storage_location`、`inventory_archive`、`inventory_archive_product`、`inventory_batch`、`inventory_ledger`、`inventory_freeze_record`、`inventory_location_transfer`、`inventory_issue_slip`、`inventory_issue_slip_line`、`inventory_print_job`、`inventory_stocktake`、`inventory_stocktake_line`、`pending_stock_item`、`pending_stock_date_allocation`、`inventory_capacity_cell`、`inventory_batch_capacity_allocation`、`temporary_barcode`、`temporary_barcode_history`、`inventory_reservation`

### 1.3 生产计划与采购（10）

`production_plan`、`production_plan_item`、`production_plan_snapshot`、`material_requirement`、`material_requirement_source`、`procurement_requirement`、`purchase_order`、`purchase_order_item`、`goods_receipt`、`goods_receipt_item`

### 1.4 跨领域、附件、审计与分类（8）

`image_asset`、`change_log`、`backup_record`、`app_metadata`、`calculation_record`、`calculation_record_line`、`archive_category`、`archive_category_assignment`

### 1.5 组织身份与协作（12）

`identity_account`、`identity_organization`、`identity_store`、`identity_membership`、`identity_role`、`identity_membership_role`、`identity_role_permission`、`identity_invitation`、`active_identity_session`、`chat_conversation`、`chat_participant`、`chat_message`

## 2. 关键关联关系

### 2.1 单位、食材、商品

- `ingredient.default_unit_id → unit.id`。
- `ingredient_unit_conversion.ingredient_id → ingredient.id`；`from_unit_id/to_unit_id → unit.id`。语义为 `1 from = factor × to`，只保存一个方向。
- `product.ingredient_id → ingredient.id`；`supplier_id → supplier.id`；`content_unit_id/stock_unit_id → unit.id`；`default_location_id → storage_location.id`。
- `barcode.product_id → product.id`。
- `ingredient_version` 是历史快照，不能用当前食材档案覆盖历史版本内容。

### 2.2 菜谱与酱汁版本

- `recipe_version.recipe_id → recipe.id`；`yield_unit_id/min_range_unit_id → unit.id`；`based_on_version_id → recipe_version.id`。
- `sauce_version.sauce_id → sauce.id`；`yield_unit_id/min_range_unit_id → unit.id`；`based_on_version_id → sauce_version.id`。
- `recipe_component`、`sauce_component` 保存版本组成、原料/酱汁/菜谱引用、数量、单位、排序和可选项。
- 版本表的 `version_no` 与当前版本标记具有唯一/部分索引约束；接收端不得只保留当前版本。

### 2.3 库存与批次

- `storage_location.parent_id → storage_location.id`，构成树形库位/子库位。
- `inventory_archive` 关联 `archive_category`、`sauce`、`unit`、`storage_location`。
- `inventory_archive_product.archive_id → inventory_archive.id`，`product_id → product.id`；`conversion_ratio` 表示采购商品与库存单位换算关系。
- `inventory_batch` 关联商品、库存档案、库位、库存单位；保存批次码、永久 8 位标签码、生产日期、到期日期、现存量、预留量、状态及冻结/回收字段。
- `inventory_ledger` 关联批次、商品、库位、库存单位；保存增减量、变更后余额、幂等键、操作数量和操作单位快照。
- `inventory_freeze_record`、`inventory_location_transfer`、`inventory_issue_slip(_line)`、`inventory_stocktake(_line)` 保存审计历史与业务单据。
- 批次余额是物化状态，流水是追加式事实；迁移必须同时保留两者，不得仅凭流水重建并覆盖原批次数量。

### 2.4 图片与多态引用

- `image_asset` 保存 `owner_type`、`owner_id`、`role`、`step_no`、`relative_path`、`mime_type`、宽高、大小、SHA-256、排序、创建/删除时间。
- `image_asset` 没有指向 owner 表的外键，因为它是多态关联；旧版导出端现已按 `owner_type + owner_id` 检查目标记录存在性：INGREDIENT→ingredient、SAUCE→sauce、SAUCE_VERSION→sauce_version、RECIPE→recipe、RECIPE_VERSION→recipe_version、PRODUCT→product、INVENTORY_BATCH→inventory_batch、PLAN→production_plan/work_plan、RECEIPT→goods_receipt。接收端仍须独立复核。
- 只将 `deleted_at IS NULL` 的图片作为活动附件打包；图片元数据仍在数据库中。
- 文件路径必须与 `relative_path` 完全一致，不得根据图片名称或顺序重建引用。

### 2.5 组织与权限

- `identity_store.organization_id → identity_organization.organization_id`。
- `identity_membership` 关联 account、organization、store。
- `identity_role` 关联 organization、store；`identity_membership_role` 关联 membership 与 role。
- `identity_role_permission` 保存 role 的 permission_code。
- `identity_invitation` 保存组织/门店邀请业务记录。
- `active_identity_session` 是设备会话状态，含 `server_session_id` 与租约时间；不得迁移。
- 业务身份表必须保留，目标设备重新认证后再由新版本刷新在线授权。不要把“清除本地会话”误解为“删除组织/成员/角色”。

### 2.6 其他无外键/弱约束的关系

- `kitchen_relation`、`archive_category_assignment`、部分库存单据行通过字符串 ID / record_kind 关联业务记录，不一定有数据库外键。
- `chat_conversation` 的组织/门店/创建者字段是协作数据；`chat_participant` 与 `chat_message` 关联 conversation。
- `change_log`、`backup_record`、`app_metadata` 和计算记录均属于数据库持久数据，不能仅因为不是核心业务实体就静默删除。快照 Sanitizer 只删除 `app_metadata.install_id`；其他业务/备份元数据保留。
- 接收端应执行 `PRAGMA foreign_key_check`，并对多态关联另行做应用层一致性检查。

## 3. 重要历史迁移节点

所有前向迁移由 `CulinaryMigrations.ALL` 连接 v1 → v26；接收端不得跳过中间版本。

| 版本迁移 | 重要变化 | 历史数据处理注意 |
|---|---|---|
| v1 → v2 | 计算记录表；recipe_version.servings | 历史版本 servings 默认 1 |
| v2 → v3 | kitchen_reference | 新增知识参考表 |
| v3 → v4 | 六库扩展字段、种子标识、kitchen_relation | 既有业务行保留 |
| v4 → v5 | 酱汁说明/难度/图注、步骤 JSON、组件名称覆盖 | 新字段需保留历史空值 |
| v5 → v6 | 分类树、分类归属、参考资料内容行 | 新增分类关联表 |
| v7 → v8 | 菜谱/酱汁最小制作范围与单位 | 历史字段可空，不应擅自补值 |
| v8 → v9 | 库存档案、档案-商品关联、批次生产日期/冻结/回收/临时标记、转移、出库单、打印、盘点 | 历史批次/流水按商品回填档案归属 |
| v9 → v10 | ingredient_version 历史快照 | 旧食材按当时档案回填 v01 |
| v11 → v12 | 库存档案采购商品身份、计量、批次、保质期、采购字段 | 保留旧商品及采购语义 |
| v12 → v13 | 库存档案默认保质期数值和单位 | 不把单位换算丢成纯数字 |
| v20 → v21 | 账号、组织/门店成员、角色权限、邀请、本机授权租约 | 业务身份保留；active session 不迁移 |
| v21 → v22 | 本地会话、参与者、消息缓存及离线待发送队列 | 消息与会话关联必须保留 |
| v22 → v23 | kitchen_studio_record | 新增工作室记录 |
| v23 → v24 | 库存操作单位相关结构 | 保留历史单位语义 |
| v24 → v25 | storage_location.icon_key | 旧库位图标字段可能为空 |
| v25 → v26 | inventory_ledger.operation_quantity、operation_unit_symbol | 新字段是操作时单位快照，不能用库存显示单位重算 |

未在表格单独列出的相邻版本仍有迁移类/结构变化；必须以 `CulinaryMigrations.ALL` 和各版本 Schema JSON 为准，不能把上表视为完整 SQL 变更清单。

## 4. 历史兼容与迁移风险

1. **版本号：** 当前 `CULINARY_DATABASE_SCHEMA_VERSION=26`；Manifest 的 `app.schema_version` 必须与数据库 `PRAGMA user_version` 一致。
2. **版本链：** 只有完整 v1→v26 链；接收端当前 Schema 小于 26 时必须逐个迁移并测试，不能跳过。
3. **Room identity hash：** 26.json 中为 `473c311086585d1eb2136b46e18d0f27`；仅比较 user_version 不足以证明结构一致。
4. **库存历史：** 批次、流水、出库单、盘点单、冻结记录、库位转移均有审计意义；不能只迁移当前库存余额。
5. **单位语义：** 同时保留 `unit`、`ingredient_unit_conversion`、商品采购/库存单位字段、库存档案领用/容量换算字段、流水的操作单位快照。
6. **菜谱/酱汁：** 档案、版本、组成表分离；必须保留所有版本与组件引用。
7. **图片引用：** image_asset 多态关联无外键，需独立验证 owner 记录与文件。
8. **软删除：** 多表用 `deleted_at` / status 表示归档或删除；迁移不得只导出 ACTIVE 行。
9. **身份数据：** 保留组织/门店/成员/角色/权限；清除 active_identity_session；Token/Keystore 不迁移。
10. **计数：** 当前导出计数按所有非 `sqlite_%` 表执行 COUNT(*)；合成数据库包含 70 张表，即 68 张 Room Entity 表和 `android_metadata`、`room_master_table`。Manifest counts 是对账元数据，不是 68 张业务表的严格数量声明。

## 5. 接收端验收建议

- 导入前：确认 SQLite 文件可打开、`PRAGMA integrity_check` = ok、`PRAGMA foreign_key_check` 无结果、user_version 与 Manifest 一致。
- 导入后：逐表对账 Manifest counts；对关键业务表单独对账数量和主键集合。
- 业务关系：检查食材/商品/单位/菜谱版本/酱汁版本/库存档案/批次/流水/库位/组织权限关系。
- 附件：每个活动 image_asset 都有文件，大小与 SHA-256 一致；owner_type/owner_id 目标存在。
- 身份：业务组织和权限记录保留；active_identity_session 为 0；新设备必须重新登录。
- 失败：数据库与图片一起回滚，不能留下半套恢复状态。
