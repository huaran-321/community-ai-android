package com.community.gov.core.data.remote

import com.community.gov.core.data.AgentRepository
import com.community.gov.core.data.Loadable
import com.community.gov.core.model.AgentTodo
import com.community.gov.core.model.AgentTodoEvent
import com.community.gov.core.model.ChatMessage
import com.community.gov.core.model.ChatRole
import com.community.gov.core.model.HazardSuggestion
import com.community.gov.core.model.KnowledgeSource
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.agent.AgentApi
import com.community.gov.core.network.agent.AgentTodoDto
import com.community.gov.core.network.agent.ConsultCitationDto
import com.community.gov.core.network.agent.HazardSuggestionDto
import com.community.gov.core.util.TimeText
import java.time.OffsetDateTime

/**
 * 智能体远端仓库（接口清单 v1.8 §15 待办 / §16 隐患建议 / §19 村务咨询）。
 *
 * 后端只给引用（citations），没有"知识库列表"接口，所以 [knowledgeState] 仍是本次会话
 * 已见引用的索引：知识库面板与溯源页都从这份索引派生，没有索引就提示回对话重新提问，
 * 不编造正文。
 */
class RemoteAgentRepository(private val api: AgentApi) : AgentRepository {

    private val index = mutableListOf<KnowledgeSource>()

    override val knowledgeState = Loadable<List<KnowledgeSource>>(emptyList()) { ApiResult.Ok(index.toList()) }

    /** 远端对话从空列表开始，页面已有"还没有对话"空态。 */
    override fun seed(): List<ChatMessage> = emptyList()

    override fun knowledge(): List<KnowledgeSource> = knowledgeState.data

    /** 远端模式的页面走 [ask]；同步接口只为满足冻结契约，不编造答复内容。 */
    override fun answer(question: String): ChatMessage = ChatMessage(
        id = "M-" + System.currentTimeMillis(),
        role = ChatRole.AGENT,
        text = "",
    )

    override suspend fun ask(question: String): ApiResult<ChatMessage> = when (val result = api.consult(question)) {
        is ApiResult.Err -> result
        is ApiResult.Net -> result
        is ApiResult.Ok -> {
            val dto = result.data
            val sources = dto.citations.map { citation(it) }
            if (sources.isNotEmpty()) knowledgeState.reload()
            ApiResult.Ok(
                ChatMessage(
                    id = dto.messageId.ifBlank { "M-" + System.currentTimeMillis() },
                    role = ChatRole.AGENT,
                    text = dto.answer.ifBlank { "知识库里暂时没有匹配的条目，请换一种问法或联系社区工作人员确认。" },
                    sources = sources,
                    timeText = TimeText.iso(OffsetDateTime.now().toString()),
                    messageId = dto.messageId,
                    confidence = dto.confidence,
                    noAnswer = dto.noAnswer,
                    intent = dto.intent,
                    related = dto.relatedQuestions,
                ),
            )
        }
    }

    /** 引用只在答复里出现；索引为空（深链/进程重启）时不猜正文。 */
    override suspend fun source(docId: String): ApiResult<KnowledgeSource> {
        index.firstOrNull { it.id == docId }?.let { return ApiResult.Ok(it) }
        return ApiResult.Err(404, "该条目只在本次会话的答复里出现，请返回对话重新提问。")
    }

    override fun reload() {
        knowledgeState.reload()
    }

    override suspend fun feedback(messageId: String, helpful: Boolean): ApiResult<Unit> =
        api.consultFeedback(messageId, helpful)

    override suspend fun todos(): ApiResult<List<AgentTodo>> = when (val result = api.todos()) {
        is ApiResult.Err -> result
        is ApiResult.Net -> result
        is ApiResult.Ok -> ApiResult.Ok(result.data.items.map { it.toModel() })
    }

    override suspend fun todo(id: String): ApiResult<AgentTodo> = when (val result = api.todo(id)) {
        is ApiResult.Err -> result
        is ApiResult.Net -> result
        is ApiResult.Ok -> ApiResult.Ok(result.data.toModel())
    }

    override suspend fun ackTodo(id: String): ApiResult<Unit> = api.ackTodo(id)

    override suspend fun suggestHazard(
        description: String,
        category: String?,
        patrolType: String?,
        photoIds: List<String>,
    ): ApiResult<HazardSuggestion> = when (val result = api.suggestHazard(description, category, patrolType, photoIds)) {
        is ApiResult.Err -> result
        is ApiResult.Net -> result
        is ApiResult.Ok -> ApiResult.Ok(result.data.toModel())
    }

    override suspend fun hazardFeedback(
        suggestionId: String,
        decision: String,
        finalType: String?,
        finalLevel: String?,
    ): ApiResult<Unit> = api.hazardFeedback(suggestionId, decision, finalType, finalLevel)

    /** 新引用排在最前，同一 article_id 以最新一次答复为准。 */
    private fun citation(dto: ConsultCitationDto): KnowledgeSource {
        val model = KnowledgeSource(
            id = dto.articleId.ifBlank { dto.articleNo },
            title = dto.title.ifBlank { dto.articleNo },
            snippet = dto.excerpt,
            updatedText = TimeText.iso(dto.updatedAt),
        )
        val at = index.indexOfFirst { it.id == model.id }
        if (at >= 0) index[at] = model else index.add(0, model)
        return model
    }
}

private fun AgentTodoDto.toModel() = AgentTodo(
    id = id,
    no = todoNo,
    title = title.ifBlank { sourceType },
    content = content,
    priority = priority,
    status = status,
    sourceType = sourceType,
    sourceNo = sourceNo,
    dueText = if (dueAt.isNullOrBlank()) "未设到期" else TimeText.iso(dueAt),
    areaText = areaId,
    escalateLevel = escalateLevel,
    events = events.map { it.toModel() },
)

private fun com.community.gov.core.network.agent.AgentTodoEventDto.toModel() = AgentTodoEvent(
    action = action,
    statusText = status.orEmpty(),
    operator = operatorName.orEmpty(),
    note = note.orEmpty(),
    atText = TimeText.iso(createdAt ?: at),
)

private fun HazardSuggestionDto.toModel() = HazardSuggestion(
    id = suggestionId,
    hazardType = hazardType,
    hazardLevel = hazardLevel,
    confidence = confidence,
    advice = advice,
    hits = ruleHits.map { it.term }.filter { it.isNotBlank() },
    alternatives = alternatives.map { it.hazardType + "/" + it.hazardLevel },
    disclaimer = disclaimer,
    decision = decision,
)
