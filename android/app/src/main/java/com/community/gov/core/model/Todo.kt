package com.community.gov.core.model

enum class TodoTone { DANGER, WARNING, INFO }

data class TodoItem(
    val id: String,
    val title: String,
    val detail: String,
    val timeText: String,
    val tone: TodoTone,
    val moduleKey: String,
    /** 真实后端模式下来自 /notifications，可标记已读；样例数据恒为 true（不需要已读闭环）。 */
    val read: Boolean = true,
)

/** GET /agent/todos 的一条业务待办（接口清单 v1.8 §15.2）。 */
data class AgentTodo(
    val id: String,
    val no: String,
    val title: String,
    val content: String,
    val priority: String,
    val status: String,
    val sourceType: String,
    val sourceNo: String,
    val dueText: String,
    val areaText: String,
    val escalateLevel: Int = 0,
    val events: List<AgentTodoEvent> = emptyList(),
) {
    val done: Boolean get() = status == "DONE" || status == "IGNORED" || status == "EXPIRED"
    val overdueish: Boolean get() = escalateLevel >= 2 || status == "EXPIRED"
}

/** 待办轨迹（§15.5 详情里的 events[]）。 */
data class AgentTodoEvent(
    val action: String,
    val statusText: String,
    val operator: String,
    val note: String,
    val atText: String,
)
