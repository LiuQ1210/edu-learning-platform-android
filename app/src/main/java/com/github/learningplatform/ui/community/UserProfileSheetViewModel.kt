package com.github.learningplatform.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.local.UserPreferences
import com.github.learningplatform.data.remote.dto.ArticleDto
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.data.repository.CourseRepository
import com.github.learningplatform.data.repository.FollowRepository
import com.github.learningplatform.data.repository.UserRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 评论头像上拉框的 UI 状态；[userId] 用于避免切换用户时闪现上一个人的资料 */
data class UserProfileSheetUiState(
    val userId: Long = 0L,
    val loading: Boolean = false,
    /** 资料是否已成功拉到：用来区分「加载失败」和「用户昵称本就是空」 */
    val hasProfile: Boolean = false,
    val nickname: String = "",
    val avatar: String = "",
    val bio: String = "",
    val sexLabel: String = "",
    val followCount: Int = 0,
    val fansCount: Int = 0,
    val likeReceivedCount: Int = 0,
    val articleCount: Int = 0,
    /** 是否为当前登录用户本人：本人不显示「关注」按钮 */
    val isSelf: Boolean = false,
    val isFollowing: Boolean = false,
    val submitting: Boolean = false,
    /** 只取前几条做预览，完整列表在「查看完整主页」里看 */
    val articles: List<ArticleDto> = emptyList(),
    val courses: List<CourseDto> = emptyList(),
    val error: String? = null
)

/**
 * 评论头像上拉框：展示被点用户的公开资料与其已发布内容。
 *
 * 数据源与社区个人主页一致：
 *  - 资料 + 文章：`GET /api/v1/user/publicProfile?userId=` + `GET /api/v1/post/list?userId=`
 *    （[UserRepository.getBlogHome] 一次封装好，返回 isSelf / isFollowing / 计数）
 *  - 课程：`GET /api/v1/course/list?authorId=`（后端只返回已审核已发布课程）
 *  - 关注/取关：`/api/v1/follow/add|cancel?targetUserId=`
 *
 * 只加载前 [PREVIEW_ARTICLES] 篇文章和 [PREVIEW_COURSES] 门课程：上拉框是
 * 「快速看一眼」，不把整个主页塞进来，需要更多内容时进完整主页。
 */
@HiltViewModel
class UserProfileSheetViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val courseRepository: CourseRepository,
    private val followRepository: FollowRepository,
    private val userPreferences: UserPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(UserProfileSheetUiState())
    val uiState: StateFlow<UserProfileSheetUiState> = _uiState.asStateFlow()

    fun load(userId: Long) {
        if (userId <= 0L) {
            _uiState.value = UserProfileSheetUiState(userId = userId, error = "没有找到这位用户")
            return
        }
        viewModelScope.launch {
            // 先整体复位：换一个用户时不能保留上一个人的昵称/头像/文章
            _uiState.value = UserProfileSheetUiState(userId = userId, loading = true)
            // 后端 publicProfile 一般会回 isSelf，这里再用本机登录态兜一次，
            // 避免接口漏字段时对着自己的头像显示「关注」按钮
            val myUserId = runCatching { userPreferences.currentUserId() }.getOrDefault("")
            val isSelfByLocal = myUserId.isNotBlank() && myUserId == userId.toString()
            try {
                val blog = userRepository.getBlogHome(
                    userId = userId,
                    pageNum = 1,
                    pageSize = PREVIEW_ARTICLES
                )
                // 课程失败不算整体失败：资料与文章已经能看，课程区块留空即可
                val courses = runCatching {
                    courseRepository.getCourses(
                        pageNum = 1,
                        pageSize = PREVIEW_COURSES,
                        authorId = userId,
                        forceRefresh = true
                    ).list
                }.getOrDefault(emptyList())
                _uiState.value = UserProfileSheetUiState(
                    userId = userId,
                    loading = false,
                    hasProfile = true,
                    nickname = blog.nickname,
                    avatar = blog.avatar,
                    bio = blog.bio,
                    sexLabel = blog.sexLabel,
                    followCount = blog.followCount,
                    fansCount = blog.fansCount,
                    likeReceivedCount = blog.likeReceivedCount,
                    articleCount = blog.articleCount,
                    isSelf = blog.isSelf || isSelfByLocal,
                    isFollowing = blog.isFollowing,
                    articles = blog.articles.list,
                    courses = courses
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // 资料拉不到时仍然允许点「查看完整主页」再试一次
                _uiState.value = UserProfileSheetUiState(
                    userId = userId,
                    isSelf = isSelfByLocal,
                    error = e.readableMessage()
                )
            }
        }
    }

    /** 关注 / 取消关注：与社区主页一致，写完后回读关注态与粉丝数，避免连点导致本地状态与库不一致 */
    fun toggleFollow() {
        val state = _uiState.value
        if (state.submitting || state.isSelf || state.userId <= 0L) return
        val targetUserId = state.userId
        val wasFollowed = state.isFollowing
        viewModelScope.launch {
            _uiState.value = state.copy(submitting = true, error = null)
            try {
                if (wasFollowed) {
                    followRepository.cancelFollow(targetUserId)
                } else {
                    followRepository.addFollow(targetUserId)
                }
                val counts = runCatching { followRepository.getFollowCount(targetUserId) }
                    .getOrDefault(emptyMap())
                val following = runCatching {
                    followRepository.getFollowStatus(listOf(targetUserId)).contains(targetUserId)
                }.getOrNull() ?: !wasFollowed
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    isFollowing = following,
                    fansCount = counts["fansCount"] ?: state.fansCount,
                    followCount = counts["followCount"] ?: state.followCount
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(
                    submitting = false,
                    error = e.readableMessage()
                )
            }
        }
    }
}

/** 上拉框里文章预览条数 */
private const val PREVIEW_ARTICLES = 3

/** 上拉框里课程预览条数 */
private const val PREVIEW_COURSES = 3
