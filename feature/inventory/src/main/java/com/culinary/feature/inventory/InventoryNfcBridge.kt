package com.culinary.feature.inventory

import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.Tag
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** NFC 标签只保存稳定库位 ID，不保存会变化的库存数据。 */
object InventoryNfcBridge {
    private const val MIME_TYPE = "application/vnd.avelor.location"
    private const val PREFIX = "AVELOR:LOCATION:"
    private val pendingLocationId = AtomicReference<String?>(null)
    @Volatile private var listening = false
    private val _events = MutableSharedFlow<Event>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events = _events.asSharedFlow()

    sealed interface Event {
        data class LocationRead(val locationId: String) : Event
        data class WriteResult(val locationId: String, val success: Boolean, val message: String) : Event
    }

    fun setListening(enabled: Boolean) {
        listening = enabled
        if (!enabled) pendingLocationId.set(null)
    }

    fun requestWrite(locationId: String) {
        pendingLocationId.set(locationId)
        listening = true
    }

    fun onTagDiscovered(tag: Tag) {
        if (!listening) return
        val target = pendingLocationId.getAndSet(null)
        if (target != null) {
            writeAndVerify(tag, target)
        } else {
            readLocationId(tag)?.let { _events.tryEmit(Event.LocationRead(it)) }
        }
    }

    private fun writeAndVerify(tag: Tag, locationId: String) {
        val message = NdefMessage(
            arrayOf(
                NdefRecord.createMime(
                    MIME_TYPE,
                    "$PREFIX$locationId".toByteArray(StandardCharsets.UTF_8),
                ),
            ),
        )
        try {
            val ndef = Ndef.get(tag)
            if (ndef != null) {
                ndef.connect()
                try {
                    check(ndef.isWritable) { "此 NFC 标签为只读状态" }
                    check(message.toByteArray().size <= ndef.maxSize) { "NFC 标签容量不足" }
                    ndef.writeNdefMessage(message)
                } finally {
                    ndef.close()
                }
            } else {
                val formatable = NdefFormatable.get(tag) ?: error("此标签不支持 NDEF 写入")
                formatable.connect()
                try {
                    formatable.format(message)
                } finally {
                    formatable.close()
                }
            }
            check(readLocationId(tag) == locationId) { "写入后校验失败，请重新贴近标签" }
            _events.tryEmit(Event.WriteResult(locationId, true, "写入并校验成功"))
        } catch (error: Exception) {
            _events.tryEmit(Event.WriteResult(locationId, false, error.message ?: "NFC 写入失败"))
        }
    }

    private fun readLocationId(tag: Tag): String? {
        return try {
            val ndef = Ndef.get(tag) ?: return null
            ndef.connect()
            try {
                val message = ndef.ndefMessage ?: ndef.cachedNdefMessage ?: return null
                message.records.firstNotNullOfOrNull { record ->
                    if (
                        record.tnf != NdefRecord.TNF_MIME_MEDIA ||
                        record.type.toString(StandardCharsets.US_ASCII) != MIME_TYPE
                    ) null else {
                        record.payload.toString(StandardCharsets.UTF_8)
                            .takeIf { it.startsWith(PREFIX) }
                            ?.removePrefix(PREFIX)
                            ?.takeIf { it.isNotBlank() }
                    }
                }
            } finally {
                ndef.close()
            }
        } catch (_: Exception) {
            null
        }
    }
}
