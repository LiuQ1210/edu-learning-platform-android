package com.github.learningplatform.ui.article

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 文章内容变更（编辑成功）的跨页面通知。
 *
 * 编辑页保存后，详情页 / 我的发布可能仍在回退栈里，各自持有旧的 ViewModel 数据。
 * 这里用一个自增版本号做极简广播：页面回到前台（RESUMED）时对比自己记住的版本，
 * 发现变新就重新拉取。用版本号而不是一次性事件，避免「多个页面都在回退栈里时，
 * 谁先消费掉事件」的问题。
 */
object ArticleEvents {

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    /** 编辑/发布成功后调用；articleId 仅用于表达语义，刷新以版本号为准 */
    fun notifyChanged(articleId: Long) {
        if (articleId <= 0L) return
        _revision.update { it + 1L }
    }
}
