package com.community.gov.core.data.remote

import com.community.gov.core.data.Loadable
import com.community.gov.core.data.InspectionRepository
import com.community.gov.core.model.Hazard
import com.community.gov.core.model.HazardLevel
import com.community.gov.core.model.InspectionCategory
import com.community.gov.core.model.InspectionRecord
import com.community.gov.core.model.InspectionStatus
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.PhotoUpload
import com.community.gov.core.network.inspection.InspectionApi
import com.community.gov.core.network.inspection.PatrolActionDto
import com.community.gov.core.network.inspection.PatrolRecordDto
import com.community.gov.core.network.inspection.PatrolRecordRequest
import com.community.gov.core.network.inspection.PatrolRecordUpdateRequest
import com.community.gov.core.network.inspection.PatrolRectifyRequest
import com.community.gov.core.util.TimeText

/**
 * 安全巡查远端仓库（后端 v1.7 §10 / M4）。
 *
 * 冻结的域模型（InspectionRecord/InspectionStatus/HazardLevel）只有三态与三级，
 * 后端有 NORMAL/OPEN/RECTIFYING/CLOSED 四态、和 CRITICAL 第四级、以及 record_no/整改轨迹/照片。
 * 因此远端模式额外暴露 [views]（[PatrolRecordView] 快照）与 [detailState]，页面在远端模式下读视图，
 * 离线样例模式继续读域模型（Fake 仓库不经过这里）。
 *
 * v1.7 起四类巡查类别（自建房日常/综合楼定期/经营许可即时/火警专档）是正式字段 `patrol_type`：
 * 新增必填、台账可按它过滤、记录里会回显，因此类别不再由 category 反推。
 */
class RemoteInspectionRepository(private val api: InspectionApi) : InspectionRepository {

    /** 台账过滤条件（由页面写入后调用 [recordsState] 的 reload）。 */
    var statusFilter: String? = null
    var patrolTypeFilter: String? = null
    var categoryFilter: String? = null
    var hazardLevelFilter: String? = null
    var keywordFilter: String? = null

    /** 最近一次拉取/提交后的记录视图，key 为记录 id。 */
    val views: MutableMap<String, PatrolRecordView> = mutableMapOf()

    /** 当前账号可用片区（/auth/me 的 data_scope.areas）；为空时前端禁止新增。 */
    val areasState: Loadable<List<String>> = Loadable(emptyList()) { api.areas() }

