package com.github.learningplatform.ui.video

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.github.learningplatform.data.ad.AdSlotPolicy
import com.github.learningplatform.data.ad.TakuAds
import com.github.learningplatform.data.ad.findActivity
import com.github.learningplatform.data.remote.dto.CommentDto
import com.github.learningplatform.data.remote.dto.HotReplyDto
import com.github.learningplatform.data.remote.dto.CourseDto
import com.github.learningplatform.domain.model.DailyTaskProgress
import com.github.learningplatform.domain.model.TaskCenterRules
import com.github.learningplatform.ui.common.Avatar
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.common.formatCount
import com.github.learningplatform.ui.community.UserProfileSheet
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.HighlightWash
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextSecondary
import com.github.learningplatform.ui.theme.pageGradientBrush
import java.util.Locale

/** 每看这么多条视频，插入一屏激励广告入口（后端未下发策略时的兜底） */
private const val AD_INTERVAL_VIDEOS = 5

/** 自动播前等待广告库存的最长时间（后端未下发策略时的兜底） */
private const val AUTO_PLAY_READY_TIMEOUT_MS = 5_000L

/** 短视频流的分页内容：视频页 or 激励广告入口页 */
private sealed interface FeedItem {
    data class Video(val course: CourseDto) : FeedItem

    /** 激励广告页：是否自动拉起、倒计时/跳过/频控由后端配置决定 */
    data object Ad : FeedItem
}

/**
 * 视频 Tab：短视频流（接口文档 6.1 videoType=1 + 6.3 播放凭证）。
 *
 * 短视频不传 lessonId，播放地址由 6.3 动态下发（限时签名 URL）。
 * 点赞/收藏复用统一互动接口（8.9 / 8.10，targetType=2）。
 */
