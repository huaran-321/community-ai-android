package com.community.gov.core.session

/**
 * 界面门控用的权限码（与后端 §6 权限点同名）。
 * 只放界面真正会判断的几个，避免把后端全量权限表抄进客户端。
 */
object Perms {
    const val METER_READ = "utility:meter:read"
    const val READING_CREATE = "utility:reading:create"
    const val BILL_READ = "utility:bill:read"
    const val BILL_CONFIRM = "utility:bill:confirm"
    const val UTILITY_SUMMARY_READ = "utility:summary:read"
    const val PATROL_RECORD_CREATE = "patrol:record:create"
    const val PATROL_RECORD_UPDATE = "patrol:record:update"
    const val PATROL_RECTIFY = "patrol:hazard:rectify"
    const val TEAM_POINT_READ = "team:point:read"
    const val TEAM_CHECKIN_CREATE = "team:checkin:create"
    const val TEAM_CHECKIN_READ = "team:checkin:read"
    const val TEAM_INCIDENT_CREATE = "team:incident:create"
    const val TEAM_INCIDENT_READ = "team:incident:read"
    const val TEAM_INCIDENT_HANDLE = "team:incident:handle"
}
