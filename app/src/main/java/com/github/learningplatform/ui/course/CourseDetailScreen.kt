package com.github.learningplatform.ui.course

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.learningplatform.data.remote.dto.CourseChapterDto
import com.github.learningplatform.data.remote.dto.CourseLessonDto
import com.github.learningplatform.domain.model.CoursePublisher
import com.github.learningplatform.ui.axing.AxingCourseEntryCard
import com.github.learningplatform.ui.common.Avatar
import com.github.learningplatform.ui.common.EmptyState
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.MetaText
import com.github.learningplatform.ui.common.NetImage
import com.github.learningplatform.ui.common.SectionHeader
import com.github.learningplatform.ui.common.VideoTypeBadge
import com.github.learningplatform.ui.common.formatCount
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.HighlightWash
import com.github.learningplatform.ui.theme.surfaceWashBrush
import com.github.learningplatform.ui.theme.pageGradientBrush
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 课程详情（接口文档 6.2 / 6.3 / 6.4 / 6.5 / 6.6）。
 *
 * 交互要点：
 *  - 长视频（videoType=2）展示章节目录，选节播放；短视频（1）直接播放。
 *  - 加入课程（3.4）与收藏（8.9）都需登录，未登录时后端返回 401，由拦截器统一处理。
 *  - 评分提交后覆盖更新，故分段选择器没有「取消评分」入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailScreen(
    courseId: Long,
    onBack: () -> Unit,
    onOpenPlayer: (Long, Long?) -> Unit,
    onOpenAxing: (Long, String) -> Unit,
    /** 点发布者卡片进其个人主页：userId + 是否本人 */
    onOpenPublisher: (Long, Boolean) -> Unit,
    /** 加入购物车成功后跳到购物车结算 */
    onOpenCart: () -> Unit = {},
    viewModel: CourseDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val highlightLessonId = remember { LessonHighlightBus.highlightLessonId.also { LessonHighlightBus.highlightLessonId = null } }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // 点到「需购买」的课时才弹购买提示，不打断浏览
    var purchasePrompt by remember { mutableStateOf(false) }
    // 退出免费课程前的二次确认
    var quitPrompt by remember { mutableStateOf(false) }
    // 课程简介默认折叠到三行。状态提到页面级：LazyColumn 会回收划出屏幕的 item，
    // 放在 item 内部的话往下翻再回来会莫名其妙被收起。
    var introExpanded by remember(courseId) { mutableStateOf(false) }

    LaunchedEffect(courseId) { viewModel.load(courseId) }

    // 从发布者主页返回时回读一次关注态（首次 ON_RESUME 由 load 负责，跳过避免重复请求）
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumedOnce by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (resumedOnce) {
                    viewModel.refreshPublisher()
                    // 从购物车返回：刚移除/刚结算的课要把「去结算」恢复成「加入购物车」
                    viewModel.refreshCartState()
                } else {
                    resumedOnce = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 从通知点进来时自动滚动到包含高亮课的章节
    LaunchedEffect(highlightLessonId, uiState.detail) {
        val target = highlightLessonId ?: return@LaunchedEffect
        val detail = uiState.detail ?: return@LaunchedEffect
        // 计算高亮课在第几个章节：前面有多少个非章节 item
        var itemIndex = 0
        var found = false
        for (chapter in detail.chapters) {
            // 每个章节是一个 item
            if (chapter.lessons.any { it.lessonId == target }) {
                found = true
                break
            }
            itemIndex++
        }
        if (found) {
            // 章节前面还有 Header、简介等 item（粗略估计 3 个）
            listState.animateScrollToItem(itemIndex + 3)
        }
    }

    LaunchedEffect(uiState.message) {
        // 先消费再展示：中途离开页面时 message 不会残留，返回后不会被重复弹一次
        val text = uiState.message ?: return@LaunchedEffect
        viewModel.consumeMessage()
        snackbarHostState.showSnackbar(text)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // 底部主操作：免费课直接加入；付费课先弹确认框，确认后下单 + 模拟支付
        bottomBar = {
            val d = uiState.detail
            if (d != null && !uiState.isLoading) {
                val free = isFreeCourse(d.price, d.isFree == 1)
                CourseBottomBar(
                    joined = d.isJoined,
                    isFree = free,
                    locked = uiState.isLocked(d),
                    playable = d.chapters.any { it.lessons.isNotEmpty() } || d.lessons.isNotEmpty(),
                    busy = uiState.purchasing || uiState.joining,
                    cartBusy = uiState.cartAdding,
                    inCart = uiState.inCart,
                    onJoin = { if (free) viewModel.purchase() else viewModel.addToCart(onOpenCart) },
                    onOpenCart = onOpenCart,
                    onQuit = { quitPrompt = true },
                    onPlay = {
                        onOpenPlayer(
                            courseId,
                            (d.chapters.flatMap { it.lessons } + d.lessons).firstOrNull()?.lessonId
                        )
                    }
                )
            }
        }
    ) { padding ->
        val m = Modifier
            .padding(padding)
            .fillMaxSize()
            .background(pageGradientBrush(strong = true))

        when {
            uiState.isLoading -> LoadingState(m)
            uiState.error != null -> ErrorState(
                message = uiState.error.orEmpty(),
                modifier = m,
                onRetry = { viewModel.load(courseId) }
            )
            uiState.detail == null -> EmptyState(message = "课程不存在", modifier = m)
            else -> {
                val detail = uiState.detail!!
                // 新后端按整门课下发锁定态：videoLocked=true 时全部 videoUrl 已置空，
                // 前端不再自己取前两节做“试看”，否则点进去只会拿到空地址。
                val lockedAll = uiState.isLocked(detail)
                // 【任务④：下拉强制回源】内容外层包 Material3 下拉刷新手势：
                // 下拉触发 viewModel.refresh()（forceRefresh=true，跳过缓存直接回源并覆盖缓存）。
                PullToRefreshBox(
                    isRefreshing = uiState.isRefreshing,
                    onRefresh = viewModel::refresh,
                    modifier = m
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                    item {
                        Box {
                            NetImage(
                                url = detail.coverUrl,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f),
                                radius = 0.dp
                            )
                            /*
                             * 封面顶部由深到透明的渐变。
                             *
                             * 返回键是纯白图标直接压在封面上：封面一旦是白底或浅色
                             * （比如 MySQL 那门课的白底书封），白色箭头就和背景糊在一起，
                             * 用户看不到返回入口。封面图是后端下发的，颜色不可控，
                             * 所以靠一层固定遮罩给白色图标兜住对比度，而不是给图标换颜色
                             * （深色封面上又会反过来看不见）。
                             */
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(88.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = 0.5f),
                                                Color.Transparent
                                            )
                                        )
                                    )
                            )
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.padding(4.dp)
                            ) {
                                Icon(
                                    NavIcons.ArrowBack,
                                    contentDescription = "返回",
                                    tint = Color.White
                                )
                            }
                        }
                    }

                    item {
                        CourseHeader(
                            detail = uiState.detail!!,
                            locked = lockedAll,
                            isLiked = uiState.isLiked,
                            isFavorited = uiState.isFavorited,
                            onToggleLike = viewModel::toggleLike,
                            onToggleFavorite = viewModel::toggleFavorite
                        )
                    }

                    // AI 阿星固定入口：放在课程标题信息下方，不再用可拖拽的悬浮球。
                    // 点击带上课程 id / 标题，进入助手后直接以这门课为上下文。
                    // 付费未购买（videoLocked=true）时不展示入口：否则用户能通过
                    // 阿星总结绕过课程锁；免费/已购/作者/管理员仍保留。
                    if (uiState.canUseAxing(detail)) {
                        item(key = "axing-entry") {
                            AxingCourseEntryCard(
                                onClick = { onOpenAxing(courseId, detail.title) },
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }

                    // 发布者：后端 publicProfile（昵称/头像/简介/粉丝）+ 已发布课程数；点击进个人主页
                    item(key = "publisher-${detail.authorId}") {
                        PublisherSection(
                            publisher = uiState.publisher,
                            fallbackName = detail.authorName,
                            submitting = uiState.followSubmitting,
                            onFollow = viewModel::togglePublisherFollow,
                            onOpen = {
                                val publisherId = uiState.publisher?.userId ?: detail.authorId
                                if (publisherId > 0) {
                                    onOpenPublisher(
                                        publisherId,
                                        uiState.publisher?.isSelf == true
                                    )
                                }
                            }
                        )
                    }

                    item { SectionHeader(title = "课程简介") }
                    item(key = "course-intro") {
                        CourseIntro(
                            text = detail.description,
                            expanded = introExpanded,
                            onExpand = { introExpanded = true },
                            onCollapse = { introExpanded = false }
                        )
                    }

                    // 最近点赞：用真实 likeCount（原来误用了后端并不返回的 studentCount）
                    item { LikeSummary(likeCount = detail.likeCount) }

                    item { CourseTabs(selected = uiState.tab, onSelect = viewModel::selectTab) }

                    when (uiState.tab) {
                        0 -> catalogSection(
                            chapters = detail.chapters,
                            highlightLessonId = highlightLessonId,
                            lockedAll = lockedAll,
                            onOpenPlayer = { lesson -> onOpenPlayer(courseId, lesson.lessonId) },
                            onLockedLesson = { purchasePrompt = true }
                        )
                        else -> ratingSection(
                            myScore = uiState.myScore,
                            myUserId = uiState.myUserId,
                            ratings = uiState.ratings,
                            ratingTotal = uiState.ratingTotal,
                            myRatingContent = uiState.myRatingContent,
                            onRate = viewModel::rate,
                            onDelete = viewModel::deleteMyRating
                        )
                    }
                    }
                }
            }
        }
    }

    // 解锁：免费课走后端 join，付费课走 order/create + order/mock-pay
    uiState.detail?.let { detail ->
        if (purchasePrompt && !detail.isJoined) {
            CoursePurchaseDialog(
                courseTitle = detail.title,
                price = coursePriceOf(detail),
                inCart = uiState.inCart,
                onDismiss = { purchasePrompt = false },
                onBuy = {
                    // 关掉弹窗，结果用 snackbar 反馈（成功 / 后端错误）
                    purchasePrompt = false
                    when {
                        coursePriceOf(detail) == null -> viewModel.purchase()
                        // 已在购物车：不重复加购，直接去结算
                        uiState.inCart -> onOpenCart()
                        else -> viewModel.addToCart(onOpenCart)
                    }
                }
            )
        }
        // 退出学习：仅免费/已加入课程开放；付费已购课后端会拒绝，前端不展示入口
        val freeCourse = isFreeCourse(detail.price, detail.isFree == 1)
        if (quitPrompt && detail.isJoined && freeCourse) {
            AlertDialog(
                onDismissRequest = { quitPrompt = false },
                title = { Text("退出课程") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("退出后将移出「我的课程/学习数据」，已看进度会保留，重新加入可继续。")
                        Text(
                            "确认退出《${detail.title}》？",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        quitPrompt = false
                        viewModel.quitCourse()
                    }) { Text("退出", color = PreviewPink) }
                },
                dismissButton = {
                    TextButton(onClick = { quitPrompt = false }) { Text("再想想") }
                }
            )
        }
    }
}

