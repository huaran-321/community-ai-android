package com.community.gov.core.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 弱网兜底：表单草稿按 key 落本地，进程被杀/断网回来能接着填。
 * 只存 JSON 字符串，序列化交给各模块自己的 @Serializable 数据类。
 */
object DraftStore {

    private fun dir(context: Context): File {
        val d = File(context.filesDir, "drafts")
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun fileOf(context: Context, key: String): File =
        File(dir(context), key.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json")

    fun save(context: Context, key: String, json: String): Boolean = try {
        fileOf(context, key).writeText(json)
        true
    } catch (e: Exception) {
        false
    }

    fun load(context: Context, key: String): String? = try {
        val f = fileOf(context, key)
        if (f.exists()) f.readText().ifBlank { null } else null
    } catch (e: Exception) {
        null
    }

    fun has(context: Context, key: String): Boolean = load(context, key) != null

    fun savedAtText(context: Context, key: String): String? = try {
        val f = fileOf(context, key)
        if (!f.exists()) null else SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(f.lastModified()))
    } catch (e: Exception) {
        null
    }

    fun clear(context: Context, key: String) {
        try {
            fileOf(context, key).delete()
        } catch (e: Exception) {
        }
    }

    fun clearAll(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }
}
