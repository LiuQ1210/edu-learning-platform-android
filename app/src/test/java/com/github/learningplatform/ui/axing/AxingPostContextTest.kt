package com.github.learningplatform.ui.axing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 社区帖子内「问阿星」的纯逻辑测试。
 *
 * 覆盖两件容易回归的事：
 *  - 每轮问题都带帖子标题 / 正文 / 评论，追问不会因为检索不到而丢上下文；
 *  - 普通问题限制「只根据本贴」，只有用户明确找相关帖子时才放开。
 */
class AxingPostContextTest {

    private val context = AxingPostContext(
        title = "Java 集合面试题复盘：HashMap 那点事",
        author = "何知夏",
        category = "java",
        publishTime = "2026-12-10 17:54:40",
        likeCount = 0,
        commentCount = 2,
        viewCount = 7,
        content = "面了一家小公司，问了 HashMap 的扩容和树化。\n扩容：负载因子 0.75。\n树化：链表长度到 8。",
        comments = listOf(
            AxingPostComment("陆时野", "写得很清楚，收藏了。"),
            AxingPostComment("沈知遇", "扩容和树化这两点总结得好。")
        ),
        imageCount = 1
    )

    @Test
    fun `html to plain text keeps paragraphs and strips tags`() {
        val html = "<p>第一段</p><p>第二段 &amp; 补充</p><img src=\"x\">"
        assertEquals("第一段\n第二段 & 补充", htmlToPlainText(html))
    }

    @Test
    fun `community question carries title metadata body comments and user question`() {
        val question = AxingPostViewModel.buildCommunityQuestion(
            title = context.title,
            context = context,
            text = "这篇帖子讲了什么？"
        )

        assertTrue(question.startsWith("我正在看社区帖子《Java 集合面试题复盘：HashMap 那点事》。"))
        assertTrue(question.contains("作者：何知夏"))
        assertTrue(question.contains("分类：java"))
        assertTrue(question.contains("点赞：0；评论：2；浏览：7"))
        assertTrue(question.contains("【帖子正文】"))
        assertTrue(question.contains("扩容：负载因子 0.75。"))
        assertTrue(question.contains("【评论区摘录】"))
        assertTrue(question.contains("陆时野：写得很清楚，收藏了。"))
        assertTrue(question.contains("【配图】本帖含 1 张图片"))
        assertTrue(question.contains("请只根据这篇帖子的内容回答，不要引用其他帖子"))
        assertTrue(question.endsWith("【我的问题】这篇帖子讲了什么？"))
    }

    @Test
    fun `related post question allows other posts`() {
        val question = AxingPostViewModel.buildCommunityQuestion(
            title = context.title,
            context = context,
            text = "有没有相关的帖子？"
        )

        assertTrue(AxingPostViewModel.isRelatedPostQuestion("有没有相关的帖子？"))
        assertTrue(question.contains("可以结合社区里的其他相关帖子回答"))
        assertFalse(question.contains("不要引用其他帖子"))
    }

    @Test
    fun `long body is truncated with a notice`() {
        val long = context.copy(content = "正".repeat(AxingPostViewModel.MAX_CONTEXT_CHARS + 10))
        val question = AxingPostViewModel.buildCommunityQuestion(context.title, long, "总结一下")

        assertTrue(question.contains("（正文过长，以上为前 ${AxingPostViewModel.MAX_CONTEXT_CHARS} 字）"))
        assertFalse(question.contains("正".repeat(AxingPostViewModel.MAX_CONTEXT_CHARS + 1)))
    }

    @Test
    fun `comments are capped and each excerpt is shortened`() {
        val many = context.copy(
            comments = (1..12).map {
                AxingPostComment("用户$it", "评论$it-" + "长".repeat(120))
            }
        )
        val question = AxingPostViewModel.buildCommunityQuestion(context.title, many, "评论区说了什么？")

        assertTrue(question.contains("用户${AxingPostViewModel.MAX_COMMENTS}："))
        assertFalse(question.contains("用户${AxingPostViewModel.MAX_COMMENTS + 1}："))
        assertFalse(question.contains("长".repeat(AxingPostViewModel.MAX_COMMENT_CHARS + 1)))
    }
}
