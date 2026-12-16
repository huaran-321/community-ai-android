package com.community.gov.core.network

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 42201 校验明细的中文化（DEF-03）：界面不出现 body.xxx Field required 这类原文。 */
class ValidationTextTest {

    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test
    fun summarize_translatesPydanticFields() {
        val data = json(
            """[{"field":"body.patrol_type","message":"Field required"},""" +
                """{"field":"body.category","message":"Field required"}]""",
        )
        assertEquals("巡查类型 必填；巡查类别 必填", ValidationText.summarize(data))
    }

    @Test
    fun summarize_unknownFieldKeepsMessageOnly() {
        val data = json("""[{"field":"body.weird_key","message":"Field required"}]""")
        assertEquals("必填", ValidationText.summarize(data))
    }

    @Test
    fun summarize_moreThanLimitAppendsCount() {
        val data = json(
            """[{"field":"body.area_id","message":"Field required"},""" +
                """{"field":"body.location","message":"Field required"},""" +
                """{"field":"body.description","message":"Field required"},""" +
                """{"field":"body.title","message":"Field required"}]""",
        )
        assertEquals("片区 必填；地点 必填；描述 必填 等 4 项", ValidationText.summarize(data))
    }

    @Test
    fun summarize_nonArrayOrEmptyIsNull() {
        assertNull(ValidationText.summarize(null))
        assertNull(ValidationText.summarize(json("""{"field":"body.title"}""")))
        assertNull(ValidationText.summarize(json("[]")))
    }

    @Test
    fun translate_knownAndUnknownMessages() {
        assertEquals("需为整数", ValidationText.translate("Input should be a valid integer"))
        assertEquals("至少 3 个字符", ValidationText.translate("String should have at least 3 characters"))
        assertEquals("存在多余字段", ValidationText.translate("Extra fields not permitted"))
        // 认不出的消息原样保留，避免把后端新增的提示吞成一句空话。
        assertEquals("something new", ValidationText.translate("something new"))
    }

    @Test
    fun labelOf_dropsQueryAndBodyPrefix() {
        assertEquals("点位", ValidationText.labelOf("body.point_id"))
        assertEquals("每页条数", ValidationText.labelOf("query.size"))
        assertNull(ValidationText.labelOf(null))
        assertNull(ValidationText.labelOf("body.unknown"))
    }
}
