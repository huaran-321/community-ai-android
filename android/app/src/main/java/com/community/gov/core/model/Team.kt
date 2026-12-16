package com.community.gov.core.model

/** 联防队点位（GET /team/points）。areaId 对应后端 area_id。 */
data class TeamPoint(
    val id: String,
    val name: String,
    val areaId: String,
    val status: String = "ENABLED",
)

/** 联防队异常上报（GET /team/incidents）。 */
data class TeamIncident(
    val id: String,
    val title: String,
    val description: String = "",
    val status: String = "OPEN",
    val pointName: String = "",
    val createdAt: String = "",
    val timeText: String = "",
    val photoCount: Int = 0,
)