@Composable
fun VideoScreen(
    onOpenPlayer: (Long, Long?) -> Unit,
    /** 评论头像上拉框里的跳转：文章 / 课程 / 完整主页 */
    onOpenArticle: (Long) -> Unit = {},
    onOpenCourse: (Long) -> Unit = {},
    onOpenFullProfile: (Long) -> Unit = {},
    viewModel: VideoViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val taskProgress by viewModel.taskProgress.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // 用户主动“跳过”的广告页不再自动播；滑回来也不弹，但手动按钮仍然可用
    val skippedAdPages = remember { mutableStateListOf<Int>() }
    // 本次进入视频页后的自动拉起次数，对应后端 maxAutoPerSession
    var autoPlayCount by remember { mutableStateOf(0) }
    // 点评论者头像查看其主页：存 userId，为空时不显示上拉框
    var profileSheetUserId by remember { mutableStateOf<Long?>(null) }

    // 点赞/收藏/分享失败都会写 message，必须在画面上可见（黑底视频流里没有别的位置）
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when {
            uiState.isLoading -> LoadingState()
            uiState.error != null -> ErrorState(
                message = uiState.error.orEmpty(),
                onRetry = viewModel::refresh
            )
            uiState.videos.isEmpty() -> EmptyState(message = "暂无短视频")
            else -> androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = uiState.isLoading && uiState.videos.isNotEmpty(),
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize()
            ) {
                // 每 N 条视频后插一屏激励广告入口；N、是否插、每日上限都来自后端配置。
                // 分页下标到视频下标的映射也在这里算好，后续浏览上报、定位、预加载都按视频下标走。
                val rewardSlot = TakuAds.config.reward
                val rewardPolicy = rewardSlot?.policy
                val adInterval = (rewardPolicy?.intervalVideos ?: AD_INTERVAL_VIDEOS).coerceAtLeast(1)
                val adDailyLimit = (rewardPolicy?.dailyLimit ?: TaskCenterRules.AD_DAILY_LIMIT)
                    .coerceAtLeast(1)
                val showWhenLimitReached = rewardPolicy?.showWhenLimitReached ?: true
                val adLimitReached = taskProgress.adCount >= adDailyLimit
                val feedItems = remember(
                    uiState.videos,
                    rewardSlot?.takuPlacementId,
                    adInterval,
                    adDailyLimit,
                    showWhenLimitReached,
                    adLimitReached,
                ) {
                    buildList {
                        uiState.videos.forEachIndexed { index, course ->
                            add(FeedItem.Video(course))
                            val afterVideoCount = index + 1
                            if (rewardSlot != null &&
                                afterVideoCount % adInterval == 0 &&
                                (!adLimitReached || showWhenLimitReached)
                            ) {
                                add(FeedItem.Ad)
                            }
                        }
                    }
                }
                val videoIndexByPage = remember(feedItems) {
                    var videoIndex = -1
                    feedItems.map { item ->
                        if (item is FeedItem.Video) ++videoIndex else -1
                    }
                }
                val pageByVideoIndex = remember(feedItems) {
                    feedItems.mapIndexedNotNull { page, item ->
                        page.takeIf { item is FeedItem.Video }
                    }
                }

                val pagerState = rememberPagerState(pageCount = { feedItems.size })

                // 从收藏/历史列表带 id 进来：列表加载完后自动跳到目标视频
                LaunchedEffect(viewModel) {
                    viewModel.focusIndex.collect { idx ->
                        idx?.let {
                            pageByVideoIndex.getOrNull(it)?.let { page -> pagerState.scrollToPage(page) }
                            viewModel.consumeFocus()
                        }
                    }
                }

                // 滑到哪一页就只让那一页持有播放器，避免同时解码多个视频
                LaunchedEffect(pagerState.currentPage, videoIndexByPage) {
                    val videoIndex = videoIndexByPage.getOrNull(pagerState.currentPage) ?: -1
                    if (videoIndex >= 0) viewModel.onPageChanged(videoIndex)
                }
                LaunchedEffect(pagerState.currentPage, feedItems.size) {
                    if (pagerState.currentPage >= feedItems.size - 2) viewModel.loadMore()
                }

                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (val item = feedItems.getOrNull(page)) {
                        is FeedItem.Ad -> VideoRewardAdPage(
                            isActive = page == pagerState.currentPage,
                            isSettled = page == pagerState.settledPage,
                            pageAllowed = page !in skippedAdPages,
                            autoPlayAllowed = page !in skippedAdPages &&
                                TakuAds.config.autoPlayEffective &&
                                autoPlayCount < (rewardPolicy?.maxAutoPerSession ?: 3),
                            policy = rewardPolicy ?: AdSlotPolicy(),
                            progress = taskProgress,
                            onAutoPlayed = { autoPlayCount++ },
                            onSkip = {
                                if (page !in skippedAdPages) skippedAdPages.add(page)
                                scope.launch {
                                    val target = (page + 1).coerceAtMost(feedItems.lastIndex)
                                    if (target > page) pagerState.animateScrollToPage(target)
                                }
                            },
                            onClaim = viewModel::claimAdReward
                        )
                        is FeedItem.Video -> {
                            val course = item.course
                            // 回调按 courseId 固定引用：避免每次主 state 刷新生成新 lambda、
                            // 导致相邻预加载页 VideoPage 因参数不等被迫重组。
                            val onToggleLike = remember(course.courseId) { { viewModel.toggleLike(course.courseId) } }
                            val onToggleFavorite = remember(course.courseId) { { viewModel.toggleFavorite(course.courseId) } }
                            val onOpenComments = remember(course.courseId) { { viewModel.openComments(course.courseId) } }
                            VideoPage(
                                course = course,
                                isActive = page == pagerState.currentPage,
                                playUrl = uiState.playUrls[course.courseId].orEmpty(),
                                commentCount = course.commentCount,
                                viewModel = viewModel,
                                onToggleLike = onToggleLike,
                                onToggleFavorite = onToggleFavorite,
                                onOpenComments = onOpenComments
                            )
                        }
                        null -> Unit
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    uiState.commentsTarget?.let {
        CommentsSheet(
            loading = uiState.commentsLoading,
            comments = uiState.comments,
            error = uiState.commentsError,
            hasMore = uiState.commentsHasMore,
            myUserId = uiState.myUserId,
            onLoadMore = viewModel::loadMoreComments,
            onPostComment = viewModel::postComment,
            onDeleteComment = viewModel::deleteComment,
            onAvatarClick = { uid -> if (uid > 0L) profileSheetUserId = uid },
            onDismiss = viewModel::closeComments
        )
    }

    // 评论者主页上拉框：叠在评论弹层之上，关闭后回到评论列表
    profileSheetUserId?.let { userId ->
        UserProfileSheet(
            userId = userId,
            onDismiss = { profileSheetUserId = null },
            onOpenFullProfile = {
                profileSheetUserId = null
                onOpenFullProfile(it)
            },
            onOpenArticle = {
                profileSheetUserId = null
                onOpenArticle(it)
            },
            onOpenCourse = {
                profileSheetUserId = null
                onOpenCourse(it)
            }
        )
    }
}

/**
 * 短视频流里的激励广告页。
 *
 * 页面停稳后自动倒计时拉取全屏激励视频：倒计时期间上滑离开、或点“跳过”，
 * 都会取消本次自动播放；加载失败/提前关闭时退回手动按钮。
 * 只有完整看完（SDK onReward）才由 ViewModel 调服务端领分，中途关闭不发分。
 */
@Composable
private fun VideoRewardAdPage(
    isActive: Boolean,
    isSettled: Boolean,
    pageAllowed: Boolean,
    autoPlayAllowed: Boolean,
    policy: AdSlotPolicy,
    progress: DailyTaskProgress,
    onAutoPlayed: () -> Unit,
    onSkip: () -> Unit,
    onClaim: (adId: String, seconds: Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var countdown by remember { mutableStateOf(0) }
    var autoPlayed by remember { mutableStateOf(false) }
    var skipped by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<TakuAds.RewardOutcome?>(null) }

    val adDailyLimit = policy.dailyLimit.coerceAtLeast(1)
    val reachedLimit = progress.adCount >= adDailyLimit
    val remainingAdCount = (adDailyLimit - progress.adCount).coerceAtLeast(0)
    val countdownSeconds = policy.countdownSeconds.coerceAtLeast(0)
    val readyTimeoutMs = policy.readyTimeoutMs.takeIf { it > 0 } ?: AUTO_PLAY_READY_TIMEOUT_MS.toInt()
    val allowSkip = policy.allowSkip

    // 后台/锁屏时不要倒计时，更不能把全屏广告拉到后台去
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 只在这一页真正被看到时准备广告，相邻预加载页不提前请求
    LaunchedEffect(isActive) {
        if (isActive) TakuAds.ensureRewardLoaded(context)
    }

    suspend fun playRewardAndClaim() {
        val activity = context.findActivity() ?: return
        outcome = null
        val result = TakuAds.playReward(activity)
        outcome = result
        if (result is TakuAds.RewardOutcome.Completed) {
            onClaim(result.showId, result.seconds)
        }
    }

    // 停稳且前台时倒计时自动拉起；滑走/切后台会直接取消本 effect
    LaunchedEffect(isSettled, resumed) {
        if (!isSettled || !resumed) {
            countdown = 0
            return@LaunchedEffect
        }
        if (!autoPlayAllowed || !policy.autoPlay || autoPlayed || playing || skipped || reachedLimit) {
            return@LaunchedEffect
        }

        // 等库存；等待期间滑走/跳过/切后台都能取消
        val readyNow = withTimeoutOrNull(readyTimeoutMs.toLong()) {
            while (!TakuAds.rewardReady && !TakuAds.rewardFailed && !skipped) delay(50)
            TakuAds.rewardReady
        } ?: false
        if (!readyNow || !isSettled || !resumed || skipped) return@LaunchedEffect

        for (remaining in countdownSeconds downTo 1) {
            if (!isSettled || !resumed || skipped) return@LaunchedEffect
            countdown = remaining
            delay(1_000)
        }
        countdown = 0
        if (!isSettled || !resumed || skipped || autoPlayed || context.findActivity() == null) {
            return@LaunchedEffect
        }

        autoPlayed = true
        onAutoPlayed()
        playing = true
        // 播放放到组合作用域里：广告 Activity 盖上来会让当前页 ON_PAUSE，
        // 不能因此把等待播放结果的协程取消掉，否则会出现“看完不发分”。
        scope.launch {
            try {
                playRewardAndClaim()
            } finally {
                playing = false
            }
        }
    }

    val ready = TakuAds.rewardReady
    val failed = TakuAds.rewardFailed
    val skipSuppressed = skipped || !pageAllowed
    val currentOutcome = outcome
    val completed = currentOutcome is TakuAds.RewardOutcome.Completed
    val closedEarly = currentOutcome is TakuAds.RewardOutcome.ClosedEarly
    val failedOutcome = currentOutcome is TakuAds.RewardOutcome.NotReady ||
        currentOutcome is TakuAds.RewardOutcome.ShowFailed ||
        currentOutcome is TakuAds.RewardOutcome.NotConfigured

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0E1526)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "广告",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 11.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )

            Spacer(Modifier.height(22.dp))
            Text(
                text = when {
                    reachedLimit -> "今日广告任务已完成"
                    playing -> "广告播放中…"
                    countdown > 0 -> "广告即将自动播放"
                    completed -> "广告已看完"
                    else -> "看广告得积分"
                },
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "+${policy.points} 积分",
                color = Color(0xFFFFD75E),
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = when {
                    reachedLimit ->
                        "每天最多 $adDailyLimit 条广告任务，明天再来吧"
                    playing ->
                        "请完整观看广告，中途关闭无法获得积分"
                    countdown > 0 ->
                        if (allowSkip) "上滑或点「跳过」可取消本次广告" else "上滑可取消本次广告"
                    completed ->
                        "广告已看完，上滑继续看视频"
                    closedEarly ->
                        "完整观看广告才能获得积分"
                    failedOutcome ->
                        "暂时没有可用广告，稍后再试或上滑继续"
                    failed ->
                        "暂时没有可用广告，点击按钮重试或上滑继续"
                    skipSuppressed ->
                        "已跳过本次广告，上滑继续看视频"
                    else ->
                        "完整观看一条广告即可获得积分\n" +
                            "今日还可观看 $remainingAdCount/$adDailyLimit 条"
                },
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )

            if (!reachedLimit) {
                Spacer(Modifier.height(28.dp))
                if (countdown > 0) {
                    Text(
                        text = "广告将在 $countdown 秒后自动播放",
                        color = Color(0xFFFFD75E),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    if (allowSkip) {
                        TextButton(
                            onClick = {
                                skipped = true
                                countdown = 0
                                onSkip()
                            }
                        ) {
                            Text(
                                text = "跳过",
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 14.sp
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            if (playing) return@Button
                            if (context.findActivity() == null) return@Button
                            skipped = false
                            autoPlayed = true
                            playing = true
                            scope.launch {
                                try {
                                    playRewardAndClaim()
                                } finally {
                                    playing = false
                                }
                            }
                        },
                        enabled = !playing && (ready || failed),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFFFC107),
                            contentColor = Color(0xFF1B1B1F),
                            disabledContainerColor = Color.White.copy(alpha = 0.14f),
                            disabledContentColor = Color.White.copy(alpha = 0.65f)
                        ),
                        modifier = Modifier.height(46.dp)
                    ) {
                        Text(
                            text = when {
                                playing -> "广告播放中…"
                                ready -> when {
                                    completed -> "再看一条 +${policy.points} 积分"
                                    closedEarly -> "重新观看 +${policy.points} 积分"
                                    else -> "观看广告 +${policy.points} 积分"
                                }
                                failed -> "重新加载广告"
                                else -> "广告加载中…"
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = when {
                    reachedLimit -> "上滑继续看视频"
                    playing -> "请完整观看广告，中途关闭无法获得积分"
                    countdown > 0 ->
                        if (allowSkip) "上滑或点「跳过」可取消自动播放" else "上滑可取消自动播放"
                    completed -> "广告已看完，积分结果见提示"
                    failedOutcome -> "暂时没有可用广告，稍后再试或上滑继续"
                    failed -> "暂时没有可用广告，点击按钮重试或上滑继续"
                    skipSuppressed -> "本次广告已跳过，上滑继续看视频"
                    ready -> "广告就绪，点击可立即观看"
                    else -> "广告加载中，请稍候…"
                },
                color = Color(0xFF7A8699),
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun VideoPage(
    course: CourseDto,
    isActive: Boolean,
    playUrl: String,
    commentCount: Int,
    viewModel: VideoViewModel,
    onToggleLike: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenComments: () -> Unit
) {
    // 简介默认两行截断；被截断时点一下原地展开全文（整块往上长），展开后给「收起」
    var introExpanded by remember(course.courseId) { mutableStateOf(false) }
    var introOverflow by remember(course.courseId) { mutableStateOf(false) }

    // 滑到别的视频时自动收起，回来还是默认的两行
    LaunchedEffect(isActive) { if (!isActive) introExpanded = false }

    Box(modifier = Modifier.fillMaxSize()) {
        // 未拿到播放凭证前先显示封面；拿到且处于当前页才真正起播
        if (isActive && playUrl.isNotBlank()) {
            ShortVideoPlayer(playUrl = playUrl, modifier = Modifier.fillMaxSize())
        } else {
            if (course.coverUrl.isNotBlank()) {
                NetImage(
                    url = course.coverUrl,
                    modifier = Modifier.fillMaxSize(),
                    radius = 0.dp
                )
            } else {
                // 后端未传封面（coverUrl 为空）时的兜底占位：深色背景 + 居中播放图标，
                // 避免非当前页只剩一块空白灰底；标题/时长仍由底部信息层叠加在上方。
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFF2B2B33), Color.Black)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            NavIcons.Play,
                            contentDescription = "封面占位",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
            // 当前页还在等待播放地址下发（playUrl 为空）时显示转圈；
            // 进入播放器后的首帧缓冲由 ShortVideoPlayer 内部监听 STATE_BUFFERING 处理。
            if (isActive && playUrl.isBlank()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
            }
        }

        // 底部渐变，保证文字可读
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.65f)
                        )
                    )
                )
        )

        // 右侧操作栏：点赞/收藏状态由 VideoActionBar 内部按 courseId 订阅独立互动流，
        // 点赞收藏只刷新这一栏，不牵动播放器与其他页面重组。
        VideoActionBar(
            courseId = course.courseId,
            viewModel = viewModel,
            commentCount = commentCount,
            onOpenComments = onOpenComments,
            onToggleLike = onToggleLike,
            onToggleFavorite = onToggleFavorite
        )

        // 左下信息：标题 → 时长/播放 → 简介；简介展开时整块往上长，不压住底部进度条
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 80.dp, bottom = 46.dp)
                // 展开/收起时高度做动画，视觉上就是「往上拉」
                .animateContentSize()
        ) {
            // 标题只做展示：不再支持点击跳课程详情（点击画面仍是暂停/播放）
            Text(
                text = course.title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "时长 " + formatSeconds(course.duration),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f)
                )
                Text(
                    // viewCount 为 null 表示后端没返回该字段，此时显示「—」而不是假的 0
                    text = course.viewCount?.let { formatCount(it) + " 次播放" } ?: "— 次播放",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.8f)
                )
            }

            // 简介：收起时两行 + …；被截断时点正文原地展开，展开后显示全文（超长在块内滚动）
            if (course.intro.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = course.intro,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = if (introExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        // 只按「两行状态」记录是否截断：展开后有没有滚动空间不影响收起后能否点开
                        if (!introExpanded && introOverflow != result.hasVisualOverflow) {
                            introOverflow = result.hasVisualOverflow
                        }
                    },
                    modifier = Modifier
                        .then(
                            // 特别长的简介限高滚动，避免展开后把标题顶出屏幕
                            if (introExpanded) {
                                Modifier
                                    .heightIn(max = 300.dp)
                                    .verticalScroll(rememberScrollState())
                            } else Modifier
                        )
                        .then(
                            if (!introExpanded && introOverflow) {
                                Modifier.clickable { introExpanded = true }
                            } else Modifier
                        )
                )
            }

            // 「收起」只在展开时出现，放在简介下方（和参考效果一致）
            if (introExpanded) {
                Text(
                    text = "收起",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { introExpanded = false }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * 右侧点赞/评论/收藏操作栏。
 *
 * 只订阅本 courseId 对应的互动状态：点赞/收藏回包只更新这一条 meta，
 * 本栏单独重组；父级 VideoPage、播放器、相邻页面都不参与刷新。
 */
@Composable
private fun VideoActionBar(
    courseId: Long,
    viewModel: VideoViewModel,
    commentCount: Int,
    onToggleLike: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenComments: () -> Unit
) {
    val meta by remember(courseId) {
        viewModel.interaction.map { it[courseId] }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    val current = meta ?: InteractionMeta()

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 46.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            VideoAction(
                icon = NavIcons.Favorite,
                label = formatCount(current.likeCount),
                tint = if (current.isLiked) Color(0xFFFF4D6A) else Color.White,
                onClick = onToggleLike
            )
            VideoAction(
                icon = NavIcons.Comment,
                label = formatCount(commentCount),
                onClick = onOpenComments
            )
            VideoAction(
                icon = NavIcons.Bookmark,
                label = formatCount(current.favoriteCount),
                tint = if (current.isFavorited) Color(0xFFFFC107) else Color.White,
                onClick = onToggleFavorite
            )
        }
    }
}

@Composable
private fun VideoAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = Color.White
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                // 视频页是黑色全屏，不能铺浅色渐变（会变成一块突兀的亮斑）。
                // 这里用半透明白，让封面透出来 —— 视频操作按钮的常规做法。
                .background(Color.White.copy(alpha = 0.18f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White
        )
    }
}

