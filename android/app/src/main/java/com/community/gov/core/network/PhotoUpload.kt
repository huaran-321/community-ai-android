package com.community.gov.core.network

import java.io.File

/**
 * 把本地照片（ImageStore 落盘的路径）上传成后端的 file_id。
 * 后端所有照片字段（photo_file_ids / photo_file_id / voucher_files）都只收 file_id。
 */
object PhotoUpload {

    /** 单张上传；失败原样返回错误（含 40301 无 file:upload 的情形）。 */
    suspend fun upload(api: ApiClient, path: String, bizType: String? = null): ApiResult<String> {
        val file = File(path)
        if (!file.exists() || file.length() == 0L) return ApiResult.Err(40001, "照片文件不存在或为空：$path")
        val bytes = runCatching { file.readBytes() }.getOrElse {
            return ApiResult.Err(40001, "读取照片失败：" + (it.message ?: path))
        }
        val name = file.name.ifBlank { "photo.jpg" }
        val mime = when (file.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        return when (val result = api.uploadFile(bytes, name, mime, bizType)) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.id)
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    /** 批量上传（保序）；任一失败即中断并返回该错误。 */
    suspend fun uploadAll(api: ApiClient, paths: List<String>, bizType: String? = null): ApiResult<List<String>> {
        val ids = ArrayList<String>(paths.size)
        for (path in paths) {
            when (val one = upload(api, path, bizType)) {
                is ApiResult.Ok -> ids.add(one.data)
                is ApiResult.Err -> return one
                is ApiResult.Net -> return one
            }
        }
        return ApiResult.Ok(ids)
    }
}
