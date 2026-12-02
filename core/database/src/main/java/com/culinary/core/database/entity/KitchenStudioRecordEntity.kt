package com.culinary.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 三个新增厨房资料库的统一记录表。
 *
 * COCKTAIL 保存结构化配方 JSON；SEASONAL_MENU 保存菜单项目 JSON；
 * HISTORICAL_MENU 只保存归档快照。历史记录由 DAO 限制为只读。
 */
@Entity(
    tableName = "kitchen_studio_record",
    indices = [
        Index(value = ["kind", "status", "sort_order"]),
        Index(value = ["source_id"]),
        Index(value = ["category_id"]),
    ],
)
data class KitchenStudioRecordEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "kind")
    val kind: String,
    @ColumnInfo(name = "category_id")
    val categoryId: String? = null,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "english_name")
    val englishName: String? = null,
    @ColumnInfo(name = "subtitle")
    val subtitle: String? = null,
    @ColumnInfo(name = "description")
    val description: String? = null,
    @ColumnInfo(name = "image_uri")
    val imageUri: String? = null,
    /** 类型化字段的 JSON：配方组成/制作方法，或菜单项目列表。 */
    @ColumnInfo(name = "details_json")
    val detailsJson: String = "{}",
    @ColumnInfo(name = "price_minor")
    val priceMinor: Long? = null,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int = 0,
    @ColumnInfo(name = "status")
    val status: String = "ACTIVE",
    @ColumnInfo(name = "source_id")
    val sourceId: String? = null,
    /** 历史菜单归档时写入完整快照；一经创建不允许更新。 */
    @ColumnInfo(name = "snapshot_json")
    val snapshotJson: String? = null,
    @ColumnInfo(name = "effective_from")
    val effectiveFrom: Long? = null,
    @ColumnInfo(name = "effective_to")
    val effectiveTo: Long? = null,
    @ColumnInfo(name = "archived_at")
    val archivedAt: Long? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "revision")
    val revision: Int = 1,
)