/**
 * 单个短视频播放器。
 *
 * 只在所在页可见时创建，离开页面立即 release —— 短视频流里同时存活多个
 * ExoPlayer 会瞬间吃满解码器并触发 OOM。
 */
// PlayerView / setShutterBackgroundColor 标记为 @UnstableApi，
// 用 androidx.annotation.OptIn（而不是 Kotlin 的 @file:OptIn）才能真正让 lint 认可
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun ShortVideoPlayer(
    playUrl: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val player = remember(playUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(playUrl))
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }
    var isPlaying by remember { mutableStateOf(false) }
    // 首帧缓冲中：prepare 到 STATE_READY 之间保持 true，中央显示转圈，避免黑屏像卡死
    var isBuffering by remember { mutableStateOf(true) }
    var pos by remember { mutableStateOf(0L) }
    var dur by remember { mutableStateOf(0L) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    LaunchedEffect(player) {
        while (true) {
            if (player.duration > 0) dur = player.duration
            pos = player.currentPosition
            isPlaying = player.isPlaying
            kotlinx.coroutines.delay(500)
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            factory = {
                PlayerView(it).apply {
                    useController = false
                    this.player = player
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // 点击画面暂停/播放
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable { if (player.isPlaying) player.pause() else player.play() }
        )

        // 首帧缓冲中：中央转圈，优先于暂停按钮，避免远程视频缓冲期间黑屏无反馈
        if (isBuffering) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color.White)
            }
        }

        // 暂停时中央显示播放按钮（缓冲中不叠加，避免两个控件重叠）
        if (!isPlaying && !isBuffering) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable { player.play() },
                contentAlignment = Alignment.Center
            ) {
                Icon(NavIcons.Play, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(36.dp))
            }
        }

        // 底部进度条
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 16.dp, start = 12.dp, end = 12.dp)
        ) {
            Text(fmt(pos), style = MaterialTheme.typography.labelSmall, color = Color.White)
            Slider(
                value = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                onValueChange = { if (dur > 0) player.seekTo((it * dur).toLong()) },
                // 进度条整体高度取原来（24dp）的一半：轨道、滑块跟着一起变细，
                // 横向拖动/点击seek的行为不变（已在模拟器上验证拖到 1:12）
                modifier = Modifier.weight(1f).height(12.dp),
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = Color.White, activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                )
            )
            Text(fmt(dur), style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

private fun fmt(ms: Long): String {
    if (ms <= 0) return "00:00"
    val s = ms / 1000; return String.format(Locale.CHINA, "%02d:%02d", s / 60, s % 60)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CommentsSheet(
    loading: Boolean,
    comments: List<CommentDto>,
    error: String?,
    hasMore: Boolean,
    myUserId: Long,
    onLoadMore: () -> Unit,
    onPostComment: (String, Long) -> Unit,
    onDeleteComment: (Long) -> Unit,
    onAvatarClick: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    // 从评论通知进来时要定位高亮的评论 id；读取后即清空，避免二次进入重复滚动
    val highlightCommentId = remember {
        VideoCommentHighlightBus.highlightCommentId.also {
            VideoCommentHighlightBus.highlightCommentId = null
        }
    }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(highlightCommentId, comments.size) {
        val target = highlightCommentId ?: return@LaunchedEffect
        val rootIdx = comments.indexOfFirst { it.commentId == target }
        val parentIdx = if (rootIdx >= 0) rootIdx else
            comments.indexOfFirst { c -> c.hotReplies.any { r -> r.commentId == target } }
        if (parentIdx >= 0) listState.animateScrollToItem(parentIdx)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .padding(horizontal = 16.dp)
        ) {
            // 回复目标：既要知道「回复谁」（用于提示），也要知道「回复哪条评论」（parentId）
            var replyToUser by remember { mutableStateOf<String?>(null) }
            var replyToCommentId by remember { mutableStateOf<Long?>(null) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "评论",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${comments.size} 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextHint
                )
            }
            Spacer(Modifier.height(12.dp))

            when {
                loading && comments.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth()) { LoadingState() }
                error != null && comments.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth()) { ErrorState(message = error) }
                comments.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth()) { EmptyState(message = "还没有评论") }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(pageGradientBrush(strong = true)),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(comments, key = { it.commentId }) { comment ->
                        CommentRow(
                            comment = comment,
                            highlighted = comment.commentId == highlightCommentId,
                            highlightReplyId = highlightCommentId,
                            forceExpand = comment.hotReplies.any { it.commentId == highlightCommentId },
                            isMine = comment.userId == myUserId,
                            myUserId = myUserId,
                            onReply = {
                                replyToCommentId = comment.commentId
                                replyToUser = comment.userName
                            },
                            onReplyReply = { reply ->
                                replyToCommentId = reply.commentId
                                replyToUser = reply.userName
                            },
                            onDelete = { onDeleteComment(comment.commentId) },
                            onDeleteReply = onDeleteComment,
                            onAvatarClick = { onAvatarClick(comment.userId) }
                        )
                    }
                    if (hasMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "加载更多",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable(onClick = onLoadMore)
                                )
                            }
                        }
                    }
                }
            }

            // 底部评论输入框
            Spacer(Modifier.height(8.dp))
            if (replyToUser != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("回复 @$replyToUser", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        replyToUser = null
                        replyToCommentId = null
                    }) { Text("取消", color = TextHint) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                var input by remember { mutableStateOf("") }
                androidx.compose.material3.OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(if (replyToUser != null) "回复 @$replyToUser..." else "说点什么...", color = TextHint) },
                    shape = RoundedCornerShape(24.dp),
                    singleLine = true
                )
                Spacer(Modifier.width(8.dp))
                androidx.compose.material3.TextButton(
                    onClick = {
                        if (input.isNotBlank()) {
                            // 正文只存用户输入的内容；「回复谁」由 parentId + replyToName 表达，
                            // 不再把「回复 @xxx:」拼进正文（否则会变成一条普通顶级评论）
                            onPostComment(input.trim(), replyToCommentId ?: 0L)
                            input = ""
                            replyToUser = null
                            replyToCommentId = null
                        } else {
                            // 空内容点击发送没有任何反馈，用户会以为按钮坏了，这里明确提示
                            android.widget.Toast.makeText(
                                context,
                                "请输入评论内容",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                ) {
                    Text("发送", color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: CommentDto,
    highlighted: Boolean = false,
    highlightReplyId: Long? = null,
    forceExpand: Boolean = false,
    isMine: Boolean = false,
    myUserId: Long = 0L,
    onReply: () -> Unit = {},
    onDelete: () -> Unit = {},
    onDeleteReply: (Long) -> Unit = {},
    onReplyReply: (HotReplyDto) -> Unit = {},
    onAvatarClick: () -> Unit = {}
) {
    var liked by remember { mutableStateOf(comment.isLiked) }
    var likeCnt by remember { mutableStateOf(comment.likeCount) }
    Row(modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(if (highlighted) HighlightWash else Color.Transparent)
        .padding(horizontal = if (highlighted) 8.dp else 0.dp, vertical = 10.dp)
    ) {
        Avatar(
            url = comment.userAvatar,
            name = comment.userName,
            size = 36.dp,
            onClick = onAvatarClick
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = comment.userName.ifBlank { "匿名用户" },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            // 点击评论正文即进入回复，不再单独放回复图标
            Text(
                text = comment.content,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.clickable(onClick = onReply)
            )
            Spacer(Modifier.height(4.dp))
            var expanded by remember { mutableStateOf(forceExpand) }
            LaunchedEffect(forceExpand) { if (forceExpand) expanded = true }
            Text(
                text = if (comment.replyCount > 0) {
                    (if (expanded) "收起回复" else "查看 " + comment.replyCount + " 条回复")
                } else comment.createTime,
                style = MaterialTheme.typography.bodySmall,
                color = if (comment.replyCount > 0)     Primary else TextHint,
                modifier = if (comment.replyCount > 0) Modifier.clickable { expanded = !expanded } else Modifier
            )
            // 展开显示回复：缩进在父评论下方（抖音式），不再与顶级评论平铺在一行
            if (expanded && comment.hotReplies.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Column(
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.04f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    comment.hotReplies.forEachIndexed { index, reply ->
                        if (index > 0) Spacer(Modifier.height(6.dp))
                        val replyHighlighted = reply.commentId == highlightReplyId
                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (replyHighlighted) HighlightWash else Color.Transparent)
                                .padding(horizontal = if (replyHighlighted) 6.dp else 0.dp)
                                .clickable { onReplyReply(reply) }
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = reply.userName + (reply.replyToName?.let { " 回复 $it" } ?: "") + "：" + reply.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                            if (reply.userId == myUserId) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "删除",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFFF4D6A),
                                    modifier = Modifier.clickable { onDeleteReply(reply.commentId) }
                                )
                            }
                        }
                    }
                }
            }
        }
        // 删除按钮固定在评论最右侧（仅自己的评论显示）
        if (isMine) {
            Spacer(Modifier.width(10.dp))
            Text(
                "删除",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.clickable { onDelete() }
            )
        }
    }
}

private fun formatSeconds(seconds: Int): String =
    if (seconds <= 0) "--:--"
    else String.format(Locale.CHINA, "%02d:%02d", seconds / 60, seconds % 60)
