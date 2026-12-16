package com.community.gov.feature.patrol

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.community.gov.app.AppContainer
import com.community.gov.core.data.Loadable
import com.community.gov.core.data.PatrolRepository
import com.community.gov.core.data.remote.RemotePatrolRepository
import com.community.gov.core.model.ShiftRecord
import com.community.gov.core.model.ShiftType
import com.community.gov.core.model.TeamIncident
import com.community.gov.core.model.TeamPoint
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.patrol.TeamCheckinDto
import com.community.gov.core.util.TimeText
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Date
import java.util.Locale

/** §11.3 checkin_status 后端枚举码。 */
object CheckinStatus {
    const val CHECKED_IN = "CHECKED_IN"
    const val CHECKED_OUT = "CHECKED_OUT"
}

/** §11.4 team_incident_status 后端枚举码。 */
object IncidentStatus {
    const val OPEN = "OPEN"
    const val HANDLED = "HANDLED"
    const val CLOSED = "CLOSED"
}

/** 后端枚举码 -> 页面文案（页面里不出现中文码判断）。 */
fun checkinStatusText(code: String): String = when (code) {
    CheckinStatus.CHECKED_IN -> "在岗中"
    CheckinStatus.CHECKED_OUT -> "已签退"
    else -> code.ifBlank { "未知状态" }
}

fun incidentStatusText(code: String): String = when (code) {
    IncidentStatus.OPEN -> "待处置"
    IncidentStatus.HANDLED -> "已处置"
    IncidentStatus.CLOSED -> "已关闭"
    else -> code.ifBlank { "未知状态" }
}

fun checkinStatusTone(code: String): TodoTone = when (code) {
    CheckinStatus.CHECKED_IN -> TodoTone.WARNING
    else -> TodoTone.INFO
}

fun incidentStatusTone(code: String): TodoTone = when (code) {
    IncidentStatus.OPEN -> TodoTone.DANGER
    IncidentStatus.HANDLED -> TodoTone.WARNING
    else -> TodoTone.INFO
}

/** 打卡台账的一行：远端 CHECKED_IN/CHECKED_OUT 记录，离线由样例班次映射（时间文案已格式化）。 */
data class PatrolCheckinRow(
    val id: String,
    val pointName: String,
    val areaId: String,
    val statusCode: String,
    val checkinText: String,
    val checkoutText: String? = null,
    val checkinAt: String? = null,
    val checkoutAt: String? = null,
    val remark: String = "",
    val photoCount: Int = 0,
) {
    val onDuty: Boolean get() = statusCode == CheckinStatus.CHECKED_IN
}

/**
 * 联防队模块共享状态：E1 选点与备注、台账推导的在岗/下岗、离线演示用的本地叠加。
 * 真实模式下一切以后端台账（/api/v1/team/checkins）为准，本地不伪造时间。
 */
object PatrolUiState {

    private var seq = 100

    /** 只有装配了 RemotePatrolRepository 时非空；离线样例永远为 null。 */
    private val remote: RemotePatrolRepository?
        get() = runCatching { AppContainer.patrol as? RemotePatrolRepository }.getOrNull()

    private val repo: PatrolRepository?
        get() = runCatching { AppContainer.patrol }.getOrNull()

    private val fallbackPoints = Loadable(emptyList<TeamPoint>())
    private val fallbackIncidents = Loadable(emptyList<TeamIncident>())
    private val fallbackShifts = Loadable(emptyList<ShiftRecord>())

    /** §11.2 点位（两种模式都由仓库提供）。 */
    val pointsState: Loadable<List<TeamPoint>>
        get() = repo?.pointsState ?: fallbackPoints

    /** §11.4 异常上报台账（两种模式都由仓库提供）。 */
    val incidentsState: Loadable<List<TeamIncident>>
        get() = repo?.incidentsState ?: fallbackIncidents

    /** 远端打卡台账（离线为 null，页面改读 [sampleLedger]）。 */
    val remoteLedger: Loadable<List<TeamCheckinDto>>?
        get() = remote?.checkinsState

    /** 离线样例台账：Fake 的班次列表。 */
    val sampleLedger: Loadable<List<ShiftRecord>>
        get() = repo?.shiftsState ?: fallbackShifts

    // ---------- E1 本地表单状态 ----------

    /** E1 已选点位（未选则签到按钮禁用）。 */
    var selectedPointId by mutableStateOf<String?>(null)
        private set

    var checkinRemark by mutableStateOf("")

    fun selectPoint(id: String) {
        selectedPointId = id
    }