@Composable
private fun CourseHeader(
    detail: com.github.learningplatform.data.remote.dto.CourseDetailDto,
    locked: Boolean,
    isLiked: Boolean,
    isFavorited: Boolean,
    onToggleLike: () -> Unit = {},
    onToggleFavorite: () -> Unit = {}
) {
    var favLocal by remember { mutableStateOf(isFavorited) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .background(surfaceWashBrush())
            .padding(16.dp)
    ) {
        Text(
            text = detail.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        // 点赞 / 收藏 行：点赞数来自后端 likeCount，点击调 interaction/toggle
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    NavIcons.Favorite, contentDescription = "点赞",
                    tint = if (isLiked) Color(0xFFFF4D6A) else TextSecondary,
                    modifier = Modifier.size(18.dp).clickable { onToggleLike() }
                )
                Spacer(Modifier.width(4.dp))
                Text(formatCount(detail.likeCount), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    NavIcons.Bookmark, contentDescription = "收藏",
                    tint = if (favLocal) Primary else TextSecondary,
                    modifier = Modifier.size(18.dp).clickable {
                        favLocal = !favLocal
                        onToggleFavorite()
                    }
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (favLocal) "已收藏" else "收藏",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VideoTypeBadge(detail.videoType)
            val price = coursePriceOf(detail)
            // 已购/已加入的课不再显示价格或「免费」，避免让人误以为还要再买一次
            if (detail.isJoined) {
                Text(
                    text = "已加入",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextHint,
                    fontWeight = FontWeight.Medium
                )
            } else if (price == null) {
                Text(
                    text = "免费",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    fontWeight = FontWeight.SemiBold
                )
            } else if (!locked) {
                // 作者/管理员预览：后端 videoLocked=false，不再显示购买价
                Text(
                    text = "可学习",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    fontWeight = FontWeight.SemiBold
                )
            } else {
                Text(
                    text = "¥${formatCoursePrice(price)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = PreviewPink,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        MetaText(
            text = buildString {
                if (detail.ratingCount > 0) {
                    append(String.format(Locale.CHINA, "%.1f 分", detail.averageScore))
                } else {
                    append("暂无评分")
                }
                append(" · ").append(detail.ratingCount).append(" 人评价 · ")
                append(formatCount(detail.viewCount)).append(" 人观看过")
            }
        )
    }
}

/** 课程简介折叠后固定显示的行数 */
private const val IntroCollapsedLines = 3

/**
 * 课程简介：超过三行折叠为三行 + …，点「展开全部」（或直接点正文）看全文，展开后给「收起」。
 *
 * 是否超长不按字符数猜，而是看三行布局的真实测量结果 `hasVisualOverflow`：
 * 刚好三行、或末尾只差半个字的简介不会冒出一个没用的「展开全部」。
 */
@Composable
private fun CourseIntro(
    text: String,
    expanded: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit
) {
    val body = text.ifBlank { "暂无简介" }
    // 折叠态有没有被截断；换成另一门课的简介时重新判定
    var overflow by remember(body) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            maxLines = if (expanded) Int.MAX_VALUE else IntroCollapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                // 只在折叠态记录：展开后的溢出只是长文超出屏幕，不代表三行被截断，
                // 写回去会让「收起」之后再判定失真
                if (!expanded && overflow != result.hasVisualOverflow) {
                    overflow = result.hasVisualOverflow
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                // 折叠且确实被截断时整段可点，不用非得点中下面那行小字
                .then(
                    if (!expanded && overflow) Modifier.clickable { onExpand() } else Modifier
                )
        )
        if (expanded || overflow) {
            Row(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { if (expanded) onCollapse() else onExpand() }
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (expanded) "收起" else "展开全部",
                    style = MaterialTheme.typography.bodySmall,
                    color = Primary,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = if (expanded) "▴" else "▾",
                    fontSize = 10.sp,
                    color = Primary
                )
            }
        }
    }
}

