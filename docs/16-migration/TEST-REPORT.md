# MISEBASE → AVELOR-DEV 旧版导出专项测试报告

- **专项工作流：** Migration export focused tests #6
- **GitHub Actions Run ID：** `47553126372`
- **测试代码提交：** `392489a1138cb3bb4acda7b61e4b08709820fb2e`
- **结果：** `SUCCESS`
- **总计：** **47 tests / 0 failures / 0 errors / 0 skipped**
- **测试报告 Artifact ID：** `15946278710`
- **合成归档 Artifact ID：** `15946786815`
- **归档 SHA-256：** `fb46866d51543e499d79b72196edafe6a46b627a405ac92c7b03b5294e1bafbc`

## 1. 汇总

| 测试类 | 用例数 | 失败 | 结果 |
|---|---:|---:|---|
| BackupArchiveTest | 19 | 0 | PASS |
| MigrationIdentitySanitizerTest | 2 | 0 | PASS |
| AutoBackupRunnerImplTest | 12 | 0 | PASS |
| RestorePrecheckTest | 8 | 0 | PASS |
| RestoreBundleExecutorTest | 5 | 0 | PASS |
| SyntheticMigrationArchiveTest | 1 | 0 | PASS |
| **合计** | **47** | **0** | **PASS** |

## 2. 逐项测试记录

### 2.1 BackupArchiveTest（19）

| 测试名称 | 测试目的 | 结果 |
|---|---|---|
| `writes and verifies a backup with database and image` | 数据库+图片正常归档、Manifest 和哈希往返 | PASS |
| `supports an empty attachment set` | 无图片附件时仍可生成有效归档 | PASS |
| `rejects archive entries with invalid zip crc` | CRC 损坏拒绝 | PASS |
| `rejects unsafe archive entry paths` | 路径穿越、绝对路径、空段和反斜杠拒绝 | PASS |
| `rejects a tampered database entry` | 数据库内容篡改后 SHA-256 不匹配拒绝 | PASS |
| `rejects an archive above the compressed input size limit` | 压缩 ZIP 输入总量超限拒绝 | PASS |
| `rejects a zip bomb with an extreme compression ratio` | 极端压缩比 ZIP Bomb 拒绝 | PASS |
| `rejects a manifest payload declared above the single file limit` | Manifest 声明单文件超限拒绝 | PASS |
| `rejects duplicate paths declared in the manifest` | Manifest 重复 payload 路径拒绝 | PASS |
| `rejects an archive with a missing image payload` | 图片附件缺失、Manifest 与 ZIP 集合不一致拒绝 | PASS |
| `rejects an unsafe path in an actual zip entry` | 实际 ZIP entry 的 `../` 路径拒绝 | PASS |
| `rejects an unsupported archive format version` | 不支持的格式版本拒绝 | PASS |
| `rejects manifest total bytes that disagree with payloads` | Manifest total_bytes 不一致拒绝 | PASS |
| `rejects payloads above the total uncompressed size limit` | payload 总解压量超限拒绝 | PASS |
| `rejects a payload whose actual file size differs from the manifest` | 文件实际大小与 Manifest 不一致拒绝 | PASS |
| `rejects a tampered image attachment even when zip crc is recalculated` | 图片内容篡改、重新计算 ZIP CRC 后仍由 SHA-256 拦截 | PASS |
| `rejects duplicate names in actual zip local and central entries` | 实际 ZIP local header/central entry 重名拒绝 | PASS |
| `rejects manifest file count that disagrees with payloads` | Manifest file_count 不一致拒绝 | PASS |
| `rejects an archive without a manifest` | 缺少 Manifest 拒绝 | PASS |

### 2.2 MigrationIdentitySanitizerTest（2）

| 测试名称 | 测试目的 | 结果 |
|---|---|---|
| `preserves business identity and permission relations while clearing device session` | 保留账号/组织/门店/成员/角色/权限/邀请；清除 active session 与 app_metadata.install_id；保留 last_backup_at/schema_engine_version | PASS |
| `supports databases without local identity tables` | 旧 Schema 不存在身份表时仍能安全处理 | PASS |

### 2.3 AutoBackupRunnerImplTest（12）

| 测试名称 | 测试目的 | 结果 |
|---|---|---|
| `writes a verified archive and a backup record on success` | 正常自动备份、验证、备份记录写入 | PASS |
| `rejects an archive that fails verification and writes no record` | 归档校验失败时不写备份记录 | PASS |
| `returns retry when the target has insufficient space` | 空间不足返回可重试结果 | PASS |
| `returns failure on permission denied` | 权限拒绝处理 | PASS |
| `returns failure when the write barrier times out` | 写屏障超时保护 | PASS |
| `cleans temporary files and writes no record when cancelled` | 归档写入阶段取消时清理临时文件 | PASS |
| `removes the renamed archive when cancelled before the record write` | 归档重命名后、记录写入前取消时删除归档 | PASS |
| `deletes the archive when the backup record cannot be written` | 备份记录写入失败时删除归档 | PASS |
| `uses image references from the database snapshot rather than live Room rows` | 图片清单使用数据库快照，避免并发变化 | PASS |
| `fails when an active image reference has no owner record` | 多态图片 owner 不存在时拒绝备份 | PASS |
| `fails when an active image reference has no file` | 活动图片引用对应文件缺失时拒绝备份 | PASS |
| `fails when an active image file hash differs from its database reference` | 图片文件哈希与 DB 元数据不一致时拒绝备份 | PASS |

