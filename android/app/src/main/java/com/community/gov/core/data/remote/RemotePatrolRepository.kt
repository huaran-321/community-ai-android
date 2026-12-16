package com.community.gov.core.data.remote

import com.community.gov.core.data.Loadable
import com.community.gov.core.data.PatrolRepository
import com.community.gov.core.model.PatrolLog
import com.community.gov.core.model.ShiftRecord
import com.community.gov.core.model.ShiftType
import com.community.gov.core.model.TeamIncident
import com.community.gov.core.model.TeamPoint
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.PhotoUpload
import com.community.gov.core.network.patrol.PatrolApi
import com.community.gov.core.network.patrol.TeamCheckinDto
import com.community.gov.core.network.patrol.TeamIncidentDto
import com.community.gov.core.network.patrol.TeamPointDto
import com.community.gov.core.util.TimeText

/**
 * 联防队远端仓库（契约 v1.6 §11）：DTO -> 域模型映射，页面文案由 feature/patrol 决定。
 * 照片一律先经 [PhotoUpload] 换成 file_id 再提交，签到/签退各单张、异常上报多张。
 */
class RemotePatrolRepository(private val api: PatrolApi) : PatrolRepository {

    /**
     * §11.3 打卡台账：页面推导「在岗/已下岗」与打卡登记列表的真实来源。
     * 冻结接口的 shiftsState 由同一个接口派生（旧班次视图），本状态保留完整字段。
     */
    val checkinsState: Loadable<List<TeamCheckinDto>> =
        Loadable<List<TeamCheckinDto>>(emptyList()) { api.checkIns() }

    /** §11.2 本片区启用点位。 */
    override val pointsState: Loadable<List<TeamPoint>> =
        Loadable<List<TeamPoint>>(emptyList()) {
            when (val result = api.points()) {
                is ApiResult.Ok -> ApiResult.Ok(result.data.map { it.toModel() })
                is ApiResult.Err -> result
                is ApiResult.Net -> result
            }
        }

    /** §11.4 本人异常上报台账。 */
    override val incidentsState: Loadable<List<TeamIncident>> =
        Loadable<List<TeamIncident>>(emptyList()) {
            when (val result = api.incidents()) {
                is ApiResult.Ok -> ApiResult.Ok(result.data.map { it.toModel() })
                is ApiResult.Err -> result
                is ApiResult.Net -> result
            }
        }

    /** 冻结接口要求班次视图：由打卡台账派生（CHECKED_IN -> ON_DUTY），不再请求不存在的 /patrol/shifts。 */
    override val shiftsState: Loadable<List<ShiftRecord>> =
        Loadable<List<ShiftRecord>>(emptyList()) {
            when (val result = api.checkIns()) {
                is ApiResult.Ok -> ApiResult.Ok(result.data.sortedByDescending { it.checkinAt.orEmpty() }.map { it.toShift() })
                is ApiResult.Err -> result
                is ApiResult.Net -> result
            }
        }

    /**
     * v1.6 §11 没有独立巡查记录接口（巡查描述并入异常上报），
     * 保留冻结接口成员但不再发请求，页面也不再展示该列表。
     */
    override val logsState: Loadable<List<PatrolLog>> = Loadable(emptyList())

    override fun shifts(): List<ShiftRecord> = shiftsState.data

    override fun logs(): List<PatrolLog> = logsState.data

    override fun reload() {
        pointsState.reload()
        checkinsState.reload()
        incidentsState.reload()
    }

    override suspend fun checkIn(pointId: String, photoPath: String?, remark: String): ApiResult<Unit> =
        when (val photos = uploadPhotos(listOfNotNull(photoPath), PatrolApi.BIZ_TYPE_CHECK_IN)) {
            is ApiResult.Ok -> api.checkIn(pointId, photos.data.firstOrNull(), remark.trim()).asUnit()
            is ApiResult.Err -> ApiResult.Err(photos.code, photos.message, photos.retryAfter)
            is ApiResult.Net -> ApiResult.Net(photos.detail)
        }

    override suspend fun checkOut(photoPath: String?, remark: String): ApiResult<Unit> =
        when (val photos = uploadPhotos(listOfNotNull(photoPath), PatrolApi.BIZ_TYPE_CHECK_OUT)) {
            is ApiResult.Ok -> api.checkOut(photos.data.firstOrNull(), remark.trim()).asUnit()
            is ApiResult.Err -> ApiResult.Err(photos.code, photos.message, photos.retryAfter)
            is ApiResult.Net -> ApiResult.Net(photos.detail)
        }

    override suspend fun reportIncident(
        title: String,
        description: String,
        pointId: String?,
        photos: List<String>,
    ): ApiResult<String> =
        when (val uploaded = uploadPhotos(photos.take(PatrolApi.MAX_INCIDENT_PHOTOS), PatrolApi.BIZ_TYPE_INCIDENT)) {
            is ApiResult.Ok -> when (val result = api.reportIncident(title.trim(), description.trim(), pointId, uploaded.data)) {
                is ApiResult.Ok -> ApiResult.Ok(result.data.incidentNo.ifBlank { result.data.id })
                is ApiResult.Err -> result
                is ApiResult.Net -> result
            }
            is ApiResult.Err -> ApiResult.Err(uploaded.code, uploaded.message, uploaded.retryAfter)
            is ApiResult.Net -> ApiResult.Net(uploaded.detail)
        }

    private suspend fun uploadPhotos(paths: List<String>, bizType: String): ApiResult<List<String>> {
        val valid = paths.filter { it.isNotBlank() }
        if (valid.isEmpty()) return ApiResult.Ok(emptyList())
        return PhotoUpload.uploadAll(api.client, valid, bizType)
    }

    private fun <T> ApiResult<T>.asUnit(): ApiResult<Unit> = when (this) {
        is ApiResult.Ok -> ApiResult.Ok(Unit)
        is ApiResult.Err -> this
        is ApiResult.Net -> this
    }

    private fun TeamPointDto.toModel(): TeamPoint =
        TeamPoint(id = id, name = name, areaId = areaId, status = status)

    /** id 取业务单号 incident_no（台账展示用；uuid 只在详情接口需要，本期不使用）。 */
    private fun TeamIncidentDto.toModel(): TeamIncident = TeamIncident(
        id = incidentNo.ifBlank { id },
        title = title,
        description = description,
        status = status,
        pointName = pointName,
        createdAt = createdAt.orEmpty(),
        timeText = TimeText.iso(createdAt),
        photoCount = photoFileIds.size,
    )

    private fun TeamCheckinDto.toShift(): ShiftRecord = ShiftRecord(
        id = id,
        type = if (status == CHECKED_IN) ShiftType.ON_DUTY else ShiftType.OFF_DUTY,
        timeText = TimeText.iso(checkoutAt ?: checkinAt),
        area = areaId,
        locationText = pointName,
    )

    private companion object {
        const val CHECKED_IN = "CHECKED_IN"
    }
}