@Composable
private fun CourseTabs(selected: Int, onSelect: (Int) -> Unit) {
    TabRow(
        selectedTabIndex = selected,
        containerColor = Color.Transparent,
        contentColor = Primary
    ) {
        listOf("目录", "评价").forEachIndexed { index, title ->
            Tab(
                selected = selected == index,
                onClick = { onSelect(index) },
                text = { Text(title) }
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.catalogSection(
    chapters: List<CourseChapterDto>,
    highlightLessonId: Long? = null,
    /** 后端 videoLocked=true：整门课锁定，所有课时都不可播 */
    lockedAll: Boolean = false,
    onOpenPlayer: (CourseLessonDto) -> Unit,
    onLockedLesson: () -> Unit
) {
    if (chapters.isEmpty()) {
        item { EmptyState(message = "暂无章节", modifier = Modifier.height(200.dp)) }
    } else {
        chapters.forEach { chapter ->
            item(key = "chapter-${chapter.chapterId}") {
                ChapterBlock(
                    chapter = chapter,
                    highlightLessonId = highlightLessonId,
                    lockedAll = lockedAll,
                    onOpenPlayer = onOpenPlayer,
                    onLockedLesson = onLockedLesson
                )
            }
        }
    }
}

@Composable
private fun ChapterBlock(
    chapter: CourseChapterDto,
    highlightLessonId: Long? = null,
    lockedAll: Boolean = false,
    onOpenPlayer: (CourseLessonDto) -> Unit,
    onLockedLesson: () -> Unit
) {
    var expanded by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(surfaceWashBrush())
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${chapter.lessons.size} 节",
                style = MaterialTheme.typography.bodySmall,
                color = TextHint
            )
        }

        if (expanded) {
            chapter.lessons.forEach { lesson ->
                LessonRow(
                    lesson = lesson,
                    locked = lockedAll,
                    highlighted = lesson.lessonId == highlightLessonId,
                    onOpenPlayer = onOpenPlayer,
                    onLockedLesson = onLockedLesson
                )
                HorizontalDivider(color = Divider, modifier = Modifier.padding(start = 16.dp))
            }
        }
    }
}

@Composable
private fun LessonRow(
    lesson: CourseLessonDto,
    locked: Boolean,
    highlighted: Boolean = false,
    onOpenPlayer: (CourseLessonDto) -> Unit,
    onLockedLesson: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (locked) onLockedLesson() else onOpenPlayer(lesson) }
            .background(if (highlighted) HighlightWash else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            if (locked) NavIcons.Lock else NavIcons.Play,
            contentDescription = if (locked) "需购买" else null,
            tint = if (locked) TextHint else Primary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = lesson.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (locked) TextSecondary else TextPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (lesson.isFinished == 1) {
                    Icon(NavIcons.Check, contentDescription = "已看完", tint = Primary, modifier = Modifier.size(16.dp))
                }
                if (locked) {
                    Spacer(Modifier.width(6.dp))
                    Icon(NavIcons.Lock, contentDescription = null, tint = TextHint, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = formatDuration(lesson.duration),
                style = MaterialTheme.typography.bodySmall,
                color = TextHint
            )
        }
    }
}

