# MISEBASE → AVELOR-DEV：E05 归档格式 v2 交接规范

- **范围：** 仅描述 MISEBASE 旧版本当前实际导出的归档格式。
- **代码基线：** `9f9a9255c8658fc70fea5251238f30a94cc2b60f`
- **格式版本：** E05 v2
- **Room Schema：** v26
- **权威实现：** `BackupManifest.kt`、`BackupArchiveWriter.kt`、`BackupArchiveVerifier.kt`、`AutoBackupRunnerImpl.kt`、`BackupLayout.kt`
- **状态：** 旧版导出端实现及专项测试基线；接收端仍需独立实现和验证。
- **测试报告：** `docs/16-migration/TEST-REPORT.md`

## 1. ZIP 目录结构

当前 Writer 按固定顺序写入：

```text
<backup>.zip
├── manifest.json
├── manifest.sha256
├── checksums.sha256
├── database/
│   └── culinary.db
└── images/
    └── <由 image_asset.relative_path 决定的相对路径>
```

- 一个归档恰好包含一个数据库：`database/culinary.db`。
- 图片文件的归档路径直接沿用数据库 `image_asset.relative_path`，必须位于 `images/` 下。
- 不创建空目录 ZIP entry；目录由文件路径表达。
- 当前 Writer 不导出任意缓存、缩略图、APK、日志、SharedPreferences 或 Android Keystore 内容。
- `file_count` 与 `total_bytes` 只统计数据库和附件 payload，不包含三个清单/校验文件。

## 2. Manifest v2 字段

当前 JSON 由 kotlinx.serialization 生成，配置为 `encodeDefaults=true`、`explicitNulls=false`、`ignoreUnknownKeys=true`。

| 字段 | 类型 | 说明 |
|---|---|---|
| `format_version` | integer | 固定为 2；与 Room Schema 版本独立 |
| `backup_id` | string | 调用方提供的备份 ID；未提供时 Writer 使用 UUID |
| `created_at` | string | UTC ISO-8601，由 `Instant.toString()` 生成 |
| `app.version_name` | string | 创建归档时的应用版本名称 |
| `app.version_code` | integer | 创建归档时的应用版本号 |
| `app.schema_version` | integer | 数据库 `PRAGMA user_version`，当前为 26 |
| `device.manufacturer` | string | Android 设备制造商 |
| `device.model` | string | Android 设备型号 |
| `device.api_level` | integer | Android API Level |
| `database[]` | array | 必须恰好一项，包含 path、size_bytes、sha256 |
| `attachments[]` | array | 图片 kind、path、size_bytes、mime_type、sha256 |
| `counts` | object | 从同一数据库快照统计的表行数 |
| `totals.file_count` | integer | 数据库 + 附件数量 |
| `totals.total_bytes` | integer | 数据库 + 附件原始字节数之和 |
| `integrity.status` | string | Writer 当前写入 VERIFIED；Verifier 也识别 PARTIAL |
| `integrity.hash_algorithm` | string | 固定 SHA-256 |
| `integrity.checksums_sha256` | string | checksums.sha256 原始字节的 SHA-256 |
| `warnings[]` | array | 逐项异常说明；当前正常 Writer 不生成异常项 |
| `identity_policy` | string | v2 必须为 `EXCLUDE_LOCAL_AUTH_STATE` |
| `encryption` | object/null | 当前 Writer 不生成加密归档，字段为空/省略 |

### 2.1 安装实例标识的 v2 兼容冲突

当前 `BackupApp.install_id` 仅为 v1 兼容字段。v2 Writer 即使收到 `installId` 参数，也明确写入 null；因 `explicitNulls=false`，最终 JSON 不包含 `app.install_id`。Verifier 对 v2 归档会拒绝非空 `app.install_id`。

这与迁移任务书要求“Manifest 包含安装实例标识”存在直接冲突。**本任务不擅自改变 v2 语义或版本号。**

建议的兼容方案（待 AVELOR-DEV 接收端确认后实施）：

1. 保持 v2 完全不变，接收端继续支持现有 v1/v2。
2. 若确实需要源安装实例关联，定义 v3 的新字段，例如不可逆的 `source_install_id_sha256`，不导出原始 install ID。
3. v3 必须有接收端明确支持声明、字段定义、测试归档和双端测试；不得把 v3 字段塞入 v2 并假定接收端会正确处理。

## 3. SHA-256 规则

