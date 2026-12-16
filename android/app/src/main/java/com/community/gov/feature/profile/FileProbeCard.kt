package com.community.gov.feature.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import java.security.MessageDigest

/** 文件链路自检：上传 → 取流地址 → 下载 → sha256 比对，对应 M0 的三个文件接口。 */
@Composable
fun FileProbeCard(enabled: Boolean) {
    val api = AppContainer.api
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        result = null
        scope.launch {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            if (bytes == null) {
                result = "读取图片失败"
                busy = false
                return@launch
            }
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            val fileName = "probe-" + System.currentTimeMillis() + ".jpg"
            when (val uploaded = api.uploadFile(bytes, fileName, mime, "inspection", null)) {
                is ApiResult.Ok -> {
                    val file = uploaded.data
                    val lines = mutableListOf<String>()
                    lines += "上传成功 " + file.originalName + " · " + file.size + " B"
                    lines += "file_id " + file.id
                    lines += "sha256 " + file.sha256.take(16) + "…"
                    when (val urlResult = api.fileUrl(file.id)) {
                        is ApiResult.Ok -> {
                            lines += "取流地址有效期 " + urlResult.data.expiresIn + " 秒"
                            when (val downloaded = api.download(urlResult.data.url)) {
                                is ApiResult.Ok -> {
                                    val same = sha256Hex(downloaded.data) == file.sha256
                                    lines += if (same) {
                                        "下载校验一致（" + downloaded.data.size + " B）"
                                    } else {
                                        "下载校验不一致"
                                    }
                                }
                                is ApiResult.Err -> lines += "下载失败：" + downloaded.errorMessage
                                is ApiResult.Net -> lines += "下载失败：" + downloaded.errorMessage
                            }
                        }
                        is ApiResult.Err -> lines += "取流地址失败：" + urlResult.errorMessage
                        is ApiResult.Net -> lines += "取流地址失败：" + urlResult.errorMessage
                    }
                    result = lines.joinToString("\n")
                }
                is ApiResult.Err -> result = "上传失败：" + uploaded.errorMessage
                is ApiResult.Net -> result = uploaded.errorMessage
            }
            busy = false
        }
    }

    SectionCard(title = "附件上传自检") {
        Text(
            "验证 /admin/files 上传 → /admin/files/{id}/url 取流 → /files/{id}/content 下载，并比对 sha256。需要 file:upload 权限。",
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
        )
        Spacer(Modifier.height(8.dp))
        if (!enabled) {
            Text(
                "当前为离线演示，接口未启用。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
        Button(
            onClick = { picker.launch("image/*") },
            enabled = enabled && !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (busy) "上传中…" else "选择图片并上传")
        }
        result?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}

private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { byte ->
        (byte.toInt() and 0xFF).toString(16).padStart(2, '0')
    }
