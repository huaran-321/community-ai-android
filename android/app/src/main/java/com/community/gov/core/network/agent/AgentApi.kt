package com.community.gov.core.network.agent

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.PageDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ---------- 19 村务咨询（/agent/consult） ----------

@Serializable
data class ConsultCitationDto(
    @SerialName("article_id") val articleId: String = "",
    @SerialName("article_no") val articleNo: String = "",
    val title: String = "",
    val category: String = "",
    val excerpt: String = "",
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class ConsultAnswerDto(
    @SerialName("conversation_id") val conversationId: String = "",
    @SerialName("message_id") val messageId: String = "",
    val answer: String = "",
    val intent: String = "",
    val confidence: Double = 0.0,
    val citations: List<ConsultCitationDto> = emptyList(),
    @SerialName("related_questions") val relatedQuestions: List<String> = emptyList(),
    @SerialName("no_answer") val noAnswer: Boolean = false,
    val advisory: Boolean = true,
    val disclaimer: String = "",
)

@Serializable
data class ConsultAskRequest(
    val question: String,
    @SerialName("conversation_id") val conversationId: String? = null,
)

@Serializable
data class ConsultFeedbackRequest(
    val helpful: Boolean,
    val comment: String? = null,
)

// ---------- 16 隐患建议（/agent/patrol） ----------

@Serializable
data class HazardRuleHitDto(
    val term: String = "",
    @SerialName("hazard_type") val hazardType: String? = null,
    @SerialName("level_hint") val levelHint: String? = null,
    val weight: Int = 0,
    val position: Int = 0,
)

@Serializable
data class HazardAlternativeDto(
    @SerialName("hazard_type") val hazardType: String = "",
    @SerialName("hazard_level") val hazardLevel: String = "",
    val score: Double = 0.0,
)

@Serializable
data class HazardPhotoCheckDto(
    @SerialName("photo_count") val photoCount: Int = 0,
    @SerialName("duplicate_file_ids") val duplicateFileIds: List<String> = emptyList(),
    val advice: String = "",
)

@Serializable
data class HazardSuggestRequest(
    val description: String,
    val category: String? = null,
    @SerialName("patrol_type") val patrolType: String? = null,
    @SerialName("photo_file_ids") val photoFileIds: List<String> = emptyList(),
)

@Serializable
data class HazardSuggestionDto(
    @SerialName("suggestion_id") val suggestionId: String = "",
    @SerialName("hazard_type") val hazardType: String? = null,
    @SerialName("hazard_level") val hazardLevel: String? = null,
    val confidence: Double = 0.0,
    @SerialName("rule_hits") val ruleHits: List<HazardRuleHitDto> = emptyList(),
    val alternatives: List<HazardAlternativeDto> = emptyList(),
    @SerialName("photo_check") val photoCheck: HazardPhotoCheckDto? = null,
    val advice: String = "",
    val decision: String = "PENDING",
    @SerialName("final_hazard_type") val finalHazardType: String? = null,
    @SerialName("final_hazard_level") val finalHazardLevel: String? = null,
    val advisory: Boolean = true,
    val disclaimer: String = "",
)

@Serializable
data class HazardFeedbackRequest(
    val decision: String,
    @SerialName("final_hazard_type") val finalHazardType: String? = null,
    @SerialName("final_hazard_level") val finalHazardLevel: String? = null,
)

// ---------- 15 待办（/agent/todos） ----------

@Serializable
data class AgentTodoEventDto(
    val action: String = "",
    val status: String? = null,
    val note: String? = null,
    @SerialName("operator_name") val operatorName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    val at: String? = null,
)

@Serializable
data class AgentTodoDto(
    val id: String = "",
    @SerialName("todo_no") val todoNo: String = "",
    @SerialName("source_type") val sourceType: String = "",
    @SerialName("source_id") val sourceId: String = "",
    @SerialName("source_no") val sourceNo: String = "",
    @SerialName("biz_type") val bizType: String = "",
    val title: String = "",
    val content: String = "",
    val priority: String = "MEDIUM",
    @SerialName("area_id") val areaId: String = "",
    @SerialName("group_id") val groupId: String = "",
    @SerialName("assignee_role") val assigneeRole: String = "",
    @SerialName("due_at") val dueAt: String? = null,
    val status: String = "PENDING",
    @SerialName("escalate_level") val escalateLevel: Int = 0,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    val events: List<AgentTodoEventDto> = emptyList(),
)

@Serializable
data class AgentTodoSummaryDto(
    val pending: Int = 0,
    val processing: Int = 0,
    val done: Int = 0,
    val ignored: Int = 0,
    val expired: Int = 0,
    @SerialName("high_priority") val highPriority: Int = 0,
    val overdue: Int = 0,
)

@Serializable
data class AgentTodoAckRequest(val note: String? = null)

/**
 * 智能体接口（接口清单 v1.8 §15/§16/§19）：待办、隐患建议、村务咨询。
 * 会话号由后端首次下发后进程内复用；[com.community.gov.app.AppContainer.resetData] 换账号时重建本类，
 * 因此不会把上一个账号的会话带过去。
 */
class AgentApi(private val api: ApiClient) {

    private val json get() = api.encoder

    private var conversationId: String? = null

    suspend fun consult(question: String): ApiResult<ConsultAnswerDto> {
        val body = json.encodeToString(
            ConsultAskRequest.serializer(),
            ConsultAskRequest(question = question, conversationId = conversationId),
        )
        // 同一句话重复提问语义上是一次新问答，不能命中幂等缓存。
        return api.postJson(CONSULT_ASK, body, ConsultAnswerDto.serializer(), idempotent = false)
            .also { result -> if (result is ApiResult.Ok) conversationId = result.data.conversationId.ifBlank { conversationId } }
    }

    suspend fun consultFeedback(messageId: String, helpful: Boolean, comment: String? = null): ApiResult<Unit> {
        val body = json.encodeToString(ConsultFeedbackRequest.serializer(), ConsultFeedbackRequest(helpful, comment))
        return api.postUnit(CONSULT_FEEDBACK + messageId + "/feedback", body, idempotent = false)
    }

    suspend fun suggestHazard(
        description: String,
        category: String? = null,
        patrolType: String? = null,
        photoFileIds: List<String> = emptyList(),
    ): ApiResult<HazardSuggestionDto> {
        val body = json.encodeToString(
            HazardSuggestRequest.serializer(),
            HazardSuggestRequest(description, category, patrolType, photoFileIds),
        )
        return api.postJson(PATROL_SUGGEST, body, HazardSuggestionDto.serializer(), idempotent = false)
    }

    suspend fun hazardFeedback(
        suggestionId: String,
        decision: String,
        finalHazardType: String? = null,
        finalHazardLevel: String? = null,
    ): ApiResult<Unit> {
        val body = json.encodeToString(
            HazardFeedbackRequest.serializer(),
            HazardFeedbackRequest(decision, finalHazardType, finalHazardLevel),
        )
        return api.postUnit(PATROL_SUGGESTIONS + suggestionId + "/feedback", body, idempotent = false)
    }

    suspend fun todos(status: String? = null, page: Int = 1, size: Int = 50): ApiResult<PageDto<AgentTodoDto>> =
        api.pageJson(
            TODOS,
            mapOf("page" to page.toString(), "size" to size.toString(), "status" to status),
            AgentTodoDto.serializer(),
        )

    suspend fun todo(todoId: String): ApiResult<AgentTodoDto> =
        api.getJson(TODOS + "/" + todoId, serializer = AgentTodoDto.serializer())

    suspend fun todoSummary(): ApiResult<AgentTodoSummaryDto> =
        api.getJson(TODO_SUMMARY, serializer = AgentTodoSummaryDto.serializer())

    suspend fun ackTodo(todoId: String, note: String? = null): ApiResult<Unit> {
        val body = if (note.isNullOrBlank()) "" else json.encodeToString(AgentTodoAckRequest.serializer(), AgentTodoAckRequest(note))
        return api.postUnit(TODOS + "/" + todoId + "/ack", body, idempotent = false)
    }

    companion object {
        private const val CONSULT_ASK = "api/v1/agent/consult/ask"
        private const val CONSULT_FEEDBACK = "api/v1/agent/consult/messages/"
        const val PATROL_SUGGEST = "api/v1/agent/patrol/suggest"
        private const val PATROL_SUGGESTIONS = "api/v1/agent/patrol/suggestions/"
        const val TODOS = "api/v1/agent/todos"
        const val TODO_SUMMARY = "api/v1/agent/todos/summary"
    }
}