    fun selectedPoint(): TeamPoint? = pointsState.data.firstOrNull { it.id == selectedPointId }

    fun clearSelection() {
        selectedPointId = null
        checkinRemark = ""
    }

    /** 切换账号 / 登出时清空：这个 object 是进程级单例，不清会把上一个人的打卡与异常带给下一个人。 */
    fun clear() {
        clearSelection()
        localRows.clear()
        localCheckouts.clear()
        localIncidents.clear()
        seq = 100
    }

    // ---------- 离线演示叠加（真实模式不使用） ----------

    private val localRows = mutableStateListOf<PatrolCheckinRow>()
    private val localCheckouts = mutableStateMapOf<String, String>()
    private val localIncidents = mutableStateListOf<TeamIncident>()

    // ---------- 台账 ----------

    /** 打卡台账（最新在前）：远端读 /api/v1/team/checkins，离线读样例班次。 */
    fun rows(): List<PatrolCheckinRow> {
        val load = remoteLedger ?: return rowsOfSample(sampleLedger.data)
        return rowsOf(load.data)
    }

    fun rowsOf(dtos: List<TeamCheckinDto>): List<PatrolCheckinRow> =
        localRows + dtos.sortedByDescending { it.checkinAt.orEmpty() }.map { it.toRow() }

    fun rowsOfSample(shifts: List<ShiftRecord>): List<PatrolCheckinRow> =
        localRows + shifts.map { shift ->
            val checkout = localCheckouts[shift.id]
            shift.toRow().let { row ->
                if (checkout != null) row.copy(statusCode = CheckinStatus.CHECKED_OUT, checkoutText = checkout) else row
            }
        }

    /** 异常上报列表（离线叠加本地新增，真实模式直接用后端台账）。 */
    fun incidents(): List<TeamIncident> =
        if (remote != null) incidentsState.data else localIncidents + incidentsState.data

    val latest: PatrolCheckinRow?
        get() = rows().firstOrNull()

    val onDuty: Boolean get() = latest?.onDuty == true

    val signedOut: Boolean get() = latest?.statusCode == CheckinStatus.CHECKED_OUT

    fun statusText(): String = when {
        onDuty -> "在岗中"
        signedOut -> "已下岗"
        else -> "未上岗"
    }

    fun nowText(): String = "今天 " + SimpleDateFormat("HH:mm", Locale.CHINA).format(Date())

    /** 当班（或最近一班）时长；台账没有 ISO 时间时显示 —，不做假数字。 */
    fun dutyDurationText(): String {
        val row = latest ?: return "—"
        val start = parseMillis(row.checkinAt) ?: return "—"
        val end = parseMillis(row.checkoutAt)
            ?: if (row.statusCode == CheckinStatus.CHECKED_IN) System.currentTimeMillis() else return "—"
        return formatDuration(end - start)
    }

    // ---------- 写操作 ----------

    /** 上岗签到：成功返回提示文案（点位名 + 时间），失败返回后端错误文案。 */
    suspend fun checkIn(pointId: String, photoPath: String?, remark: String): ApiResult<String> {
        val point = pointsState.data.firstOrNull { it.id == pointId }
        val name = point?.name ?: ""
        val api = remote
        if (api == null) {
            val fake = repo ?: return ApiResult.Net("联防队仓库未装配")
            return when (val result = fake.checkIn(pointId, photoPath, remark)) {
                is ApiResult.Ok -> {
                    val time = nowText()
                    localRows.add(
                        0,
                        PatrolCheckinRow(
                            id = "L-" + (++seq),
                            pointName = name,
                            areaId = point?.areaId.orEmpty(),
                            statusCode = CheckinStatus.CHECKED_IN,
                            checkinText = time,
                            remark = remark,
                            photoCount = if (photoPath == null) 0 else 1,
                        ),
                    )
                    clearSelection()
                    ApiResult.Ok("已在「${name}」签到 · $time")
                }
                is ApiResult.Err -> ApiResult.Err(result.code, result.message, result.retryAfter)
                is ApiResult.Net -> ApiResult.Net(result.detail)
            }
        }
        return when (val result = api.checkIn(pointId, photoPath, remark)) {
            is ApiResult.Ok -> {
                api.checkinsState.refresh()
                val row = api.checkinsState.data.maxByOrNull { it.checkinAt.orEmpty() }?.toRow()
                clearSelection()
                ApiResult.Ok("已在「${row?.pointName ?: name}」签到 · ${row?.checkinText ?: nowText()}")
            }
            is ApiResult.Err -> ApiResult.Err(result.code, result.message, result.retryAfter)
            is ApiResult.Net -> ApiResult.Net(result.detail)
        }
    }

