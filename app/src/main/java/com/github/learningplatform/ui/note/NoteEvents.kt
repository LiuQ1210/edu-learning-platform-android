package com.github.learningplatform.ui.note

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 笔记数据变更事件。
 *
 * 笔记本列表页与笔记详情页各自持有独立的 NotesViewModel，
 * 详情页删除成功后只能更新自己的 notes，列表页仍是旧数据。
 * 用带当前值的 StateFlow 记录「已删除待同步」的 noteId：
 * 列表页每次进入（含被重建）都能读到未消费的记录并刷新，不会像 SharedFlow 那样丢事件。
 */
object NoteEvents {

    private val _deletedIds = MutableStateFlow<Set<Long>>(emptySet())
    val deletedIds: StateFlow<Set<Long>> = _deletedIds.asStateFlow()

    fun notifyDeleted(noteId: Long) {
        _deletedIds.value = _deletedIds.value + noteId
    }

    /** 列表页刷新生效后调用，避免重复刷新 */
    fun consumeDeleted() {
        if (_deletedIds.value.isNotEmpty()) _deletedIds.value = emptySet()
    }
}