- 算法：SHA-256。
- 编码：64 个小写十六进制字符。
- 输入：文件的原始字节，不进行文本换行转换或 JSON 重新序列化。
- `checksums.sha256` 使用 UTF-8，每个 payload 一行：
  `<64-char-lowercase-sha256>␠␠<relative-path>\n`
- 第一行是数据库；后续附件按 Writer 收到的附件顺序列出（当前快照查询按 relative_path 排序）。
- `manifest.sha256` 保存最终 manifest.json 原始字节的 SHA-256，ASCII 编码，不含自引用。
- `manifest.integrity.checksums_sha256` 是 checksums.sha256 原始字节的 SHA-256。
- checksums.sha256 不列入自身，也不列入 manifest.json、manifest.sha256。
- Verifier 对每个实际 payload 重新计算大小和 SHA-256，并要求 ZIP entry、Manifest、checksums 三方路径集合一致。

## 4. 文件命名与引用

- 数据库固定为 `database/culinary.db`。
- 图片路径由 `image_asset.relative_path` 决定；源记录的路径必须以 `images/` 开头。
- 图片清单从**数据库快照**中的 `image_asset WHERE deleted_at IS NULL` 读取，不从实时 Room 查询，以避免快照后并发修改造成数据库/附件集合不一致。
- 每个活动图片记录都必须有对应文件；缺失、大小不匹配、SHA-256 不匹配、重复或不安全路径会使自动备份失败。
- 当前实现将数据库中的 MIME 类型写入 Manifest，但尚未按文件魔数重新识别实际 MIME；这是待补测试/实现项。
- 当前实现不扫描 `filesDir/images/` 中未被活动 image_asset 引用的孤立文件；孤立文件不会被导出，也尚无单独报告。

## 5. 路径安全规则

`isSafeArchivePath` 拒绝：

- 空路径、空路径段；
- 以 `/` 或反斜杠开头；
- 任意反斜杠；
- 冒号（包括 Windows drive 路径）；
- ASCII 控制字符；
- 以 `/` 结尾的目录 entry；
- `.`、`..` 路径段及连续斜杠。

Writer 还拒绝重复 payload 路径、附件覆盖数据库路径、缺失附件源文件。Verifier 再次检查 ZIP entry 路径、重复 entry、意外 entry 及 Manifest/ZIP/checksum 路径集合一致性。接收端必须在任何文件落盘前执行同等或更严格校验，且只能解压到隔离 staging 目录。

## 6. ZIP 安全限制与测试覆盖

| 项目 | 当前实现 | 测试/判断 |
|---|---|---|
| Manifest header 上限 | 2 MiB | 已实现 |
| checksums 上限 | 4 MiB | 已实现 |
| 单 payload 最大解压大小 | 1 GiB | 已实现；有超限声明测试 |
| payload 总解压大小 | 1 GiB | 已实现；用注入的小阈值验证拒绝路径 |
| 压缩 ZIP 原始输入总量 | 1 GiB + 32 MiB | 已实现；有压缩输入超限测试 |
| 单 payload 最大压缩比 | 1,000:1 | 已实现；16 MiB 高压缩率样本被拒绝 |
| payload entry 数 | 10,000 | 已实现；尚未执行 10,001 条目边界压力测试 |
| ZIP CRC | ZipInputStream 读取/关闭 entry 时校验 | 已有 CRC 损坏测试 |
| 重复 ZIP 路径 | Manifest 路径和实际 ZIP entry 分别去重 | 已测 Manifest 重复及实际 local/central entry 重名 |
| 路径穿越 | Manifest 和 ZIP entry 路径均检查 | 已测真实 ZIP entry 的 `../` 路径 |
| 文件大小与 SHA-256 | 实际 payload 与 Manifest/checksums 精确比较 | 已测数据库、图片篡改和文件大小不匹配 |
| Manifest totals | file_count、total_bytes 与实际 payload 对账 | 已测两类不一致 |
| Manifest/ZIP/checksum 文件集合 | 精确集合相等 | 已测缺少图片 payload |
| Manifest counts 与数据库实际计数 | Writer 从同一快照计算；通用 Verifier 不打开 SQLite | 合成归档测试逐表核对 70 个 SQLite 表，接收端仍须复核 |
| 图片 owner 引用 | 导出时按 owner_type 映射表检查 owner_id 存在 | 已测 owner 缺失时拒绝备份 |
| 图片文件引用 | 导出时校验文件存在、大小和 SHA-256 | 已测文件缺失和内容篡改 |
| 图片 MIME 魔数 | 当前仍只写入数据库 MIME 元数据 | **未完成** |
| 孤立图片文件扫描 | 不扫描未被活动 image_asset 引用的文件 | **未完成** |