/**
 * 发布者：头像 + 名称 + 粉丝/课程数 + 简介 + 关注按钮。
 *
 * 数据全部来自后端（publicProfile + 课程数 total）；[publisher] 为空说明公开资料
 * 拉取失败，此时只显示课程自带的 authorName，不塞演示数据。
 */
@Composable
private fun PublisherSection(
    publisher: CoursePublisher?,
    fallbackName: String,
    submitting: Boolean,
    onFollow: () -> Unit,
    onOpen: () -> Unit
) {
    val name = publisher?.name?.ifBlank { fallbackName } ?: fallbackName.ifBlank { "未知发布者" }
    val following = publisher?.isFollowing == true
    val fansText = publisher?.let { formatCount(it.fansCount) + "粉丝" } ?: ""
    val courseCount = publisher?.courseCount ?: 0

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(surfaceWashBrush())
            // 整卡片可点：进发布者个人主页（关注按钮自己消费点击，不会误跳）
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "发布者",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "查看主页 ›",
                style = MaterialTheme.typography.bodySmall,
                color = TextHint
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(
                url = publisher?.avatarUrl.orEmpty(),
                name = name,
                size = 44.dp
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = listOf(fansText, "${courseCount}门课程")
                        .filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextHint
                )
            }
            // 自己的课程不显示关注按钮；关注态与粉丝数都以后端为准
            if (publisher != null && !publisher.isSelf) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (following) MaterialTheme.colorScheme.surfaceVariant else Primary,
                    border = if (following) BorderStroke(1.dp, Divider) else null,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = !submitting) { onFollow() }
                ) {
                    Text(
                        text = if (following) "已关注" else "+ 关注",
                        color = if (following) TextSecondary else Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
        val bio = publisher?.bio.orEmpty()
        if (bio.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = bio,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

/**
 * 解锁课程提示：价格取自后端，免费课不下单、直接加入。
 *
 * 确认后：免费课 `course/{id}/join`；付费课 `order/create` + `order/mock-pay`。
 */
@Composable
fun CoursePurchaseDialog(
    courseTitle: String,
    /** null = 免费课程 */
    price: Double?,
    /** 付费课是否已在购物车：已加购时只引导去结算，不重复加购 */
    inCart: Boolean = false,
    onDismiss: () -> Unit,
    onBuy: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = when {
                    price == null -> "加入免费课程"
                    inCart -> "已加入购物车"
                    else -> "加入购物车"
                },
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        },
        text = {
            Column {
                Text(
                    text = "《$courseTitle》",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        price == null -> "免费课程，加入后即可解锁全部视频。"
                        inCart -> "这门课已在购物车中，去购物车即可与其他课程一起结算。"
                        else -> "购买后解锁全部视频，可加入购物车与其他课程一起结算。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (price != null) {
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "一口价  ",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            text = "¥${formatCoursePrice(price)}",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = PreviewPink
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onBuy) {
                Text(
                    text = when {
                        price == null -> "免费加入"
                        inCart -> "去购物车结算"
                        else -> "加入购物车"
                    },
                    color = PreviewPink,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("再看看", color = TextHint)
            }
        }
    )
}

private val PreviewPink = Color(0xFFF05B78)

private fun androidx.compose.foundation.lazy.LazyListScope.ratingSection(
    myScore: Double,
    myUserId: Long,
    ratings: List<com.github.learningplatform.data.remote.dto.RatingDto>,
    ratingTotal: Int,
    myRatingContent: String,
    onRate: (Double, String) -> Unit,
    onDelete: () -> Unit
) {
    item {
        Column(modifier = Modifier.padding(16.dp)) {
            Spacer(Modifier.height(8.dp))
            // 评论文字输入（可选）：已有评价时回填，改星级不会丢原文
            var comment by remember(myRatingContent) { mutableStateOf(myRatingContent) }
            // 点星星只选中，点发布才提交
            var draftScore by remember(myScore, myRatingContent) { mutableStateOf(0) }
            val effectiveScore = if (draftScore > 0) draftScore else myScore.toInt()
            // 星级放在评价文字上方：点一下点亮，再点后面的星可改分
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "我的评价",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    (1..5).forEach { score ->
                        val lit = score <= effectiveScore
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable { draftScore = score },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (lit) "★" else "☆",
                                fontSize = 22.sp,
                                color = if (lit) Color(0xFFF5A623) else TextHint.copy(alpha = 0.5f)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (effectiveScore > 0) {
                        "已选 $effectiveScore 星，点星星可修改"
                    } else {
                        "点击星星评分"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextHint
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.OutlinedTextField(
                    value = comment,
                    onValueChange = { if (it.length <= 500) comment = it },
                    placeholder = { Text("写点评价（可选）") },
                    modifier = Modifier.weight(1f),
                    maxLines = 3
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onRate(effectiveScore.toDouble(), comment) },
                    enabled = effectiveScore > 0,
                    shape = RoundedCornerShape(8.dp)
                ) { Text("发布") }
            }
        }
    }
    // 评分列表（后端 /rating/list，含头像、总条数）
    if (ratings.isEmpty()) {
        item {
            Text(
                text = "还没有评价，来写第一条吧",
                style = MaterialTheme.typography.bodySmall,
                color = TextHint,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    } else {
        item {
            Text(
                text = "全部评价（${if (ratingTotal > 0) ratingTotal else ratings.size}）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
            )
        }
        items(ratings, key = { it.userId }) { r ->
            var confirmDelete by remember(r.userId) { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                NetImage(
                    url = r.userAvatar,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape),
                    radius = 19.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = r.userName.ifBlank { "匿名" },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (r.userId == myUserId) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "删除",
                                fontSize = 12.sp,
                                color = Color(0xFFE5483D),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { confirmDelete = true }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                    // 星级：点亮星标放在评价内容正上方
                    Spacer(Modifier.height(2.dp))
                    Row {
                        val litCount = r.score.toInt().coerceIn(0, 5)
                        (1..5).forEach { s ->
                            Text(
                                text = "★",
                                fontSize = 14.sp,
                                color = if (s <= litCount) Color(0xFFF5A623) else TextHint.copy(alpha = 0.4f)
                            )
                        }
                    }
                    if (r.comment.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(r.comment, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                    if (r.createTime.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(r.createTime, style = MaterialTheme.typography.bodySmall, color = TextHint)
                    }
                }
            }
            androidx.compose.material3.HorizontalDivider(color = Divider.copy(alpha = 0.3f))
            if (confirmDelete) {
                AlertDialog(
                    onDismissRequest = { confirmDelete = false },
                    title = { Text("删除评价") },
                    text = { Text("删除后这门课的星级和评价文字都会清空，确定删除？") },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmDelete = false
                            onDelete()
                        }) { Text("删除", color = Color(0xFFE5483D)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDelete = false }) { Text("取消") }
                    }
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.commentSection(
    comments: List<com.github.learningplatform.data.remote.dto.CommentDto>,
    myUserId: Long,
    onAdd: (String) -> Unit,
    onDelete: (Long) -> Unit
) {
    item {
        var text by remember { mutableStateOf("") }
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "评论（${comments.size}）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 500) text = it },
                    placeholder = { Text("说点什么...") },
                    modifier = Modifier.weight(1f),
                    maxLines = 2
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { onAdd(text); text = "" }, enabled = text.isNotBlank()) {
                    Text("发送")
                }
            }
        }
    }
    items(comments, key = { it.commentId }) { c ->
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(c.userName.ifBlank { "匿名" }, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                Spacer(Modifier.weight(1f))
                if (c.userId == myUserId) {
                    androidx.compose.material3.TextButton(onClick = { onDelete(c.commentId) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("删除", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Text(c.content, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(c.createTime, style = MaterialTheme.typography.bodySmall, color = TextHint)
        }
        androidx.compose.material3.HorizontalDivider(color = Divider.copy(alpha = 0.3f))
    }
}

@Composable
private fun CourseBottomBar(
    joined: Boolean,
    isFree: Boolean,
    /** 后端 videoLocked：true 时付费课必须购买/加购 */
    locked: Boolean,
    /** 已加入但课程没有任何课时时，不允许进入播放 */
    playable: Boolean,
    busy: Boolean,
    /** 加入购物车提交中 */
    cartBusy: Boolean,
    /** 付费课是否已在购物车：已加购时不再重复加购，按钮改为去结算 */
    inCart: Boolean,
    /** 未加入：免费课直接加入；付费课加入购物车并跳转结算 */
    onJoin: () -> Unit,
    /** 打开购物车（已加购时点按钮直达结算） */
    onOpenCart: () -> Unit,
    /** 已加入的免费课可以退出 */
    onQuit: () -> Unit,
    onPlay: () -> Unit
) {
    Surface(shadowElevation = 8.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when {
                joined -> {
                    if (isFree) {
                        OutlinedButton(
                            onClick = onQuit,
                            enabled = !busy,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("退出学习", color = TextSecondary)
                        }
                    }
                    Button(
                        onClick = onPlay,
                        enabled = playable,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(if (playable) "继续学习" else "暂无视频")
                    }
                }
                isFree -> {
                    Button(
                        onClick = onJoin,
                        enabled = !busy && !cartBusy,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = Primary)
                    ) {
                        Text(if (busy || cartBusy) "处理中..." else "免费加入学习")
                    }
                }
                !locked -> {
                    // 作者/管理员：后端 videoLocked=false，即使没走加入关系也可直接学习
                    Button(
                        onClick = onPlay,
                        enabled = playable,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(if (playable) "开始学习" else "暂无视频")
                    }
                }
                else -> {
                    // 已加购：按钮直接去购物车结算，避免重复加购后看不出任何变化
                    if (inCart) {
                        Button(
                            onClick = onOpenCart,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = PreviewPink)
                        ) {
                            Text("已加入购物车 · 去结算")
                        }
                    } else {
                        Button(
                            onClick = onJoin,
                            enabled = !busy && !cartBusy,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = PreviewPink)
                        ) {
                            Text(if (busy || cartBusy) "处理中..." else "加入购物车")
                        }
                    }
                }
            }
        }
    }
}

/** 秒 -> mm:ss（超过 1 小时显示 h:mm:ss） */
fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return "00:00"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.CHINA, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.CHINA, "%02d:%02d", m, s)
}


/**
 * 点赞汇总。
 *
 * 后端只返回 likeCount，没有「最近点赞用户」列表；之前的五个头像
 * （张/李/王/赵/陈）是本地写死的假数据，现已移除，只展示真实计数。
 */
@Composable
private fun LikeSummary(likeCount: Int) {
    if (likeCount <= 0) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            NavIcons.Favorite,
            contentDescription = null,
            tint = Primary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "已有 ${formatCount(likeCount)} 人点赞",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}
