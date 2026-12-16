package com.community.gov.core.network.inspection

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.PageDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 安全巡查（后端 v1.7 §10，M4）真实契约。
 *
 * v1.7 起四类巡查类别是**正式必填字段** [PatrolRecordRequest.patrolType]
 * （MERCHANT_DAILY 自建房商户日常 / COMPLEX_PERIODIC 综合楼定期 / LICENSE_INSTANT 经营许可即时 /
 * FIRE_ARCHIVE 火警专档），与 category（消防/治安/设施/环境）正交，读回记录会带 patrol_type。
 *
 * 一条记录最多带一个 hazard_type + hazard_level，因此「一条隐患 = 一条记录」。
 * 所有照片字段只收 file_id，调用方必须先走 PhotoUpload 上传。
 */
private const val RECORDS = "api/v1/patrol/records"

/** 台账记录（列表与详情同构，详情额外带回 actions 整改轨迹）。 */
@Serializable
data class PatrolRecordDto(
    val id: String = "",
    @SerialName("record_no") val recordNo: String = "",
    val category: String = "",
    @SerialName("area_id") val areaId: String = "",
    val location: String = "",
    @SerialName("patrol_at") val patrolAt: String = "",
    @SerialName("patrol_user_id") val patrolUserId: String = "",
    @SerialName("patrol_user_name") val patrolUserName: String = "",
    val description: String = "",
    @SerialName("hazard_type") val hazardType: String? = null,
    @SerialName("hazard_level") val hazardLevel: String? = null,
    @SerialName("patrol_type") val patrolType: String? = null,
    val status: String = "",
    @SerialName("photo_file_ids") val photoFileIds: List<String> = emptyList(),
    @SerialName("rectification_photo_file_ids")
    val rectificationPhotoFileIds: List<String> = emptyList(),
    val actions: List<PatrolActionDto> = emptyList(),
    @SerialName("closed_at") val closedAt: String? = null,
    @SerialName("closed_by") val closedBy: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

/** 整改轨迹的一条；后端文档只约定「追加一条 RECTIFYING/CLOSED 轨迹」，字段按宽松解析。 */
@Serializable
data class PatrolActionDto(
    val id: String = "",
    val action: String = "",
    val status: String = "",
    val content: String = "",
    @SerialName("operator_id") val operatorId: String = "",
    @SerialName("operator_name") val operatorName: String = "",
    @SerialName("photo_file_ids") val photoFileIds: List<String> = emptyList(),
    @SerialName("created_at") val createdAt: String = "",
)

/** 新增记录请求体（§10.1）。hazard_type/hazard_level 必须同时给或同时不给。 */
@Serializable
data class PatrolRecordRequest(
    val category: String,
    @SerialName("area_id") val areaId: String,
    val location: String,
    @SerialName("patrol_at") val patrolAt: String? = null,
    val description: String,
    @SerialName("hazard_type") val hazardType: String? = null,
    @SerialName("hazard_level") val hazardLevel: String? = null,
    /** 四类巡查类别（v1.7 必填）：MERCHANT_DAILY/COMPLEX_PERIODIC/LICENSE_INSTANT/FIRE_ARCHIVE。 */
    @SerialName("patrol_type") val patrolType: String,
    @SerialName("photo_file_ids") val photoFileIds: List<String> = emptyList(),
)

/** 编辑记录请求体（§10.2，仅 NORMAL/OPEN 可改）；照片留空表示不改动。 */
@Serializable
data class PatrolRecordUpdateRequest(
    val location: String,
    val description: String,
    @SerialName("patrol_at") val patrolAt: String? = null,
    @SerialName("photo_file_ids") val photoFileIds: List<String>? = null,
)

/** 整改 / 闭环请求体（§10.3）。 */
@Serializable
data class PatrolRectifyRequest(
    val content: String,
    @SerialName("photo_file_ids") val photoFileIds: List<String> = emptyList(),
)

class InspectionApi(val client: ApiClient) {

    /** §10.2 台账分页。page/size 由调用方给，未给的过滤条件不拼进 query。 */
    suspend fun records(
        status: String? = null,
        patrolType: String? = null,
        category: String? = null,
        hazardType: String? = null,
        hazardLevel: String? = null,
        areaId: String? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        keyword: String? = null,
        page: Int = 1,
        size: Int = 100,
    ): ApiResult<PageDto<PatrolRecordDto>> = client.pageJson(
        path = RECORDS,
        query = mapOf(
            "status" to status,
            "patrol_type" to patrolType,
            "category" to category,
            "hazard_type" to hazardType,
            "hazard_level" to hazardLevel,
            "area_id" to areaId,
            "date_from" to dateFrom,
            "date_to" to dateTo,
            "keyword" to keyword,
            "page" to page.toString(),
            "size" to size.toString(),
        ),
        itemSerializer = PatrolRecordDto.serializer(),
    )

    /** §10.2 详情（含照片与整改轨迹）。 */
    suspend fun record(recordId: String): ApiResult<PatrolRecordDto> = client.getJson(
        path = RECORDS + "/" + recordId,
        serializer = PatrolRecordDto.serializer(),
    )

    /** §10.1 新增。 */
    suspend fun create(body: PatrolRecordRequest): ApiResult<PatrolRecordDto> = client.postJson(
        path = RECORDS,
        body = client.encoder.encodeToString(PatrolRecordRequest.serializer(), body),
        serializer = PatrolRecordDto.serializer(),
    )

    /** §10.2 编辑（后端只允许 NORMAL/OPEN，巡查员只能改本人记录）。 */
    suspend fun update(recordId: String, body: PatrolRecordUpdateRequest): ApiResult<PatrolRecordDto> =
        client.putJson(
            path = RECORDS + "/" + recordId,
            body = client.encoder.encodeToString(PatrolRecordUpdateRequest.serializer(), body),
            serializer = PatrolRecordDto.serializer(),
        )

    /** §10.3 提交整改：OPEN/RECTIFYING -> RECTIFYING，并追加整改轨迹。 */
    suspend fun rectify(recordId: String, body: PatrolRectifyRequest): ApiResult<PatrolRecordDto> =
        client.postJson(
            path = RECORDS + "/" + recordId + "/rectify",
            body = client.encoder.encodeToString(PatrolRectifyRequest.serializer(), body),
            serializer = PatrolRecordDto.serializer(),
        )

    /** §10.3 复查闭环：仅 RECTIFYING -> CLOSED（OPEN 直接闭环后端返回 42201）。 */
    suspend fun close(recordId: String, body: PatrolRectifyRequest): ApiResult<PatrolRecordDto> =
        client.postJson(
            path = RECORDS + "/" + recordId + "/close",
            body = client.encoder.encodeToString(PatrolRectifyRequest.serializer(), body),
            serializer = PatrolRecordDto.serializer(),
        )

    /** 当前账号可用的片区（/auth/me 的 data_scope.areas）；为空时前端不许新增。 */
    suspend fun areas(): ApiResult<List<String>> = when (val me = client.me()) {
        is ApiResult.Ok -> ApiResult.Ok(me.data.dataScope.areas)
        is ApiResult.Err -> me
        is ApiResult.Net -> me
    }
}