当前限制可将单个 payload、总解压量、压缩输入量及压缩比限制在明确边界内；不能将这些边界测试等同于 1 GiB 生产规模压力测试或 ZIP 格式模糊测试。

## 7. 身份、安装标识与凭据迁移策略

v2 的 `identity_policy=EXCLUDE_LOCAL_AUTH_STATE` 指的是**不迁移设备本地认证会话和安装实例标识**，不是删除业务身份模型。

当前代码事实：

- Access Token / Refresh Token 由 `AndroidCredentialVault` 存储在 `identity_credentials` SharedPreferences 中，使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密。
- Writer 只打包 Room 数据库快照与活动图片文件，不打包 SharedPreferences、Keystore 或其他应用私有目录。
- 自动备份的 `install_id` 存于 `misebase-backup` SharedPreferences；Writer 收到该参数后不写入 v2 Manifest，也不打包 SharedPreferences。
- 旧数据库中若存在 `app_metadata.key='install_id'`，Sanitizer 会在**快照副本**中删除该键；`last_backup_at`、`schema_engine_version` 等非凭据元数据保留。
- Room 表 `active_identity_session` 含 `server_session_id`、租约时间和当前工作区；该表在导出快照中清空。
- `identity_account`、`identity_organization`、`identity_store`、`identity_membership`、`identity_role`、`identity_membership_role`、`identity_role_permission`、`identity_invitation` 是业务身份/权限关系，必须保留。
- `identity_account.email/phone`、`identity_invitation.invitee_address` 属于业务个人信息；它们会随业务身份记录迁移，应按用户授权和隐私政策处理。
- 当前身份实体不含密码字段；Access/Refresh Token 不在 Room 数据库内。接收端仍必须拒绝任何本地会话或凭据恢复。

**重要保密限制：** 当前 E05 v2 是普通 ZIP，提供完整性校验但不提供加密保密性。合成归档可作为测试交付；真实业务归档包含个人信息、库存和聊天等内容，必须走受控、加密的私有传输/存储渠道。加密容器需双方另行定义并确认版本，不能假定 v2 的 `encryption` 字段已经实现加密。

新设备必须重新认证；不得从旧设备恢复 active session、Access Token、Refresh Token、OAuth Token、Keystore 私钥或原始安装实例 ID。

## 8. 新版本接收端必须遵守的约束

1. 独立识别 format_version 和 app.schema_version；二者不可互相替代。
2. v2 要求 `identity_policy=EXCLUDE_LOCAL_AUTH_STATE` 且 `app.install_id` 不存在/为空。
3. 校验 ZIP 结构、entry 数、大小、路径、重复路径、CRC、SHA-256、Manifest 与 checksums 的完整集合。
4. 拒绝不支持的格式版本、缺失必需文件、哈希/大小不匹配和数据库数量不为 1 的归档。
5. 对 Room Schema 26，必须先确认接收端支持 Schema 26，或有完整且已测试的迁移路径。
6. 数据库与图片必须一起 staging、一起安装、一起回滚；不得只替换数据库。
7. 以 `image_asset.relative_path` 作为图片引用路径，校验每个活动记录都有对应附件；不得根据文件名猜测关联。
8. 保留数据库所有表及历史行；特别是批次/库存流水、单位换算、菜谱/酱汁版本、组织与角色关系。
9. 只清除设备本地会话；导入后要求重新认证，不得清除组织、门店、成员或角色。
10. 完成全部预检前不得改动接收端现有数据库或附件目录。

## 9. 当前仍待双方确认/实现的事项

- **安装实例标识：** 任务书要求 Manifest 包含安装实例标识，但 E05 v2 明确拒绝非空 install_id。建议双方定义 v3 的 `source_install_id_sha256`，接收端确认前不改 v2。
- **加密保密性：** E05 v2 当前是未加密 ZIP；生产数据需受控传输/存储，若需容器内加密，必须定义新格式并双端实现。
- **图片 MIME 魔数校验：** 当前只保留数据库声明 MIME。
- **孤立图片文件盘点：** 未被活动 image_asset 引用的磁盘文件不会导出，也没有单独报告。
- **ZIP 格式模糊测试及 10,000 条目/1 GiB 边界压力测试：** 尚未执行。
- **接收端导入验证：** AVELOR-DEV 的数据库接收、Schema 迁移、图片安装和回滚不属于本仓库职责，必须由接收端执行者验证。
- **真实用户数据库：** 本专项只使用合成数据；未授权、未导出任何真实生产数据。
