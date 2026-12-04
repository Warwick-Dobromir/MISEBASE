package com.culinary.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InventoryExpiryAlert(
    val expiredProductCount: Int,
    val expiredBatchCount: Int,
    val nearExpiryBatchCount: Int = 0,
    val attentionBatchCount: Int = 0,
    val archiveNames: List<String>,
    val scannedAtMillis: Long,
)

object ExpiryAlertStore {
    private lateinit var preferences: android.content.SharedPreferences
    private val _alert = MutableStateFlow<InventoryExpiryAlert?>(null)
    val alert: StateFlow<InventoryExpiryAlert?> = _alert.asStateFlow()

    fun initialize(context: Context) {
        if (!::preferences.isInitialized) {
            preferences =
                context.applicationContext.getSharedPreferences("inventory_expiry_alert", Context.MODE_PRIVATE)
            _alert.value = read()
        }
    }

    fun save(alert: InventoryExpiryAlert?) {
        check(::preferences.isInitialized) { "ExpiryAlertStore must be initialized before use" }
        if (alert == null) {
            preferences.edit().clear().apply()
        } else {
            preferences
                .edit()
                .putInt(KEY_PRODUCTS, alert.expiredProductCount)
                .putInt(KEY_BATCHES, alert.expiredBatchCount)
                .putInt(KEY_NEAR, alert.nearExpiryBatchCount)
                .putInt(KEY_ATTENTION, alert.attentionBatchCount)
                .putStringSet(KEY_NAMES, alert.archiveNames.toSet())
                .putLong(KEY_SCANNED_AT, alert.scannedAtMillis)
                .apply()
        }
        _alert.value = alert
    }

    private fun read(): InventoryExpiryAlert? {
        val products = preferences.getInt(KEY_PRODUCTS, 0)
        val batches = preferences.getInt(KEY_BATCHES, 0)
        val near = preferences.getInt(KEY_NEAR, 0)
        val attention = preferences.getInt(KEY_ATTENTION, 0)
        if (products <= 0 && batches <= 0 && near <= 0 && attention <= 0) return null
        return InventoryExpiryAlert(
            expiredProductCount = products,
            expiredBatchCount = batches,
            nearExpiryBatchCount = near,
            attentionBatchCount = attention,
            archiveNames =
                preferences
                    .getStringSet(KEY_NAMES, emptySet())
                    .orEmpty()
                    .toList()
                    .sorted(),
            scannedAtMillis = preferences.getLong(KEY_SCANNED_AT, 0L),
        )
    }

    private const val KEY_PRODUCTS = "expired_products"
    private const val KEY_BATCHES = "expired_batches"
    private const val KEY_NEAR = "near_expiry_batches"
    private const val KEY_ATTENTION = "attention_batches"
    private const val KEY_NAMES = "archive_names"
    private const val KEY_SCANNED_AT = "scanned_at"
}
