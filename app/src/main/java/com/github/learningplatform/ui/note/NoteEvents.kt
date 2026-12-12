package com.github.learningplatform.ui.note

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 笔记删除事件的跨页面通知。
 *
 * 列表页与详情页各自持有一个 `NotesViewModel` 实例：详情页删除成功后只能改自己的
 * `notes`，列表页那份还是旧的。这里做一条极简广播：
 *
 *  - [notifyDeleted]：详情页删除成功后写入 noteId；
 *  - [deletedIds]：列表页订阅，读到非空就 refresh 一次；
 *  - [consumeDeleted]：列表页刷新后清空，避免重复刷新。
 *
 * 说明：本文件是为修复 master 上 `NoteEvents` 未定义导致的编译错误而补的最小实现，
 * 若后端同学随后补交了正式版本，请以他的实现为准替换掉这里。
 */
object NoteEvents {

    private val _deletedIds = MutableStateFlow<Set<Long>>(emptySet())

    /** 待消费的已删除笔记 id；列表页刷新后调用 [consumeDeleted] 清空 */
    val deletedIds: StateFlow<Set<Long>> = _deletedIds.asStateFlow()

    /** 详情页删除成功后广播一次 */
    fun notifyDeleted(noteId: Long) {
        if (noteId <= 0L) return
        _deletedIds.update { it + noteId }
    }

    /** 列表页已按 [deletedIds] 刷新过，清空待消费记录 */
    fun consumeDeleted() {
        _deletedIds.value = emptySet()
    }
}