    override val recordsState: Loadable<List<InspectionRecord>> = Loadable(emptyList()) {
        when (val result = api.records(
            status = statusFilter,
            patrolType = patrolTypeFilter,
            category = categoryFilter,
            hazardLevel = hazardLevelFilter,
            keyword = keywordFilter?.takeIf { it.isNotBlank() },
        )) {
            is ApiResult.Ok -> {
                val items = result.data.items
                items.forEach { views[it.id] = it.toView() }
                ApiResult.Ok(items.map { it.toModel() })
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    private var detailId: String? = null

    /** 详情（含照片与整改轨迹）；页面先 [openDetail] 再读 [detailState]。 */
    val detailState: Loadable<PatrolRecordView?> = Loadable(null) {
        val id = detailId ?: return@Loadable ApiResult.Ok<PatrolRecordView?>(null)
        when (val result = api.record(id)) {
            is ApiResult.Ok -> {
                val view = result.data.toView()
                views[id] = view
                ApiResult.Ok<PatrolRecordView?>(view)
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override fun records(): List<InspectionRecord> = recordsState.data

    override fun record(id: String): InspectionRecord? = recordsState.data.firstOrNull { it.id == id }

    fun view(id: String): PatrolRecordView? = views[id]

    fun openDetail(id: String) {
        detailId = id
        detailState.reload()
    }

    /** 台账过滤；空串表示不限。 */
    fun setFilter(
        status: String? = null,
        patrolType: String? = null,
        category: String? = null,
        hazardLevel: String? = null,
        keyword: String? = null,
    ) {
        statusFilter = status?.takeIf { it.isNotBlank() }
        patrolTypeFilter = patrolType?.takeIf { it.isNotBlank() }
        categoryFilter = category?.takeIf { it.isNotBlank() }
        hazardLevelFilter = hazardLevel?.takeIf { it.isNotBlank() }
        keywordFilter = keyword?.takeIf { it.isNotBlank() }
        recordsState.reload()
    }

    // ---------- 写操作（§10.1 / §10.2 / §10.3） ----------

    override suspend fun createRecord(
        category: InspectionCategory,
        area: String,
        place: String,
        summary: String,
        photos: List<String>,
        capturedAt: String?,
    ): ApiResult<String> {
        val fileIds = upload(photos) ?: return ApiResult.Err(40001, "照片上传失败，请重试")
        val body = PatrolRecordRequest(
            category = categoryCodeForPatrolType(category),
            areaId = area,
            location = place,
            patrolAt = capturedAt?.takeIf { it.isNotBlank() },
            description = summary,
            patrolType = patrolTypeCodeOf(category),
            photoFileIds = fileIds,
        )
        return when (val result = api.create(body)) {
            is ApiResult.Ok -> {
                views[result.data.id] = result.data.toView()
                recordsState.reload()
                ApiResult.Ok(result.data.id)
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override suspend fun updateRecord(
        recordId: String,
        place: String,
        summary: String,
        photos: List<String>,
    ): ApiResult<Unit> {
        // 照片为空表示「不改动照片」：不传 [] 覆盖后端已有照片。
        val fileIds = if (photos.isEmpty()) null else upload(photos) ?: return ApiResult.Err(40001, "照片上传失败，请重试")
        val body = PatrolRecordUpdateRequest(location = place, description = summary, photoFileIds = fileIds)
        return when (val result = api.update(recordId, body)) {
            is ApiResult.Ok -> {
                views[recordId] = result.data.toView()
                if (detailId == recordId) detailState.reload()
                recordsState.reload()
                ApiResult.Ok(Unit)
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    /**
     * 登记一条隐患 = 以主记录的 area_id/location/patrol_at/patrol_type 再新增一条带 hazard 字段的记录
     * （后端一条记录只带一个隐患，主记录本身不带隐患字段）。
     */
    override suspend fun registerHazard(
        recordId: String,
        type: String,
        level: HazardLevel,
        description: String,
        photos: List<String>,
        aiSuggestedLevel: HazardLevel?,
        finalLevel: HazardLevel?,
    ): ApiResult<Int> = when (
        val created = createHazardRecord(
            recordId = recordId,
            hazardTypeCode = hazardTypeCodeOf(type),
            hazardLevelCode = hazardLevelCodeOf(finalLevel ?: level),
            description = description,
            photos = photos,
        )
    ) {
        is ApiResult.Ok -> ApiResult.Ok(1)
        is ApiResult.Err -> created
        is ApiResult.Net -> created
    }

    /**
     * 登记隐患的码值版本：冻结接口 [registerHazard] 只收三级 [HazardLevel]，后端 hazard_level 有四级
     * （含 CRITICAL），远端页面走这里，避免把「特别重大」降级成「重大」。
     */
    suspend fun createHazardRecord(
        recordId: String,
        hazardTypeCode: String,
        hazardLevelCode: String,
        description: String,
        photos: List<String>,
    ): ApiResult<String> {
        val master = masterView(recordId) ?: return ApiResult.Err(40401, "主巡查记录不存在或已删除")
        val fileIds = upload(photos) ?: return ApiResult.Err(40001, "照片上传失败，请重试")
        val type = hazardTypeCodeOf(hazardTypeCode)
        val body = PatrolRecordRequest(
            category = categoryCodeForHazardType(type),
            areaId = master.areaId,
            location = master.location,
            patrolAt = master.patrolAtRaw.takeIf { it.isNotBlank() },
            description = description,
            hazardType = type,
            hazardLevel = if (hazardLevelCode in HAZARD_LEVEL_CODES) hazardLevelCode else "MEDIUM",
            patrolType = patrolTypeCodeOrFallback(master.patrolTypeCode),
            photoFileIds = fileIds,
        )
        return when (val result = api.create(body)) {
            is ApiResult.Ok -> {
                views[result.data.id] = result.data.toView()
                recordsState.reload()
                if (detailId == recordId) detailState.reload()
                ApiResult.Ok(result.data.id)
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    /** §10.3 提交整改（OPEN/RECTIFYING -> RECTIFYING）。 */
    suspend fun rectify(recordId: String, content: String, photos: List<String>): ApiResult<PatrolRecordView> {
        val fileIds = upload(photos) ?: return ApiResult.Err(40001, "照片上传失败，请重试")
        val body = PatrolRectifyRequest(content = content, photoFileIds = fileIds)
        return when (val result = api.rectify(recordId, body)) {
            is ApiResult.Ok -> afterAction(recordId, result.data)
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    /** §10.3 复查闭环（仅 RECTIFYING -> CLOSED；OPEN 直接闭环后端返回 42201）。 */
    suspend fun close(recordId: String, content: String, photos: List<String>): ApiResult<PatrolRecordView> {
        val fileIds = upload(photos) ?: return ApiResult.Err(40001, "照片上传失败，请重试")
        val body = PatrolRectifyRequest(content = content, photoFileIds = fileIds)
        return when (val result = api.close(recordId, body)) {
            is ApiResult.Ok -> afterAction(recordId, result.data)
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override fun reload() {
        areasState.reload()
        recordsState.reload()
        if (detailId != null) detailState.reload()
    }

    // ---------- 内部 ----------

    private fun afterAction(recordId: String, dto: PatrolRecordDto): ApiResult<PatrolRecordView> {
        val view = dto.toView()
        views[recordId] = view
        if (detailId == recordId) detailState.reload()
        recordsState.reload()
        return ApiResult.Ok(view)
    }

    /** 主记录视图：先用最近一次拉取的快照，缺了就单独 GET 详情补一次。 */
    private suspend fun masterView(recordId: String): PatrolRecordView? {
        views[recordId]?.let { return it }
        return when (val result = api.record(recordId)) {
            is ApiResult.Ok -> result.data.toView().also { views[recordId] = it }
            is ApiResult.Err -> null
            is ApiResult.Net -> null
        }
    }

    /** 上传本地照片路径，返回 file_id 列表；失败返回 null。 */
    private suspend fun upload(photos: List<String>): List<String>? {
        if (photos.isEmpty()) return emptyList()
        return when (val result = PhotoUpload.uploadAll(api.client, photos, BIZ_TYPE)) {
            is ApiResult.Ok -> result.data
            is ApiResult.Err -> null
            is ApiResult.Net -> null
        }
    }

    private fun PatrolRecordDto.toView(): PatrolRecordView = PatrolRecordView(
        id = id,
        recordNo = recordNo,
        categoryCode = category,
        categoryText = patrolCategoryText(category),
        patrolTypeCode = patrolType?.takeIf { it.isNotBlank() } ?: patrolTypeCodeOfCategory(category),
        areaId = areaId,
        location = location,
        patrolAtRaw = patrolAt,
        patrolTimeText = TimeText.iso(patrolAt),
        patrolUserName = patrolUserName,
        description = description,
        hazardTypeCode = hazardType?.takeIf { it.isNotBlank() },
        hazardLevelCode = hazardLevel?.takeIf { it.isNotBlank() },
        statusCode = status,
        photoFileIds = photoFileIds,
        rectificationPhotoFileIds = rectificationPhotoFileIds,
        actions = actions.map { it.toView() },
        closedAtText = closedAt?.let { TimeText.iso(it) },
    )

    private fun PatrolActionDto.toView(): PatrolActionView = PatrolActionView(
        statusCode = status.ifBlank { action },
        statusText = patrolStatusText(status.ifBlank { action }),
        content = content,
        operatorName = operatorName,
        timeText = TimeText.iso(createdAt),
        photoCount = photoFileIds.size,
    )

    /** 域模型映射（离线/兼容用途）；远端页面读 [PatrolRecordView] 获得完整状态与轨迹。 */
    private fun PatrolRecordDto.toModel(): InspectionRecord {
        val level = hazardLevelOf(hazardLevel)
        val hazard = hazardType?.takeIf { it.isNotBlank() }?.let { code ->
            Hazard(
                id = id + "-hazard",
                type = hazardTypeText(code),
                level = level ?: HazardLevel.MEDIUM,
                description = description,
                suggestion = "",
            )
        }
        return InspectionRecord(
            id = id,
            category = patrolType?.takeIf { it.isNotBlank() }?.let { categoryOfPatrolType(it) } ?: categoryOfCode(category),
            area = areaId,
            place = location,
            timeText = TimeText.iso(patrolAt),
            summary = description,
            photoCount = photoFileIds.size,
            status = when (status) {
                STATUS_CLOSED -> InspectionStatus.RECTIFIED
                STATUS_NORMAL, STATUS_OPEN, STATUS_RECTIFYING -> InspectionStatus.SUBMITTED
                else -> InspectionStatus.SUBMITTED
            },
            hazards = listOfNotNull(hazard),
        )
    }

    private companion object {
        /** 文件上传的业务类型标记（后端 /admin/files 的 biz_type）。 */
        const val BIZ_TYPE = "patrol_record"
    }
}

/** 后端记录 + 页面需要的派生视图（冻结域模型装不下的字段都在这里）。 */
data class PatrolRecordView(
    val id: String,
    val recordNo: String = "",
    val categoryCode: String = "",
    /** 后端 category 的中文（消防/治安/设施/环境）——不是四类巡查类别。 */
    val categoryText: String = "",
    /** 由 category 反推的四类巡查类别码（后端未返回 patrol_type，反推有损）。 */
    val patrolTypeCode: String = "",
    val areaId: String = "",
    val location: String = "",
    /** 后端原始 ISO8601，隐患记录要继承同一条 patrol_at。 */
    val patrolAtRaw: String = "",
    val patrolTimeText: String = "",
    val patrolUserName: String = "",
    val description: String = "",
    val hazardTypeCode: String? = null,
    val hazardLevelCode: String? = null,
    val statusCode: String = "",
    val photoFileIds: List<String> = emptyList(),
    val rectificationPhotoFileIds: List<String> = emptyList(),
    val actions: List<PatrolActionView> = emptyList(),
    val closedAtText: String? = null,
) {
    val statusText: String get() = patrolStatusText(statusCode)
    val hasHazard: Boolean get() = !hazardTypeCode.isNullOrBlank()
    val hazardTypeLabel: String get() = hazardTypeText(hazardTypeCode)
    val hazardLevelLabel: String get() = hazardLevelText(hazardLevelCode)

    /** 后端只允许 NORMAL/OPEN 编辑（本人限制由后端 403 拦截）。 */
    val canEdit: Boolean get() = statusCode == STATUS_NORMAL || statusCode == STATUS_OPEN

    /** 提交整改：OPEN 或 RECTIFYING。 */
    val canRectify: Boolean get() = statusCode == STATUS_OPEN || statusCode == STATUS_RECTIFYING

    /** 复查闭环：仅 RECTIFYING（OPEN 直接闭环会被后端拒绝）。 */
    val canClose: Boolean get() = statusCode == STATUS_RECTIFYING
}

data class PatrolActionView(
    val statusCode: String = "",
    val statusText: String = "",
    val content: String = "",
    val operatorName: String = "",
    val timeText: String = "",
    val photoCount: Int = 0,
)

// ---------- 后端枚举 <-> 中文 / 域模型（全部集中在此，页面不得硬编码后端码值的文案） ----------

const val STATUS_NORMAL = "NORMAL"
const val STATUS_OPEN = "OPEN"
const val STATUS_RECTIFYING = "RECTIFYING"
const val STATUS_CLOSED = "CLOSED"

/** 隐患类型码（后端 hazard_type 的 5 个取值，顺序即 UI 顺序）。 */
val HAZARD_TYPE_CODES: List<String> = listOf("FIRE", "ELECTRIC", "GAS", "STRUCTURE", "OTHER")

/** hazard_level 码（后端 4 级，顺序即 UI 顺序）。 */
val HAZARD_LEVEL_CODES: List<String> = listOf("LOW", "MEDIUM", "HIGH", "CRITICAL")

fun patrolStatusText(code: String): String = when (code) {
    STATUS_NORMAL -> "无隐患"
    STATUS_OPEN -> "待整改"
    STATUS_RECTIFYING -> "整改中"
    STATUS_CLOSED -> "已闭环"
    else -> if (code.isBlank()) "未知状态" else code
}

/** 后端 category（消防/治安/设施/环境）。 */
fun patrolCategoryText(code: String): String = when (code) {
    "FIRE" -> "消防"
    "SECURITY" -> "治安"
    "FACILITY" -> "设施"
    "ENVIRONMENT" -> "环境"
    else -> if (code.isBlank()) "未分类" else code
}

fun hazardTypeText(code: String?): String = when (code) {
    "FIRE" -> "消防隐患"
    "ELECTRIC" -> "电气隐患"
    "GAS" -> "燃气隐患"
    "STRUCTURE" -> "结构隐患"
    "OTHER" -> "其他隐患"
    else -> if (code.isNullOrBlank()) "未标注隐患" else code
}

fun hazardLevelText(code: String?): String = when (code) {
    "LOW" -> "一般"
    "MEDIUM" -> "中"
    "HIGH" -> "重大"
    "CRITICAL" -> "特别重大"
    else -> if (code.isNullOrBlank()) "未定级" else code
}

/** 后端 CRITICAL 在冻结域模型里没有对应值，降到 HIGH 展示（信息不丢：视图里仍有原码）。 */
fun hazardLevelOf(code: String?): HazardLevel? = when (code) {
    "LOW" -> HazardLevel.LOW
    "MEDIUM" -> HazardLevel.MEDIUM
    "HIGH", "CRITICAL" -> HazardLevel.HIGH
    else -> null
}

fun hazardLevelCodeOf(level: HazardLevel): String = level.name

/** 页面传来的隐患类型：已是后端码值就用，中文旧文案归到 OTHER。 */
fun hazardTypeCodeOf(raw: String): String = if (raw in HAZARD_TYPE_CODES) raw else "OTHER"

/** 无隐患记录的 category 推导：按四类巡查类别映射（集中在此，后端无频次字段）。 */
fun categoryCodeForPatrolType(category: InspectionCategory): String = when (category) {
    InspectionCategory.SELF_BUILD_DAILY -> "FACILITY"
    InspectionCategory.BUILDING_PERIODIC -> "FACILITY"
    InspectionCategory.LICENSE_INSTANT -> "ENVIRONMENT"
    InspectionCategory.FIRE_ARCHIVE -> "FIRE"
}

/** 有隐患记录的 category 推导：按 hazard_type 映射（集中在此）。 */
fun categoryCodeForHazardType(hazardType: String): String = when (hazardType) {
    "FIRE" -> "FIRE"
    "ELECTRIC", "GAS", "STRUCTURE" -> "FACILITY"
    else -> "ENVIRONMENT"
}

/** 域枚举 -> 后端 v1.7 patrol_type 码值（枚举名保持历史，码值对齐后端）。 */
fun patrolTypeCodeOf(category: InspectionCategory): String = when (category) {
    InspectionCategory.SELF_BUILD_DAILY -> "MERCHANT_DAILY"
    InspectionCategory.BUILDING_PERIODIC -> "COMPLEX_PERIODIC"
    InspectionCategory.LICENSE_INSTANT -> "LICENSE_INSTANT"
    InspectionCategory.FIRE_ARCHIVE -> "FIRE_ARCHIVE"
}

/** 后端码值 -> 域枚举；未知码值归到自建房日常（与后端筛选口径无关，仅影响页面分组）。 */
fun categoryOfPatrolType(code: String): InspectionCategory = when (code) {
    "MERCHANT_DAILY", "SELF_BUILD_DAILY" -> InspectionCategory.SELF_BUILD_DAILY
    "COMPLEX_PERIODIC", "BUILDING_PERIODIC" -> InspectionCategory.BUILDING_PERIODIC
    "LICENSE_INSTANT" -> InspectionCategory.LICENSE_INSTANT
    "FIRE_ARCHIVE" -> InspectionCategory.FIRE_ARCHIVE
    else -> InspectionCategory.SELF_BUILD_DAILY
}

/** 隐患记录继承主记录的 patrol_type；空值兜底成 MERCHANT_DAILY（后端必填）。 */
fun patrolTypeCodeOrFallback(code: String?): String =
    code?.takeIf { it in PATROL_TYPE_CODES } ?: "MERCHANT_DAILY"

/** v1.7 patrol_type 的四个合法码值。 */
val PATROL_TYPE_CODES: List<String> = listOf(
    "MERCHANT_DAILY", "COMPLEX_PERIODIC", "LICENSE_INSTANT", "FIRE_ARCHIVE",
)

/**
 * 后端未回显 patrol_type 时由 category 反推。0.7.6 前这里返回的是域枚举名
 * （SELF_BUILD_DAILY），不是后端 v1.7 的码值，编辑记录回传会被 422 拒掉，改为走同一条映射。
 */
fun patrolTypeCodeOfCategory(categoryCode: String): String = patrolTypeCodeOf(categoryOfCode(categoryCode))

fun categoryOfCode(categoryCode: String): InspectionCategory = when (categoryCode) {
    "FIRE" -> InspectionCategory.FIRE_ARCHIVE
    "ENVIRONMENT" -> InspectionCategory.LICENSE_INSTANT
    "FACILITY" -> InspectionCategory.SELF_BUILD_DAILY
    "SECURITY" -> InspectionCategory.SELF_BUILD_DAILY
    else -> InspectionCategory.SELF_BUILD_DAILY
}
