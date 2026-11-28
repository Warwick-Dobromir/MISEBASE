package com.culinary.feature.scan.camera

import android.content.Context
import android.os.SystemClock
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.culinary.core.domain.barcode.ScanCapture
import com.culinary.feature.scan.ScanCodeBounds
import com.culinary.feature.scan.ScanCodeCandidate
import com.culinary.feature.scan.ScanCodeSelection
import com.culinary.feature.scan.recognize.BarcodeChecksumValidator
import com.culinary.feature.scan.recognize.BarcodeFrameConsensus
import com.culinary.feature.scan.recognize.BarcodeMultiCodeConsensus
import com.culinary.feature.scan.recognize.BarcodeMultiCodeDecision
import com.culinary.feature.scan.recognize.DetectedBarcode
import com.culinary.feature.scan.recognize.MlKitBarcodeDecoder
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * CameraX 扫码会话（D-013）。
 *
 * 绑定 `Preview` + `ImageAnalysis(KEEP_ONLY_LATEST)`：预览给用户看，分析帧交给
 * [MlKitBarcodeDecoder]。识别到结果只回调一次；真正的去抖与一次性消费在
 * `ScanFrameGate`（纯逻辑），本类只负责"暂停/恢复分析"的物理开关。
 *
 * 相机权限由调用方在进入本会话前取得；权限被拒绝时不应创建本类。
 */
