package com.community.gov.core.network

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 最近的网络请求环形缓冲，供「设置 → 网络日志」排查联调问题。
 * 只保留最近的 CAP 条；request_id 由后端返回，报障时直接给对方这个值。
 */
object NetworkLog {

    data class Entry(
        val id: Long,
        val at: Long,
        val method: String,
        val path: String,
        val status: Int = 0,
        val ms: Long = 0,
        val code: Int? = null,
        val requestId: String? = null,
        val note: String? = null,
    ) {
        val timeText: String
            get() = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date(at))

        val ok: Boolean get() = status in 200..299 && (code == null || code == 0)

        val headline: String
            get() = method + " " + path
    }

    private const val CAP = 60

    var entries by mutableStateOf<List<Entry>>(emptyList())
        private set

    private var seq = 0L

    fun begin(method: String, path: String): Long {
        seq += 1
        val entry = Entry(id = seq, at = System.currentTimeMillis(), method = method, path = path)
        entries = (listOf(entry) + entries).take(CAP)
        return entry.id
    }

    fun finish(id: Long, status: Int, ms: Long) = update(id) { it.copy(status = status, ms = ms) }

    fun fail(id: Long, ms: Long, note: String) = update(id) { it.copy(ms = ms, note = note) }

    fun detail(id: Long, code: Int?, requestId: String?, note: String? = null) =
        update(id) { it.copy(code = code, requestId = requestId ?: it.requestId, note = note ?: it.note) }

    fun clear() {
        entries = emptyList()
    }

    private fun update(id: Long, block: (Entry) -> Entry) {
        if (entries.none { it.id == id }) return
        entries = entries.map { if (it.id == id) block(it) else it }
    }
}