### 2.4 RestorePrecheckTest（8）

| 测试名称 | 测试目的 | 结果 |
|---|---|---|
| `accepts a backup with the same schema version` | 同 Schema 版本允许恢复 | PASS |
| `rejects a newer backup schema` | 新于接收端的 Schema 拒绝 | PASS |
| `accepts an older schema only when a tested migration path exists` | 仅允许有测试迁移路径的旧 Schema | PASS |
| `rejects an older schema without a tested migration path` | 无迁移路径拒绝 | PASS |
| `rejects a partial backup without the second confirmation` | PARTIAL 归档必须二次确认 | PASS |
| `accepts a partial backup after explicit confirmation` | 明确确认后允许 PARTIAL 预检 | PASS |
| `rejects an unsupported backup format version` | 不支持的格式版本拒绝 | PASS |
| `acceptsEverySchemaVersionCoveredByTheContinuousV1ToV26MigrationTest` | 预检覆盖 v1–v26 的声明迁移来源 | PASS |

### 2.5 RestoreBundleExecutorTest（5）

| 测试名称 | 测试目的 | 结果 |
|---|---|---|
| `accepts partial archive by soft deleting missing image references` | PARTIAL 图片缺失时按接收策略软删除引用 | PASS |
| `rolls database and image directory back when image installation fails` | 图片安装失败时数据库和图片目录一起回滚 | PASS |
| `recovers database and image state after interruption before image installation` | 图片安装前中断后的恢复 | PASS |
| `rejects a second restore while an interrupted bundle awaits recovery` | 未完成恢复期间拒绝第二次恢复 | PASS |
| `keeps recovery barrier held when database rollback copy is missing` | 回滚副本缺失时保持恢复屏障 | PASS |

### 2.6 SyntheticMigrationArchiveTest（1）

| 测试名称 | 测试目的 | 结果 |
|---|---|---|
| `createsSyntheticMigrationArchive` | 创建真实 Room v26 合成数据库，写出 E05 v2 ZIP，重新验证并核对业务表、图片、组织权限和本机状态 | PASS |

## 3. 合成归档独立核验

- ZIP 内部文件：manifest.json、manifest.sha256、checksums.sha256、database/culinary.db、images/synthetic/ingredient.png。
- ZIP 内部 payload：数据库 1,601,536 bytes；图片 68 bytes。
- Room Entity 表：68；SQLite 实际非 sqlite_% 表：70（含 android_metadata、room_master_table）。
- Manifest counts：70 项；与 SQLite 实际每张表的 COUNT(*) **全部一致**。
- `PRAGMA integrity_check`：`ok`。
- `PRAGMA foreign_key_check`：0 条违规。
- `app_metadata.install_id`：0 条；`last_backup_at`：1 条。
- `active_identity_session`：0 条。
- 组织、成员、角色权限：保留。
- 数据库、图片、checksums、Manifest 自身 SHA-256：全部匹配。

## 4. 中间失败及修复记录

一次中间专项运行将 `AutoBackupRunnerImplTest` 纳入执行后，JUnit 报告其一个 Kotlin 表达式体测试方法推断返回非 Unit，JUnit 因测试方法必须返回 void 而报 `InvalidTestClassError`。已在该测试方法末尾显式返回 `Unit`；随后 Run 47553126372 的最终专项运行中，该类 12 项测试全部通过。

另将数据库 instrumentation 测试中带空格的 Kotlin backtick 方法名改为 D8 兼容的 camelCase 名称；全量数据库迁移 instrumentation 的最终运行结果需以对应 CI run 为准。

## 5. 尚未覆盖的风险

1. **接收端未测：** 本报告只验证 MISEBASE 导出端及现有 E05 恢复执行器；AVELOR-DEV 的导入、数据库迁移、图片安装与正式回滚仍由新版本执行者负责。
2. **真实数据未测：** 全部样本均为合成数据；未读取或导出任何真实用户生产数据。
3. **安装实例标识：** 任务书要求 Manifest 包含安装实例标识，但 E05 v2 明确拒绝非空 install_id；必须由接收端确认 v3 方案。
4. **无加密保密性：** 当前 v2 为普通 ZIP，仅有完整性校验，不提供加密；生产归档必须走受控私有传输/存储。
5. **MIME 魔数：** 当前导出端保留 DB 声明 MIME，但未验证文件魔数。
6. **孤立图片文件：** 未被活动 image_asset 引用的文件不会导出，也未生成孤立文件报告。
7. **ZIP 压力边界：** 尚未执行 10,000/10,001 entry 边界、1 GiB 实际大文件压力测试及系统化 ZIP fuzzing。
8. **ZIP 结构边界：** 未覆盖所有 ZIP64、异常 central directory、截断尾部和恶意额外字段组合。
9. **接收端 counts 复核：** 通用 Verifier 不打开数据库核对 counts；合成样本已独立逐表核对，接收端仍须重复验证。
10. **图片解码：** 未执行 PNG/JPEG/WebP 完整解码和尺寸/像素炸弹测试；当前只验证文件存在、大小、SHA-256 与 owner 关系。

