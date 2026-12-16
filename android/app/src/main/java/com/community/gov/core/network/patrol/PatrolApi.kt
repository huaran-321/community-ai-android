package com.community.gov.core.network.patrol

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** §11.2 联防队点位：队员只返回本片区启用点位。 */
@Serializable
data class TeamPointDto(
    val id: String = "",
    val name: String = "",
    @SerialName("area_id") val areaId: String = "",
    val status: String = "ENABLED",
)

/** §11.3 签到台账记录：签退后 checkout_at 与 status 才变化。 */
@Serializable
data class TeamCheckinDto(
    val id: String = "",
    @SerialName("member_id") val memberId: String = "",
    @SerialName("member_name") val memberName: String = "",
    @SerialName("point_id") val pointId: String = "",
    @SerialName("point_name") val pointName: String = "",
    @SerialName("area_id") val areaId: String = "",
    @SerialName("checkin_at") val checkinAt: String? = null,
    @SerialName("checkout_at") val checkoutAt: String? = null,
    val status: String = "",
    @SerialName("checkin_photo_file_id") val checkinPhotoFileId: String? = null,
    @SerialName("checkout_photo_file_id") val checkoutPhotoFileId: String? = null,
    val remark: String = "",
    @SerialName("created_at") val createdAt: String? = null,
)

/** §11.4 异常上报台账记录：incident_no 为后端生成的业务单号。 */
@Serializable
data class TeamIncidentDto(
    val id: String = "",
    @SerialName("incident_no") val incidentNo: String = "",
    val title: String = "",
    val description: String = "",
    val status: String = "OPEN",
    @SerialName("point_id") val pointId: String? = null,
    @SerialName("point_name") val pointName: String = "",
    @SerialName("photo_file_ids") val photoFileIds: List<String> = emptyList(),
    @SerialName("created_at") val createdAt: String? = null,
)

/** §11.3 签到请求：point_id 必填，照片必须是已上传的 file_id。 */
@Serializable
data class TeamCheckInRequest(
    @SerialName("point_id") val pointId: String,
    @SerialName("photo_file_id") val photoFileId: String? = null,
    val remark: String = "",
)

/** §11.3 签退请求：后端按当前队员未签退记录自动匹配点位。 */
@Serializable
data class TeamCheckOutRequest(
    @SerialName("photo_file_id") val photoFileId: String? = null,
    val remark: String = "",
)

/** §11.4 异常上报请求：title/description 必填，photo_file_ids 最多 9 个。 */
@Serializable
data class TeamIncidentRequest(
    @SerialName("point_id") val pointId: String? = null,
    val title: String,
    val description: String,
    @SerialName("photo_file_ids") val photoFileIds: List<String> = emptyList(),
)

/**
 * §11 联防队接口（v1.6）。
 * path 一律相对形式，baseUrl 由 [ApiClient] 拼接。
 */
class PatrolApi(private val api: ApiClient) {

    /** 照片上传（PhotoUpload）需要同一份 ApiClient 与 token。 */
    val client: ApiClient get() = api

    /** §11.2 GET /api/v1/team/points?keyword=&status=ENABLED&area_id=&page=&size= */
    suspend fun points(
        keyword: String? = null,
        areaId: String? = null,
        page: Int = 1,
        size: Int = 50,
    ): ApiResult<List<TeamPointDto>> =
        api.pageJson(
            PATH_POINTS,
            mapOf(
                "keyword" to keyword,
                "status" to STATUS_ENABLED,
                "area_id" to areaId,
                "page" to page.toString(),
                "size" to size.toString(),
            ),
            TeamPointDto.serializer(),
        ).map { it.items }

    /** §11.3 POST /api/v1/team/checkins/check-in —— 已有未签退记录时后端返回 40904。 */
    suspend fun checkIn(pointId: String, photoFileId: String?, remark: String): ApiResult<TeamCheckinDto> =
        api.postJson(
            PATH_CHECK_IN,
            api.encoder.encodeToString(TeamCheckInRequest.serializer(), TeamCheckInRequest(pointId, photoFileId, remark)),
            TeamCheckinDto.serializer(),
        )

    /** §11.3 POST /api/v1/team/checkins/check-out —— 无未签退记录时后端返回 42201。 */
    suspend fun checkOut(photoFileId: String?, remark: String): ApiResult<TeamCheckinDto> =
        api.postJson(
            PATH_CHECK_OUT,
            api.encoder.encodeToString(TeamCheckOutRequest.serializer(), TeamCheckOutRequest(photoFileId, remark)),
            TeamCheckinDto.serializer(),
        )

    /** §11.3 GET /api/v1/team/checkins?status=&date_from=&date_to=&page=&size=（队员只看本人）。 */
    suspend fun checkIns(
        status: String? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        page: Int = 1,
        size: Int = 50,
    ): ApiResult<List<TeamCheckinDto>> =
        api.pageJson(
            PATH_CHECK_INS,
            mapOf(
                "status" to status,
                "date_from" to dateFrom,
                "date_to" to dateTo,
                "page" to page.toString(),
                "size" to size.toString(),
            ),
            TeamCheckinDto.serializer(),
        ).map { it.items }

    /** §11.4 GET /api/v1/team/incidents?status=&date_from=&date_to=&keyword=&page=&size= */
    suspend fun incidents(
        status: String? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        keyword: String? = null,
        page: Int = 1,
        size: Int = 50,
    ): ApiResult<List<TeamIncidentDto>> =
        api.pageJson(
            PATH_INCIDENTS,
            mapOf(
                "status" to status,
                "date_from" to dateFrom,
                "date_to" to dateTo,
                "keyword" to keyword,
                "page" to page.toString(),
                "size" to size.toString(),
            ),
            TeamIncidentDto.serializer(),
        ).map { it.items }

    /** §11.4 POST /api/v1/team/incidents —— 照片先走 PhotoUpload 换 file_id，最多 9 个。 */
    suspend fun reportIncident(
        title: String,
        description: String,
        pointId: String? = null,
        photoFileIds: List<String> = emptyList(),
    ): ApiResult<TeamIncidentDto> =
        api.postJson(
            PATH_INCIDENTS,
            api.encoder.encodeToString(
                TeamIncidentRequest.serializer(),
                TeamIncidentRequest(pointId, title, description, photoFileIds),
            ),
            TeamIncidentDto.serializer(),
        )

    companion object {
        const val PATH_POINTS = "api/v1/team/points"
        const val PATH_CHECK_IN = "api/v1/team/checkins/check-in"
        const val PATH_CHECK_OUT = "api/v1/team/checkins/check-out"
        const val PATH_CHECK_INS = "api/v1/team/checkins"
        const val PATH_INCIDENTS = "api/v1/team/incidents"

        /** §11.2 页面上只展示启用点位。 */
        const val STATUS_ENABLED = "ENABLED"

        const val BIZ_TYPE_CHECK_IN = "team_checkin"
        const val BIZ_TYPE_CHECK_OUT = "team_checkout"
        const val BIZ_TYPE_INCIDENT = "team_incident"

        /** §11.4 单次上报照片上限。 */
        const val MAX_INCIDENT_PHOTOS = 9
    }
}
