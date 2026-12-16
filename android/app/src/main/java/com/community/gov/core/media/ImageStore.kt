package com.community.gov.core.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.scale
import java.io.File
import java.io.FileOutputStream

/**
 * 现场照片统一入口：相机原图落地 → 压缩归档到应用私有目录 → 供预览、上传与分享。
 * 页面只拿到"绝对路径字符串"，不看 Uri，避免权限与生命周期问题。
 */
object ImageStore {

    private const val DIR = "photos"
    private const val MAX_EDGE = 1600
    private const val QUALITY = 80

    fun dir(context: Context): File {
        val d = File(context.filesDir, DIR)
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun newCaptureFile(context: Context): File =
        File(dir(context), "cap_" + System.currentTimeMillis() + ".jpg")

    fun uriOf(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    fun releaseUri(context: Context, path: String): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", File(path))

    /** 相机拍到的原图 / 相册选的图，统一压缩归档，返回归档后的绝对路径。 */
    fun importFrom(context: Context, uri: Uri): String? = try {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        if (raw == null) null else writeCompressed(context, raw)
    } catch (e: Exception) {
        null
    }

    fun importFile(context: Context, file: File): String? = try {
        if (!file.exists()) null else writeCompressed(context, file.readBytes())
    } catch (e: Exception) {
        null
    }

    private fun writeCompressed(context: Context, raw: ByteArray): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > MAX_EDGE * 2 || bounds.outHeight / sample > MAX_EDGE * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, opts) ?: return null
        bmp = scaleDown(bmp, MAX_EDGE)
        val target = File(dir(context), "img_" + System.currentTimeMillis() + "_" + (0..999).random() + ".jpg")
        FileOutputStream(target).use { bmp.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        bmp.recycle()
        return target.absolutePath
    }

    private fun scaleDown(bmp: Bitmap, maxEdge: Int): Bitmap {
        val w = bmp.width
        val h = bmp.height
        val longer = maxOf(w, h)
        if (longer <= maxEdge) return bmp
        val ratio = maxEdge.toFloat() / longer.toFloat()
        return bmp.scale((w * ratio).toInt(), (h * ratio).toInt())
    }

    /** 缩略图，用于列表与表单预览（不要在主线程解码大图）。 */
    fun thumbnail(path: String, maxPx: Int = 320): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / sample > maxPx * 2 || bounds.outHeight / sample > maxPx * 2) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (e: Exception) {
        null
    }

    /** 读取 EXIF 拍摄时间，用作"拍摄于"兜底（取不到就返回空）。 */
    fun takenAtText(path: String): String? = try {
        val exif = ExifInterface(path)
        val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
        if (raw == null) null else raw.replace(":", "-").replaceFirst("-", "-").let { formatExif(it) }
    } catch (e: Exception) {
        null
    }

    private fun formatExif(raw: String): String {
        // 2026-11-17 10:41:32 -> 2026-11-17 10:41
        return if (raw.length >= 16) raw.substring(0, 16) else raw
    }

    /** 二维码等生成图：先落 PNG 缓存再经 FileProvider 分享。 */
    fun shareBitmap(context: Context, bitmap: Bitmap, fileName: String, chooserTitle: String = "转发"): Boolean = try {
        val dir = File(context.cacheDir, "share")
        if (!dir.exists()) dir.mkdirs()
        val f = File(dir, fileName)
        FileOutputStream(f).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, chooserTitle))
        true
    } catch (e: Exception) {
        false
    }

    /** 写系统相册：Android 10+ 走 MediaStore，老系统落到应用外部图片目录。 */
    fun saveBitmapToGallery(context: Context, bitmap: Bitmap, fileName: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/社区智治")
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) false else {
                context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                true
            }
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "社区智治")
            if (!dir.exists()) dir.mkdirs()
            FileOutputStream(File(dir, fileName)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            true
        }
    } catch (e: Exception) {
        false
    }

    fun totalBytes(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L

    fun clearAll(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }
}
