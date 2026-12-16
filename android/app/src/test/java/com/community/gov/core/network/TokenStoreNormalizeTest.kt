package com.community.gov.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 地址纠偏是崩溃防线：中文输入法打出的全角「：」「／」会让 OkHttp 抛
 * IllegalArgumentException: Invalid URL host，真机上就崩在登录这一步。
 */
class TokenStoreNormalizeTest {

    @Test
    fun normalize_addsSchemeAndTrailingSlash() {
        assertEquals("http://10.47.37.195:8000/", TokenStore.normalize("10.47.37.195:8000"))
        assertEquals("https://community.local/", TokenStore.normalize("https://community.local"))
    }

    @Test
    fun normalize_fixesFullWidthPunctuation() {
        assertEquals("http://10.47.37.195:8000/", TokenStore.normalize("http：／／10.47.37.195：8000"))
    }

    @Test
    fun normalize_blankFallsBackToBuildDefault() {
        assertEquals(TokenStore.DEFAULT_BASE_URL, TokenStore.normalize("   "))
        assertTrue(TokenStore.DEFAULT_BASE_URL.endsWith("/"))
    }

    @Test
    fun isUsable_rejectsHalfTypedHost() {
        assertTrue(TokenStore.isUsable("10.47.37.195:8000"))
        assertTrue(TokenStore.isUsable("http://10.0.2.2:8000/"))
        assertFalse(TokenStore.isUsable("http：//"))
        // 空串代表"用构建默认地址"，不当作坏值拦住。
        assertTrue(TokenStore.isUsable(""))
    }
}
