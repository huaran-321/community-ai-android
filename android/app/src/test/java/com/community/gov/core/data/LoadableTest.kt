package com.community.gov.core.data

import com.community.gov.core.network.ApiResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Loadable 是 6 个模块"加载 / 空 / 错"三态的唯一状态机。 */
class LoadableTest {

    @Test
    fun localSnapshot_isNotRemote_andReloadDoesNothing() {
        val load = Loadable(listOf("样例"))
        assertFalse(load.isRemote)
        assertFalse(load.loading)
        assertEquals(0, load.version)
        assertEquals(listOf("样例"), load.data)
        load.reload()
        assertEquals(0, load.version)
    }

    @Test
    fun refresh_success_replacesDataAndBumpsVersion() = runBlocking {
        val load = Loadable(1) { ApiResult.Ok(42) }
        assertTrue(load.isRemote)
        assertNull(load.error)
        load.refresh()
        assertEquals(42, load.data)
        assertEquals(1, load.version)
        assertFalse(load.loading)
    }

    @Test
    fun refresh_businessError_keepsDataAndExposesMessage() = runBlocking {
        val load = Loadable(1) { ApiResult.Err(40301, "无权限访问该模块") }
        load.refresh()
        assertEquals(1, load.data)
        assertEquals(0, load.version)
        assertEquals("无权限访问该模块", load.error)
        assertFalse(load.loading)
    }

    @Test
    fun refresh_netError_keepsDataAndExplainsConnection() = runBlocking {
        val load = Loadable(1) { ApiResult.Net("连接超时") }
        load.refresh()
        assertEquals("无法连接服务器：连接超时", load.error)
        assertEquals(0, load.version)
    }

    @Test
    fun refresh_afterFailure_clearsErrorAndCountsSuccess() = runBlocking {
        var fail = true
        val load = Loadable(1) { if (fail) ApiResult.Err(50000, "服务器异常") else ApiResult.Ok(7) }
        load.refresh()
        assertEquals("服务器异常", load.error)
        fail = false
        load.refresh()
        assertNull(load.error)
        assertEquals(7, load.data)
        assertEquals(1, load.version)
    }
}
