# MISEBASE → AVELOR-DEV：E05 归档格式 v2 交接规范

- **范围：** 仅描述 MISEBASE 旧版本当前实际导出的归档格式。
- **代码基线：** `f55e1c80ba38e5301a8837d885b7b01c56e51ada`
- **格式版本：** E05 v2
- **Room Schema：** v26
- **权威实现：** `BackupManifest.kt`、`BackupArchiveWriter.kt`、`BackupArchiveVerifier.kt`、`AutoBackupRunnerImpl.kt`、`BackupLayout.kt`
- **状态：** 格式审计与接收端约束说明；不等于全部安全测试已经通过。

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

## 6. 当前已实现的 ZIP 限制与未实现项

| 项目 | 当前实现 | 判断 |
|---|---|---|
| Manifest header 上限 | 2 MiB | 已实现 |
| checksums 上限 | 4 MiB | 已实现 |
| 单 payload 最大解压大小 | 1 GiB | 已实现 |
| payload 总解压大小 | 1 GiB | 已实现 |
| payload entry 数 | 10,000 | 已实现 |
| ZIP CRC | ZipInputStream 读取/关闭 entry 时校验；已有损坏 CRC 测试 | 部分已测 |
| 重复 ZIP 路径 | HashSet 检查 | 已实现，需补攻击样本测试 |
| 路径穿越 | 路径规则检查 | 已实现，需补真实 ZIP entry 测试 |
| 压缩比上限 | 当前未实现 | **未完成** |
| 压缩归档原始字节总上限 | 当前未实现独立上限 | **未完成** |
| Manifest 声明文件大小与实际大小 | 精确比较 | 已实现 |
| SHA-256 与 checksums | 精确比较 | 已实现 |
| Manifest/ZIP/checksum 文件集合 | 精确比较 | 已实现 |
| Manifest counts 与数据库实际计数复核 | 当前导出端写入快照计数；Verifier 不打开数据库复核 | **接收端/专项测试待补** |
| 图片 MIME 魔数校验 | 当前仅写入 DB MIME 元数据 | **未完成** |
| 图片 owner_type/owner_id 语义引用检查 | image_asset 为多态引用、无数据库外键；当前未做 owner 目标存在性验证 | **未完成** |

当前 1 GiB 解压上限能够限制最大展开数据量，但不能替代压缩比和压缩输入总量限制。不能将当前实现描述为已完整防御 ZIP Bomb。

## 7. 身份与凭据迁移策略

v2 的 `identity_policy=EXCLUDE_LOCAL_AUTH_STATE` 指的是**不迁移设备本地认证会话/凭据**，不是删除业务身份模型。

当前代码事实：

- Access Token / Refresh Token 由 `AndroidCredentialVault` 存储在 `identity_credentials` SharedPreferences 中，使用 Android Keystore 中不可导出的 AES-256-GCM 密钥加密。
- Writer 只打包 Room 数据库快照与活动图片文件，不打包 SharedPreferences、Keystore 或其他应用私有目录。
- Room 表 `active_identity_session` 含 `server_session_id`、租约时间和当前工作区；该表是设备会话状态，导出前清空。
- `identity_account`、`identity_organization`、`identity_store`、`identity_membership`、`identity_role`、`identity_membership_role`、`identity_role_permission`、`identity_invitation` 是业务身份/权限关系，必须保留。
- 本提交已将 Sanitizer 改为只清空 `active_identity_session`，并增加测试保护上述业务身份数据。
- `identity_account.email/phone`、`identity_invitation.invitee_address` 属于业务个人信息；它们会随业务身份记录迁移，应按用户授权和隐私政策处理。
- `app_metadata` 是任意 key/value 表，需在最终安全验收中继续审计所有写入 key，确认没有被误用来存放凭据。

新设备必须重新认证；不得从旧设备恢复 active session、Access Token、Refresh Token、OAuth Token 或 Keystore 私钥。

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

## 9. 当前不应声称已完成的事项

- Manifest 中的安装实例标识（与 v2 规则冲突，需 v3/接收端确认）。
- 压缩比及压缩输入总量限制。
- 实际图片 MIME 识别。
- 孤立图片文件盘点与报告。
- 多态图片 owner 引用完整性检查。
- app_metadata 所有 key 的敏感数据审计。
- 完整合成业务归档及新版本接收端实测。
