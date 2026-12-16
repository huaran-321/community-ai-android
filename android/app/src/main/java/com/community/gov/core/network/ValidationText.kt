package com.community.gov.core.network

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * 42201 的 data 是后端校验明细（field / message）。界面只展示中文短句，
 * 字段路径与英文原文留在网络日志里，避免把 `body.patrol_type Field required` 直接甩给用户（DEF-03）。
 */
internal object ValidationText {

    /** 后端字段路径 → 中文标签；未登记的字段不展示路径，只展示消息。 */
    private val labels = mapOf(
        "patrol_type" to "巡查类型",
        "category" to "巡查类别",
        "area_id" to "片区",
        "location" to "地点",
        "description" to "描述",
        "point_id" to "点位",
        "remark" to "备注",
        "title" to "标题",
        "hazard_type" to "隐患类型",
        "level" to "隐患等级",
        "status" to "状态",
        "bill_id" to "账单",
        "order_id" to "订单",
        "amount_fen" to "金额（分）",
        "photo_file_ids" to "照片",
        "file_ids" to "附件",
        "read_ids" to "提醒",
        "keyword" to "关键词",
        "date_from" to "开始日期",
        "date_to" to "结束日期",
        "page" to "页码",
        "size" to "每页条数",
    )

    /** 只取路径最后一段：body.patrol_type / query.size 都落到同一个标签表。 */
    fun labelOf(field: String?): String? {
        val key = field?.trim()?.substringAfterLast('.')?.takeIf { it.isNotBlank() } ?: return null
        return labels[key]
    }

    /** pydantic 常见英文校验消息 → 中文；认不出的原样返回（宁可保留原文，也不要吞掉信息）。 */
    fun translate(message: String): String {
        val raw = message.trim()
        val lower = raw.lowercase()
        return when {
            lower == "field required" -> "必填"
            lower.startsWith("string should have at least") -> "至少 " + digits(raw) + " 个字符"
            lower.startsWith("string should have at most") -> "最多 " + digits(raw) + " 个字符"
            lower.contains("string too short") -> "长度不足"
            lower.contains("string too long") -> "长度超限"
            lower.startsWith("input should be a valid integer") -> "需为整数"
            lower.startsWith("input should be a valid number") ||
                lower.startsWith("input should be a valid float") -> "需为数字"
            lower.startsWith("input should be a valid boolean") -> "需为是/否"
            lower.startsWith("input should be a valid string") -> "需为文本"
            lower.startsWith("input should be a valid list") -> "需为数组"
            lower.contains("extra fields not permitted") -> "存在多余字段"
            lower.startsWith("value is not a valid") -> "取值不合法"
            lower.startsWith("input should be") -> "取值不合法"
            else -> raw
        }
    }

    fun humanize(field: String?, message: String): String {
        val text = translate(message)
        val label = labelOf(field) ?: return text
        return label + " " + text
    }

    /** 校验明细 → 一句话；超过 [limit] 条时补「等 N 项」。 */
    fun summarize(data: JsonElement?, limit: Int = 3): String? {
        val array = data as? JsonArray ?: return null
        val parts = array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val message = obj["message"]?.toString()?.trim('"')?.trim().orEmpty()
            if (message.isBlank()) return@mapNotNull null
            humanize(obj["field"]?.toString()?.trim('"'), message)
        }
        if (parts.isEmpty()) return null
        val head = parts.take(limit).joinToString("；")
        return if (parts.size > limit) head + " 等 " + parts.size + " 项" else head
    }

    private fun digits(text: String): String = Regex("\\d+").find(text)?.value.orEmpty()
}