internal class CameraBarcodeSession(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
    private val onCapture: (ScanCapture) -> Unit,
    private val onError: (String) -> Unit,
    private val multiCodeSelectionEnabled: Boolean = false,
    private val onMultipleCodes: (ScanCodeSelection) -> Unit = {},
) {
    private val executor: ExecutorService =
        Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "culinary-scan-analysis") }
    private val decoder = MlKitBarcodeDecoder()
    private val frameConsensus = BarcodeFrameConsensus()
    private val multiCodeConsensus = BarcodeMultiCodeConsensus()
    private val analyzing = AtomicBoolean(false)

    // ML Kit callbacks may outlive analyze() itself; keep only one decode in flight to preserve frame order.
    private val decodingFrame = AtomicBoolean(false)

    // Invalidates decode callbacks that started before a pause/resume transition.
    private val analysisGeneration = AtomicLong(0L)

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null

    private val analyzer =
        ImageAnalysis.Analyzer { image ->
            val frameGeneration = analysisGeneration.get()
            if (!analyzing.get() || !decodingFrame.compareAndSet(false, true)) {
                image.close()
                return@Analyzer
            }
            decoder.decode(
                imageProxy = image,
                onResult = { captures ->
                    try {
                        if (analyzing.get() && analysisGeneration.get() == frameGeneration) {
                            if (multiCodeSelectionEnabled) {
                                when (val decision = multiCodeConsensus.offer(captures, SystemClock.elapsedRealtime())) {
                                    is BarcodeMultiCodeDecision.Single -> {
                                        multiCodeConsensus.reset()
                                        onCapture(decision.candidate.capture)
                                    }
                                    is BarcodeMultiCodeDecision.Multiple -> freezeForCodeSelection(decision.candidates)
                                    null -> Unit
                                }
                            } else {
                                val frameCapture = captures.firstOrNull {
                                    BarcodeChecksumValidator.isValid(it.capture)
                                }?.capture
                                val confirmedCapture = frameConsensus.offer(frameCapture)
                                if (confirmedCapture != null) {
                                    frameConsensus.reset()
                                    onCapture(confirmedCapture)
                                }
                            }
                        }
                    } finally {
                        if (analysisGeneration.get() == frameGeneration) decodingFrame.set(false)
                    }
                },
                onFailure = {
                    try {
                        if (analyzing.get() && analysisGeneration.get() == frameGeneration) {
                            frameConsensus.reset()
                            onError(ERROR_DECODE)
                        }
                    } finally {
                        if (analysisGeneration.get() == frameGeneration) decodingFrame.set(false)
                    }
                },
            )
        }

    /** 绑定后置相机；返回 `false` 表示相机不可用（调用方应回退到手工输入）。 */
    suspend fun start(): Boolean {
        val cameraProvider =
            try {
                awaitProvider()
            } catch (e: ExecutionException) {
                onError("$ERROR_PROVIDER（${e.message ?: "provider error"}）")
                return false
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                onError("$ERROR_PROVIDER（interrupted）")
                return false
            }
        provider = cameraProvider
        val previewUseCase = Preview.Builder().build()
        previewUseCase.setSurfaceProvider(previewView.surfaceProvider)
        preview = previewUseCase
        val imageAnalysis =
            ImageAnalysis
                .Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
        imageAnalysis.setAnalyzer(executor, analyzer)
        analysis = imageAnalysis
        return try {
            cameraProvider.unbindAll()
            camera =
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    previewUseCase,
                    imageAnalysis,
                )
            true
        } catch (e: IllegalArgumentException) {
            onError("$ERROR_BIND（${e.message ?: "configuration rejected"}）")
            false
        } catch (e: IllegalStateException) {
            onError("$ERROR_BIND（${e.message ?: "camera unavailable"}）")
            false
        }
    }

    /**
     * 暂停/恢复识别，但始终保留 CameraX analyzer 绑定。
     *
     * 清除后再 setAnalyzer 会把恢复依赖在 CameraX 分析器重新挂载上；
     * 页面从确认页返回时只切换开关，避免相机仍有预览却不再产出识别帧。
     * generation 同时使暂停前尚未完成的 ML Kit 回调失效，防止旧结果在恢复后误触发。
     */
    fun setActive(active: Boolean) {
        analysisGeneration.incrementAndGet()
        frameConsensus.reset()
        multiCodeConsensus.reset()
        // Release a decode slot left by an in-flight ML Kit task. Its stale callback is
        // generation-guarded and cannot release a newer frame's slot after resume.
        decodingFrame.set(false)
        analyzing.set(active)
    }

    /**
     * Nav destinations can keep their composition while their LifecycleOwner is stopped.
     * CameraX pauses lifecycle-bound use cases in that interval; explicitly rebind on resume
     * so the retained PreviewView and analyzer cannot return in a preview-only state.
     */
    fun onLifecycleResumed(active: Boolean) {
        val cameraProvider = provider
        val previewUseCase = preview
        val imageAnalysis = analysis
        if (cameraProvider == null || previewUseCase == null || imageAnalysis == null) {
            setActive(active)
            return
        }

        analysisGeneration.incrementAndGet()
        frameConsensus.reset()
        multiCodeConsensus.reset()
        decodingFrame.set(false)
        analyzing.set(false)
        runCatching { cameraProvider.unbind(previewUseCase, imageAnalysis) }
        try {
            camera =
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    previewUseCase,
                    imageAnalysis,
                )
            analyzing.set(active)
        } catch (e: IllegalArgumentException) {
            onError("${ERROR_BIND}（${e.message ?: "configuration rejected"}）")
        } catch (e: IllegalStateException) {
            onError("${ERROR_BIND}（${e.message ?: "camera unavailable"}）")
        }
    }

    private fun freezeForCodeSelection(candidates: List<DetectedBarcode>) {
        analysisGeneration.incrementAndGet()
        analyzing.set(false)
        decodingFrame.set(false)
        frameConsensus.reset()
        multiCodeConsensus.reset()
        previewView.post {
            val bitmap = runCatching { previewView.bitmap }.getOrNull()
            if (bitmap == null || candidates.isEmpty()) {
                analyzing.set(true)
                onError("无法冻结当前扫描画面，请重新扫描。")
                return@post
            }
            val frameWidth = candidates.first().frameWidth.toFloat()
            val frameHeight = candidates.first().frameHeight.toFloat()
            if (frameWidth <= 0f || frameHeight <= 0f) {
                analyzing.set(true)
                onError("无法确定条码位置，请重新扫描。")
                return@post
            }
            val scale = maxOf(bitmap.width / frameWidth, bitmap.height / frameHeight)
            val offsetX = (bitmap.width - frameWidth * scale) / 2f
            val offsetY = (bitmap.height - frameHeight * scale) / 2f
            val mapped = candidates.map { candidate ->
                val left = (candidate.left * frameWidth * scale + offsetX).coerceIn(0f, bitmap.width.toFloat())
                val top = (candidate.top * frameHeight * scale + offsetY).coerceIn(0f, bitmap.height.toFloat())
                val right = (candidate.right * frameWidth * scale + offsetX).coerceIn(0f, bitmap.width.toFloat())
                val bottom = (candidate.bottom * frameHeight * scale + offsetY).coerceIn(0f, bitmap.height.toFloat())
                ScanCodeCandidate(candidate.capture, ScanCodeBounds(left, top, right, bottom))
            }.filter { it.bounds.right > it.bounds.left && it.bounds.bottom > it.bounds.top }
            if (mapped.size < 2) {
                analyzing.set(true)
                onError("无法准确标记多个条码，请重新扫描。")
                return@post
            }
            onMultipleCodes(ScanCodeSelection(bitmap, mapped))
        }
    }

    /**
     * 开关手电筒。
     *
     * @return `false` 表示设备没有闪光灯或相机尚未就绪，调用方应提示而不假装成功。
     */
    fun setTorch(on: Boolean): Boolean {
        val activeCamera = camera ?: return false
        if (!activeCamera.cameraInfo.hasFlashUnit()) return false
        activeCamera.cameraControl.enableTorch(on)
        return true
    }

    /** 释放相机与分析资源；释放阶段的失败不影响页面退出，因此不向上抛出。 */
    @Suppress("SwallowedException")
    fun release() {
        analysisGeneration.incrementAndGet()
        analyzing.set(false)
        runCatching { analysis?.clearAnalyzer() }
        runCatching { provider?.unbindAll() }
        runCatching { decoder.close() }
        executor.shutdown()
        analysis = null
        preview = null
        provider = null
        camera = null
    }

    private suspend fun awaitProvider(): ProcessCameraProvider {
        val future = ProcessCameraProvider.getInstance(context)
        return suspendCancellableCoroutine { continuation ->
            future.addListener(
                {
                    try {
                        continuation.resume(future.get())
                    } catch (e: ExecutionException) {
                        continuation.resumeWithException(e)
                    } catch (e: InterruptedException) {
                        continuation.resumeWithException(e)
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
            continuation.invokeOnCancellation { future.cancel(true) }
        }
    }

    private companion object {
        const val ERROR_PROVIDER = "相机服务不可用；可以改用手工输入。"
        const val ERROR_BIND = "无法打开后置相机；可以改用手工输入。"
        const val ERROR_DECODE = "识别失败，请保持稳定并重试，或改用手工输入。"
    }
}
