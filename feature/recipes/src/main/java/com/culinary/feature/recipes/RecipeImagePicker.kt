package com.culinary.feature.recipes

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.culinary.core.domain.model.PendingRecipeImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 图片来源：系统相机拍摄或系统相册选择，均进入同一图片读取流程。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberRecipeImagePicker(onPicked: (PendingRecipeImage) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSourceSheet by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    fun loadImage(uri: Uri, mimeFallback: String = "image/jpeg") {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes == null || bytes.isEmpty()) null else {
                        PendingRecipeImage(bytes = bytes, mimeType = context.contentResolver.getType(uri) ?: mimeFallback)
                    }
                }.getOrNull()
            }
            loaded?.let(onPicked)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) loadImage(uri)
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val file = cameraFile
        val uri = file?.let { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }
        if (saved && uri != null) loadImage(uri) else file?.delete()
        cameraFile = null
    }

    fun launchCamera() {
        runCatching {
            val directory = File(context.cacheDir, "camera_images").apply { mkdirs() }
            File.createTempFile("recipe_", ".jpg", directory)
        }.onSuccess { file ->
            cameraFile = file
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraLauncher.launch(uri)
        }
    }

    if (showSourceSheet) {
        ModalBottomSheet(onDismissRequest = { showSourceSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text("拍摄照片", Modifier.fillMaxWidth().clickable {
                    showSourceSheet = false
                    launchCamera()
                }.padding(vertical = 18.dp))
                Text("从相册选择", Modifier.fillMaxWidth().clickable {
                    showSourceSheet = false
                    galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }.padding(vertical = 18.dp))
            }
        }
    }
    return { showSourceSheet = true }
}
