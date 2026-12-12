package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.data.remote.ReportApi
import com.github.learningplatform.data.remote.dto.ReportCommentRequest
import com.github.learningplatform.data.remote.dto.ReportPostRequest
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/**
 * 举报接口解析回归：原因字典在顶层 `reasons`（不是 `data`），
 * 帖子/评论举报的 id 必须按当前后端要求序列化成字符串。
 */
class ReportRepositoryTest {

    @Test
    fun `parses top-level reasons dictionary`() = runTest {
        val repository = ReportRepository(
            FakeReportApi(
                reasons = json(
                    """
                    {"code":0,"msg":"操作成功","reasons":[
                      {"code":"1","label":"广告引流"},
                      {"code":"9","label":"其他"}
                    ]}
                    """
                )
            )
        )

        val reasons = repository.getReasons()

        assertEquals(2, reasons.size)
        assertEquals("1", reasons[0].code)
        assertEquals("广告引流", reasons[0].label)
        assertEquals("9", reasons[1].code)
    }

    @Test
    fun `report post sends string ids and returns server message`() = runTest {
        val api = FakeReportApi()
        val repository = ReportRepository(api)

        val message = repository.reportPost(
            postId = 245L,
            reasonCode = "9",
            detail = "补充说明"
        )

        assertEquals("举报已提交，我们会尽快处理", message)
        val request = requireNotNull(api.lastPostRequest)
        assertEquals("245", request.postId)
        assertEquals("9", request.reasonCode)
        assertEquals("补充说明", request.detail)
    }

    @Test
    fun `report comment sends string id and returns server message`() = runTest {
        val api = FakeReportApi()
        val repository = ReportRepository(api)

        val message = repository.reportComment(
            commentId = 367L,
            reasonCode = "2",
            detail = ""
        )

        assertEquals("举报已提交，我们会尽快处理", message)
        val request = requireNotNull(api.lastCommentRequest)
        assertEquals("367", request.commentId)
        assertEquals("2", request.reasonCode)
    }

    @Test
    fun `duplicate report throws business exception with server message`() = runTest {
        val repository = ReportRepository(
            FakeReportApi(
                postResponse = json(
                    """{"code":500,"msg":"你已举报过该内容，请等待处理结果"}"""
                )
            )
        )

        val error = try {
            repository.reportPost(245L, "9", "")
            null
        } catch (e: ApiException) {
            e
        }

        assertTrue(error != null)
        val apiError = requireNotNull(error)
        assertEquals(500, apiError.code)
        assertEquals("你已举报过该内容，请等待处理结果", apiError.message)
    }

    private fun json(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

    private class FakeReportApi(
        private val reasons: JsonObject = Json.parseToJsonElement(
            """{"code":0,"msg":"操作成功","reasons":[]}"""
        ).jsonObject,
        private val postResponse: JsonObject = Json.parseToJsonElement(
            """{"code":0,"msg":"举报已提交，我们会尽快处理","reportId":1003}"""
        ).jsonObject,
        private val commentResponse: JsonObject = Json.parseToJsonElement(
            """{"code":0,"msg":"举报已提交，我们会尽快处理","reportId":1004}"""
        ).jsonObject
    ) : ReportApi {
        var lastPostRequest: ReportPostRequest? = null
        var lastCommentRequest: ReportCommentRequest? = null

        override suspend fun getReasons(): Response<JsonObject> = Response.success(reasons)

        override suspend fun reportPost(body: ReportPostRequest): Response<JsonObject> {
            lastPostRequest = body
            return Response.success(postResponse)
        }

        override suspend fun reportComment(body: ReportCommentRequest): Response<JsonObject> {
            lastCommentRequest = body
            return Response.success(commentResponse)
        }
    }
}
