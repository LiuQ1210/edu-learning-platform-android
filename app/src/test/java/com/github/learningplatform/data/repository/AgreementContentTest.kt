package com.github.learningplatform.data.repository

import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.core.network.ApiException
import com.github.learningplatform.ui.readableMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgreementContentTest {

    @Test
    fun `replacePlaceholders uses real platform and operator`() {
        val html = "<p>【平台名称】由【运营主体名称】运营，生效日期：【生效日期】</p>"

        val replaced = AgreementContent.replacePlaceholders(html)

        assertTrue(replaced.contains(AgreementContent.PLATFORM_NAME))
        assertTrue(replaced.contains(AgreementContent.OPERATOR_NAME))
        assertTrue(replaced.contains(AgreementContent.EFFECTIVE_DATE))
        assertFalse(replaced.contains("【平台名称】"))
        assertFalse(replaced.contains("【运营主体名称】"))
        assertFalse(replaced.contains("【生效日期】"))
    }

    @Test
    fun `fallback html has concrete operator and effective date`() {
        val types = listOf("user_agreement", "privacy_policy", "about_us")

        types.forEach { type ->
            val html = AgreementContent.fallbackHtml(type)
            assertTrue(html.contains(AgreementContent.OPERATOR_NAME))
            assertTrue(html.contains(AgreementContent.EFFECTIVE_DATE))
            assertFalse(html.contains("【"))
        }
    }

    @Test
    fun `title placeholder is replaced and blank title falls back by type`() {
        assertEquals(
            "用户协议 - ${AgreementContent.PLATFORM_NAME}",
            AgreementContent.titleOrDefault("user_agreement", "用户协议 - 【平台名称】")
        )
        assertEquals("隐私政策", AgreementContent.titleOrDefault("privacy_policy", ""))
    }

    @Test
    fun `401 message asks user to login again instead of showing http code`() {
        val message = ApiException(Constants.CODE_UNAUTHORIZED, "HTTP错误: 401").readableMessage()

        assertEquals("登录已失效，请重新登录", message)
    }
}