    /** 下岗签退：后端按未签退记录自动匹配点位。 */
    suspend fun checkOut(photoPath: String?, remark: String): ApiResult<String> {
        val api = remote
        if (api == null) {
            val fake = repo ?: return ApiResult.Net("联防队仓库未装配")
            return when (val result = fake.checkOut(photoPath, remark)) {
                is ApiResult.Ok -> {
                    val time = nowText()
                    val row = latest
                    if (row != null) {
                        val index = localRows.indexOfFirst { it.id == row.id }
                        if (index >= 0) {
                            localRows[index] = localRows[index].copy(statusCode = CheckinStatus.CHECKED_OUT, checkoutText = time)
                        } else {
                            localCheckouts[row.id] = time
                        }
                    }
                    val name = row?.pointName.orEmpty()
                    ApiResult.Ok(if (name.isBlank()) "已签退 · $time" else "已签退 · $time（$name）")
                }
                is ApiResult.Err -> ApiResult.Err(result.code, result.message, result.retryAfter)
                is ApiResult.Net -> ApiResult.Net(result.detail)
            }
        }
        return when (val result = api.checkOut(photoPath, remark)) {
            is ApiResult.Ok -> {
                api.checkinsState.refresh()
                val row = api.checkinsState.data.maxByOrNull { it.checkinAt.orEmpty() }?.toRow()
                ApiResult.Ok("已签退 · ${row?.checkoutText ?: nowText()}（${row?.pointName.orEmpty()}）")
            }
            is ApiResult.Err -> ApiResult.Err(result.code, result.message, result.retryAfter)
            is ApiResult.Net -> ApiResult.Net(result.detail)
        }
    }

    /** 异常上报：成功返回后端单号（incident_no）。 */
    suspend fun reportIncident(
        title: String,
        description: String,
        pointId: String?,
        photos: List<String>,
    ): ApiResult<String> {
        val api = remote
        if (api == null) {
            val fake = repo ?: return ApiResult.Net("联防队仓库未装配")
            return when (val result = fake.reportIncident(title, description, pointId, photos)) {
                is ApiResult.Ok -> {
                    val point = pointsState.data.firstOrNull { it.id == pointId }
                    localIncidents.add(
                        0,
                        TeamIncident(
                            id = result.data,
                            title = title.trim(),
                            description = description.trim(),
                            status = IncidentStatus.OPEN,
                            pointName = point?.name.orEmpty(),
                            createdAt = "",
                            timeText = nowText(),
                            photoCount = photos.size,
                        ),
                    )
                    ApiResult.Ok(result.data)
                }
                is ApiResult.Err -> ApiResult.Err(result.code, result.message, result.retryAfter)
                is ApiResult.Net -> ApiResult.Net(result.detail)
            }
        }
        return when (val result = api.reportIncident(title, description, pointId, photos)) {
            is ApiResult.Ok -> {
                api.incidentsState.refresh()
                ApiResult.Ok(result.data)
            }
            is ApiResult.Err -> ApiResult.Err(result.code, result.message, result.retryAfter)
            is ApiResult.Net -> ApiResult.Net(result.detail)
        }
    }

    // ---------- 映射 ----------

    private fun TeamCheckinDto.toRow(): PatrolCheckinRow = PatrolCheckinRow(
        id = id,
        pointName = pointName,
        areaId = areaId,
        statusCode = status,
        checkinText = TimeText.iso(checkinAt),
        checkoutText = checkoutAt?.let { TimeText.iso(it) },
        checkinAt = checkinAt,
        checkoutAt = checkoutAt,
        remark = remark,
        photoCount = listOfNotNull(checkinPhotoFileId, checkoutPhotoFileId).size,
    )

    private fun ShiftRecord.toRow(): PatrolCheckinRow = PatrolCheckinRow(
        id = id,
        pointName = locationText,
        areaId = area,
        statusCode = if (type == ShiftType.ON_DUTY) CheckinStatus.CHECKED_IN else CheckinStatus.CHECKED_OUT,
        checkinText = timeText,
    )

    private fun parseMillis(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }.getOrElse {
            runCatching { Instant.parse(raw).toEpochMilli() }.getOrNull()
        }
    }

    private fun formatDuration(millis: Long): String {
        if (millis <= 0L) return "—"
        val minutes = millis / 60000L
        val hours = minutes / 60L
        val rest = minutes % 60L
        return if (hours > 0L) "$hours 小时 $rest 分钟" else "$rest 分钟"
    }
}
