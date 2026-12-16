package com.community.gov.ui.components

import com.community.gov.ui.theme.RadiusChip

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.community.gov.core.media.ImageStore
import com.community.gov.ui.theme.DividerSoft
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 现场照片采集：相机直拍 + 相册多选，落盘压缩后只回传路径列表。
 * 抄表、巡查、隐患、打卡、缴费凭证统一复用这一个控件。
 */
@Composable
fun PhotoPickerRow(
    photos: List<String>,
    onPhotosChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
    max: Int = 9,
    label: String = "现场照片",
    hint: String = "最多 " + max + " 张 · 拍照自动带时间与位置",
    onCameraMissing: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pending
        pending = null
        if (ok && file != null) {
            val saved = ImageStore.importFile(context, file)
            file.delete()
            if (saved != null) onPhotosChange((photos + saved).take(max))
        }
    }

    val openCamera: () -> Unit = {
        val file = ImageStore.newCaptureFile(context)
        pending = file
        try {
            takePicture.launch(ImageStore.uriOf(context, file))
        } catch (e: Exception) {
            pending = null
            onCameraMissing?.invoke()
        }
    }

    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) openCamera()
    }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(max.coerceAtLeast(2))
    ) { uris ->
        if (uris.isNullOrEmpty()) return@rememberLauncherForActivityResult
        val room = max - photos.size
        if (room <= 0) return@rememberLauncherForActivityResult
        // 0.7.9 修 A-10：导入与解码是磁盘/CPU 工作，9 张在主线程同步做会 ANR，改到 IO 线程。
        val picked = uris.take(room)
        scope.launch {
            val added = withContext(Dispatchers.IO) { picked.mapNotNull { ImageStore.importFrom(context, it) } }
            if (added.isNotEmpty()) onPhotosChange(photos + added)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.size(6.dp))
            Text(
                photos.size.toString() + "/" + max,
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            photos.forEachIndexed { index, path ->
                PhotoThumb(path = path, onDelete = {
                    onPhotosChange(photos.filterIndexed { i, _ -> i != index })
                })
            }
            if (photos.size < max) {
                AddTile(
                    icon = Icons.Outlined.AddAPhoto,
                    text = "拍照",
                    onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context, Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) openCamera() else askCamera.launch(Manifest.permission.CAMERA)
                    },
                )
                AddTile(
                    icon = Icons.Outlined.PhotoLibrary,
                    text = "相册",
                    onClick = {
                        pickImages.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (denied) "未获得相机权限：可从相册选择，或到系统设置里允许拍照" else hint,
            style = MaterialTheme.typography.bodySmall,
            color = if (denied) MaterialTheme.colorScheme.error else TextTertiary,
        )
    }
}

@Composable
private fun PhotoThumb(path: String, onDelete: () -> Unit) {
    val bitmap: Bitmap? by produceState<Bitmap?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.IO) { ImageStore.thumbnail(path, 240) }
    }
    Box(modifier = Modifier.size(72.dp)) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(RadiusChip))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "现场照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp),
                )
            } else {
                Text("载入中", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(20.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f))
                .clickable { onDelete() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "删除照片",
                tint = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun AddTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(RadiusChip))
            .border(1.dp, DividerSoft, RoundedCornerShape(RadiusChip))
            .clickable { onClick() }
            .padding(top = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = text, tint = TextSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontWeight = FontWeight.Normal)
    }
}
