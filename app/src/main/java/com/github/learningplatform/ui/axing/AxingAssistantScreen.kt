package com.github.learningplatform.ui.axing

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.github.learningplatform.ui.course.formatDuration
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Divider
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.PrimaryContainer
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

private val AxingPptBlue = Color(0xFF3B7BF6)
private val AxingPptBlueDark = Color(0xFF2E5FD0)
private val AxingInputBorder = Color(0xFFB9D2FB)

/**
 * 阿星 AI 学习助手（全屏）。
 *
 * 入口：首页右下角浮动头像、课程详情「问阿星」卡、播放页顶栏。
 * 回答全部来自 `/api/v1/agent`，学习数据来自学习记录接口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AxingAssistantScreen(
    courseId: Long,
    courseTitle: String,
    videoId: Long = 0,
    onClose: () -> Unit,
    viewModel: AxingViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // 社区模式：从历史里打开的 community 会话，只围绕帖子问答，不出现课程能力
    val communityMode = state.sessionScene == "community"
    val communitySubtitle = state.communityPostTitle
        .takeIf { it.isNotBlank() }
        ?.let { "社区问答 · 关于《$it》" }
        ?: "社区问答 · 仅限当前帖子"
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(courseId, courseTitle, videoId) {
        viewModel.initCourse(courseId, courseTitle, videoId)
    }

    // 课程选择是从输入栏胶囊弹出的：先收起键盘，避免弹层被遮住
    LaunchedEffect(state.showCoursePicker) {
        if (state.showCoursePicker) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    // 一次性提示（记忆保存 / 会话重命名等）
    LaunchedEffect(state.notice) {
        state.notice?.let { message ->
            toast(context, message)
            viewModel.consumeNotice()
        }
    }

    // 与后端 MAX_CHAT_IMAGES 一致：一次最多 3 张，多选走系统照片选择器
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(3)
    ) { uris ->
        uris.forEach { uri -> viewModel.attachImage(uri.toString()) }
    }

    // 新消息 / 思考态出现时滚到底部；流式每约 120 字跟一次，向上翻历史时 lastMessage 不变
    val lastMessage = state.messages.lastOrNull()
    val streamedBlocks = state.streamingText.length / 120
    LaunchedEffect(lastMessage, state.isThinking, streamedBlocks) {
        val last = state.messages.size + if (state.isThinking) 1 else 0 - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }

    BackHandler(enabled = state.showDrawer) { viewModel.closeDrawer() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AxingTopBar(
                subtitle = if (communityMode) communitySubtitle else "学习不迷路，阿星来帮助",
                onOpenDrawer = viewModel::openDrawer,
                onClose = onClose
            )

            if (state.messages.isEmpty() && !state.isThinking) {
                if (communityMode) {
                    CommunityEmptyState(
                        modifier = Modifier.weight(1f),
                        postTitle = state.communityPostTitle
                    )
                } else {
                    AxingEmptyState(
                        modifier = Modifier.weight(1f),
                        onSuggestion = viewModel::useSuggestion
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (state.hasEarlier || state.loadingEarlier) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !state.loadingEarlier) {
                                        viewModel.loadEarlier()
                                    }
                                    .padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (state.loadingEarlier) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("正在加载更早的消息…", fontSize = 12.sp, color = TextHint)
                                } else {
                                    Text("加载更早的消息", fontSize = 12.sp, color = Primary)
                                }
                            }
                        }
                    }
                    itemsIndexed(state.messages) { index, message ->
                        when (message) {
                            is AxingMessage.User -> UserBubble(message)
                            is AxingMessage.Assistant -> {
                                AnswerSection(
                                    answer = message.answer,
                                    candidateStates = state.candidateStates,
                                    onOpenCoursePicker = viewModel::openCoursePicker,
                                    onRegenerate = viewModel::regenerate,
                                    onMakePpt = viewModel::makePpt,
                                    onOpenDeck = viewModel::openDeck,
                                    onSaveMemory = { option ->
                                        viewModel.saveMemoryCandidate(option.candidateId, option.content)
                                    },
                                    onIgnoreMemory = viewModel::ignoreMemoryCandidate
                                )
                            }
                            is AxingMessage.Error -> ErrorCard(
                                text = message.text,
                                onRetry = viewModel::regenerate
                            )
                        }
                    }
                    if (state.isThinking) {
                        item {
                            ThinkingBubble(
                                label = state.thinkingLabel,
                                streamingText = state.streamingText,
                                steps = state.liveSteps,
                                note = state.liveNote,
                                cancellable = state.activeTaskId > 0,
                                cancelling = state.cancelling,
                                onCancel = viewModel::cancelRunningTask
                            )
                        }
                    }
                }
            }

            AxingInputBar(
                input = state.input,
                capability = state.capability,
                course = state.course,
                hasVideo = state.videoId > 0,
                videoTitle = state.videoTitle,
                images = state.images,
                pptPages = state.pptPages,
                communityMode = communityMode,
                postTitle = state.communityPostTitle,
                onInputChange = viewModel::setInput,
                onSelectCapability = viewModel::selectCapability,
                onClearCapability = viewModel::clearCapability,
                onPickImage = {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRemoveImage = viewModel::removeImage,
                onPptPages = viewModel::setPptPages,
                onSend = viewModel::send
            )
        }

        if (state.showCoursePicker && !communityMode) {
            AxingCoursePicker(
                mode = state.coursePickerMode,
                selected = state.course,
                courses = state.courses,
                total = state.coursesTotal,
                loading = state.coursesLoading,
                error = state.coursesError,
                videoCourse = state.videoPickerCourse,
                videos = state.videos,
                videosLoading = state.videosLoading,
                videosError = state.videosError,
                videosLocked = state.videosLocked,
                selectedVideoId = state.videoId,
                onRetry = viewModel::retryCourses,
                onLoadMore = viewModel::loadMoreCourses,
                onSelect = viewModel::selectCourse,
                onOpenVideos = viewModel::openCourseVideos,
                onRetryVideos = viewModel::retryVideos,
                onSelectVideo = viewModel::selectVideo,
                onBack = viewModel::backToCoursePicker,
                onDismiss = viewModel::closeCoursePicker
            )
        }

        AxingHistoryDrawer(
            visible = state.showDrawer,
            activeSessionId = state.sessionId,
            items = state.sessions,
            loading = state.sessionsLoading,
            error = state.sessionsError,
            onRetry = viewModel::retrySessions,
            onDismiss = viewModel::closeDrawer,
            onNewChat = viewModel::newChat,
            onOpenHistory = viewModel::openHistory,
            onSessionMenu = viewModel::openSessionMenu,
            onOpenMemory = viewModel::openMemories,
            streamingReply = state.streamingReply,
            onToggleStreaming = viewModel::toggleStreamingReply,
            showNewChat = !communityMode,
            showStreaming = !communityMode,
            hasMoreSessions = state.sessions.size < state.sessionTotal,
            onLoadMoreSessions = viewModel::loadMoreSessions
        )

        AxingMemorySheet(
            state = state.memory,
            onDismiss = viewModel::closeMemories,
            onRetry = viewModel::retryMemories,
            onDraftChange = viewModel::setMemoryDraft,
            onSave = viewModel::saveMemoryDraft,
            onEdit = viewModel::editMemory,
            onCancelEdit = viewModel::cancelMemoryEdit,
            onDelete = viewModel::deleteMemory
        )

        state.sessionMenu?.let { item ->
            AxingSessionMenuDialog(
                item = item,
                onRename = { viewModel.startRename(item) },
                onDelete = { viewModel.startDelete(item) },
                onDismiss = viewModel::closeSessionMenu
            )
        }

        state.renameTarget?.let { item ->
            AxingRenameDialog(
                item = item,
                draft = state.renameDraft,
                onDraftChange = viewModel::setRenameDraft,
                onConfirm = viewModel::confirmRename,
                onDismiss = viewModel::cancelRename
            )
        }

        state.deleteTarget?.let { item ->
            AxingDeleteDialog(
                item = item,
                onConfirm = viewModel::confirmDelete,
                onDismiss = viewModel::cancelDelete
            )
        }
    }

    state.fullscreenDeck?.let { deck ->
        AxingDeckFullscreen(deck = deck, onClose = viewModel::closeDeck)
    }
}

// ---------------------------------------------------------------------------
// 顶栏
// ---------------------------------------------------------------------------

@Composable
private fun AxingTopBar(
    subtitle: String,
    onOpenDrawer: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleIconButton(icon = NavIcons.Menu, description = "历史对话", onClick = onOpenDrawer)
        Spacer(Modifier.width(10.dp))
        AxingAvatar(size = 44.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "阿星",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = TextHint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        CircleIconButton(icon = NavIcons.Close, description = "关闭", onClick = onClose)
    }
}

@Composable
fun AxingAvatar(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 48.dp) {
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        AsyncImage(
            model = AxingAvatarRes,
            contentDescription = "阿星",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(1.5.dp, Color.White.copy(alpha = 0.9f), CircleShape)
        )
    }
}

@Composable
private fun CircleIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = TextSecondary, modifier = Modifier.size(20.dp))
    }
}

// ---------------------------------------------------------------------------
// 空状态
// ---------------------------------------------------------------------------

@Composable
private fun AxingEmptyState(
    modifier: Modifier = Modifier,
    onSuggestion: (AxingSuggestion) -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(18.dp))
        Text(
            text = "试试这样问",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(14.dp))
        AxingSuggestions.forEach { suggestion ->
            SuggestionCard(suggestion = suggestion, onClick = { onSuggestion(suggestion) })
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "点一下会填进输入框，阿星会自动判断用哪种能力。",
            fontSize = 11.sp,
            color = TextHint
        )
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * 社区模式的空态：社区问答只能从帖子进入，所以这里不展示课程建议，
 * 也不提供「新对话」按钮，只说明当前帖子的边界。
 */
@Composable
private fun CommunityEmptyState(
    modifier: Modifier = Modifier,
    postTitle: String
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text(
            text = "社区问答",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = if (postTitle.isNotBlank()) {
                "这个会话只能围绕《$postTitle》提问。"
            } else {
                "这个会话只能围绕打开阿星的那篇帖子提问。"
            },
            fontSize = 14.sp,
            lineHeight = 22.sp,
            color = TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "课程摘要、视频总结、生成 PPT 这些课程能力不会出现在社区问答里；" +
                "需要问课程，请从课程详情或首页进入阿星。",
            fontSize = 12.sp,
            lineHeight = 19.sp,
            color = TextHint
        )
    }
}

@Composable
private fun SuggestionCard(suggestion: AxingSuggestion, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(suggestion.tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    suggestion.icon,
                    contentDescription = null,
                    tint = suggestion.tint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = suggestion.text,
                fontSize = 13.sp,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Icon(
                AxingIcons.PlusCircle,
                contentDescription = null,
                tint = TextHint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 对话气泡与回答
// ---------------------------------------------------------------------------

@Composable
private fun UserBubble(message: AxingMessage.User) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Primary,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (message.images.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        message.images.take(3).forEach { uri ->
                            AsyncImage(
                                model = uri,
                                contentDescription = "上传的图片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 88.dp, height = 88.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                    }
                    if (message.text.isNotBlank()) Spacer(Modifier.height(8.dp))
                }
                if (message.text.isNotBlank()) {
                    Text(
                        text = message.text,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun AnswerSection(
    answer: AxingAnswer,
    candidateStates: Map<String, String>,
    onOpenCoursePicker: () -> Unit,
    onRegenerate: () -> Unit,
    onMakePpt: () -> Unit,
    onOpenDeck: (AxingDeck) -> Unit,
    onSaveMemory: (AxingMemoryOption) -> Unit,
    onIgnoreMemory: (String) -> Unit
) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        AnswerMeta(answer = answer, onOpenCoursePicker = onOpenCoursePicker)
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                answer.heading?.let { heading ->
                    Text(
                        text = heading,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(10.dp))
                }
                answer.blocks.forEachIndexed { index, block ->
                    if (index > 0) Spacer(Modifier.height(10.dp))
                    when (block) {
                        is AxingBlock.Paragraph -> AxingMarkdownText(text = block.text)
                        is AxingBlock.Bullets -> BulletList(block.items)
                        is AxingBlock.Sources -> SourceList(block.items)
                        is AxingBlock.Quotes -> QuoteList(block.items)
                        is AxingBlock.Deck -> AxingDeckCard(
                            deck = block.deck,
                            onOpenDeck = { onOpenDeck(block.deck) },
                            onExport = { shareDeck(context, block.deck) }
                        )
                        is AxingBlock.Steps -> AxingStepsCard(
                            steps = block.items,
                            note = block.note
                        )
                        is AxingBlock.Table -> AxingTableCard(block.table)
                        is AxingBlock.SubtitleCard -> AxingSubtitleCard(block.subtitle)
                        is AxingBlock.TaskCard -> AxingTaskCard(block.info)
                        is AxingBlock.MemoryOptions -> AxingMemoryOptions(
                            items = block.items,
                            states = candidateStates,
                            onSave = onSaveMemory,
                            onIgnore = onIgnoreMemory
                        )
                    }
                }
                answer.caption?.let { caption ->
                    Spacer(Modifier.height(12.dp))
                    Text(text = caption, fontSize = 12.sp, color = TextHint)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnswerActionChip(label = "重新生成", icon = NavIcons.Refresh, onClick = onRegenerate)
            // act 已通过 generate_ppt 出了卡片时，不再重复露出「做成 PPT」
            val hasDeck = answer.blocks.any { block -> block is AxingBlock.Deck }
            if (answer.capability != AxingCapability.PPT &&
                answer.capability != AxingCapability.COMMUNITY &&
                !hasDeck
            ) {
                AnswerActionChip(label = "做成 PPT", icon = AxingIcons.Slideshow, onClick = onMakePpt)
            }
        }
    }
}

@Composable
private fun AnswerMeta(answer: AxingAnswer, onOpenCoursePicker: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "按「${answer.capability.label}」回答",
            fontSize = 13.sp,
            color = TextHint
        )
        answer.course?.let { course ->
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = PrimaryContainer,
                modifier = Modifier.clickable(onClick = onOpenCoursePicker)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = course.title,
                        fontSize = 13.sp,
                        color = Primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 190.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        AxingIcons.ChevronDown,
                        contentDescription = "切换课程",
                        tint = Primary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BulletList(items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            Row {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Primary)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = item,
                    fontSize = 15.sp,
                    lineHeight = 24.sp,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
private fun SourceList(items: List<AxingSource>) {
    Column {
        Text(text = "来源", fontSize = 12.sp, color = TextHint)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { source ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        AxingIcons.Doc,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "${source.chapter} · ${source.title}",
                        fontSize = 13.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    source.time?.let { time ->
                        Spacer(Modifier.width(8.dp))
                        Text(text = time, fontSize = 12.sp, color = TextHint)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteList(items: List<AxingQuote>) {
    Column {
        Text(text = "引用帖子", fontSize = 12.sp, color = TextHint)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEach { quote ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Icon(
                        AxingIcons.PostAsk,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = quote.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(text = quote.excerpt, fontSize = 13.sp, lineHeight = 19.sp, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerActionChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = label, fontSize = 13.sp, color = TextPrimary)
        }
    }
}

@Composable
private fun ThinkingBubble(
    label: String,
    streamingText: String = "",
    steps: List<AxingStepUi> = emptyList(),
    note: String? = null,
    cancellable: Boolean = false,
    cancelling: Boolean = false,
    onCancel: () -> Unit = {}
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = label,
                    fontSize = 13.sp,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f)
                )
                if (cancellable) {
                    TextButton(onClick = onCancel, enabled = !cancelling) {
                        Text(
                            text = if (cancelling) "停止中…" else "停止",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            if (streamingText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = streamingText,
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    color = TextPrimary
                )
            }
            if (steps.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                AxingStepsCard(steps = steps, note = note, compact = true)
            } else if (!note.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(text = note, fontSize = 12.sp, color = TextHint)
            }
        }
    }
}

@Composable
private fun ErrorCard(text: String, onRetry: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = text,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AnswerActionChip(label = "重试", icon = NavIcons.Refresh, onClick = onRetry)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// PPT 卡片 + 全屏演示
// ---------------------------------------------------------------------------

@Composable
private fun AxingDeckCard(deck: AxingDeck, onOpenDeck: () -> Unit, onExport: () -> Unit) {
    Column {
        Text(
            text = deck.title,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AxingIcons.Slideshow, contentDescription = null, tint = Primary, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text("已生成 ${deck.slides.size} 页幻灯片", fontSize = 13.sp, color = TextSecondary)
            Spacer(Modifier.weight(1f))
            Text("1 / ${deck.slides.size}", fontSize = 13.sp, color = TextHint)
        }
        Spacer(Modifier.height(10.dp))
        AxingSlideSurface(
            slide = deck.slides.first(),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clickable(onClick = onOpenDeck)
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(deck.slides.size) { index ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .height(4.dp)
                        .width(if (index == 0) 18.dp else 6.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (index == 0) Primary else MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Primary,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clickable(onClick = onOpenDeck)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(NavIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("全屏演示", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Primary.copy(alpha = 0.12f),
                modifier = Modifier
                    .width(112.dp)
                    .height(46.dp)
                    .clickable(onClick = onExport)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(AxingIcons.Export, contentDescription = null, tint = Primary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("导出", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Primary)
                }
            }
        }
    }
}

@Composable
private fun AxingSlideSurface(slide: AxingSlide, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(AxingPptBlue, AxingPptBlueDark)))
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 44.dp, y = (-46).dp)
                .size(170.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 52.dp, y = 54.dp)
                .size(130.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f))
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    AxingIcons.Sparkle,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(slide.eyebrow, fontSize = 12.sp, color = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = slide.title,
                fontSize = if (slide.bullets.isEmpty()) 25.sp else 21.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (slide.bullets.isNotEmpty()) {
                Spacer(Modifier.height(7.dp))
                slide.bullets.take(4).forEach { bullet ->
                    Row(
                        modifier = Modifier.padding(vertical = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(3.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.85f))
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = bullet,
                            fontSize = 10.sp,
                            color = Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else if (slide.subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = slide.subtitle,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.weight(0.6f))
            Text(slide.footer, fontSize = 11.sp, color = Color.White.copy(alpha = 0.65f))
        }
    }
}

@Composable
private fun AxingDeckFullscreen(deck: AxingDeck, onClose: () -> Unit) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val pagerState = rememberPagerState(pageCount = { deck.slides.size })
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0D12))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = deck.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${pagerState.currentPage + 1} / ${deck.slides.size}",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
                DarkCircleButton(AxingIcons.Export) { shareDeck(context, deck) }
                Spacer(Modifier.width(10.dp))
                DarkCircleButton(NavIcons.Close, onClose)
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // 内边距放在 Pager 自身而非 contentPadding：用 contentPadding 时会
                    // 在右侧留白里透出下一张幻灯片的边缘，和设计稿的整页切换不一致
                    .padding(horizontal = 20.dp)
            ) { page ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AxingSlideSurface(
                        slide = deck.slides[page],
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(deck.slides.size) { index ->
                    val active = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(5.dp)
                            .width(if (active) 20.dp else 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (active) Color.White else Color.White.copy(alpha = 0.35f))
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkCircleButton(icon: ImageVector, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(19.dp))
    }
}

private fun shareDeck(context: Context, deck: AxingDeck) {
    // 后端已经生成 pptx：直接打开下载地址，比分享文字更贴近「导出」
    if (deck.fileUrl.isNotBlank()) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(deck.fileUrl)))
        }.onFailure { toast(context, "无法打开下载链接") }
        return
    }
    val text = buildString {
        appendLine(deck.title)
        deck.slides.forEachIndexed { index, slide ->
            appendLine()
            appendLine("${index + 1}. ${slide.title}")
            slide.bullets.forEach { appendLine("· $it") }
        }
    }
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "导出课程汇报"))
    }
}

// ---------------------------------------------------------------------------
// 输入栏
// ---------------------------------------------------------------------------

@Composable
private fun AxingInputBar(
    input: String,
    capability: AxingCapability?,
    course: AxingCourse?,
    hasVideo: Boolean,
    videoTitle: String,
    images: List<String>,
    pptPages: Int,
    /** 社区模式：只允许文字、只问当前帖子，隐藏课程胶囊 / 图片 / 选课 */
    communityMode: Boolean = false,
    postTitle: String = "",
    onInputChange: (String) -> Unit,
    onSelectCapability: (AxingCapability) -> Unit,
    onClearCapability: () -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: (String) -> Unit,
    onPptPages: (Int) -> Unit,
    onSend: () -> Unit
) {
    // 没点胶囊时按输入内容推断能力，和 send() 用同一套规则，
    // 这样锁定课程下输入「总结…」时也能提前提示并禁用发送。
    val effectiveCapability = if (communityMode) {
        null
    } else {
        capability ?: input.takeIf { it.isNotBlank() }?.let { inferCapability(it) }
    }
    val videoBlocked = !communityMode && effectiveCapability?.needsVideo == true && !hasVideo
    val courseBlocked = !communityMode && effectiveCapability?.needsCourse == true &&
        (course == null || course.locked)
    val blocked = videoBlocked || courseBlocked
    val placeholder = when {
        communityMode -> postTitle.takeIf { it.isNotBlank() }
            ?.let { "就《$it》提问…" }
            ?: "就这篇帖子提问…"
        videoBlocked -> "请选择要总结的视频…"
        // 锁定 / 未选课程时直接说明原因，避免用户以为还能问
        courseBlocked && course != null -> "《${course.title}》还未购买，购买后才能提问"
        courseBlocked -> "请先选择课程…"
        effectiveCapability?.needsVideo == true && hasVideo ->
            videoTitle.takeIf { it.isNotBlank() }
                ?.let { "总结《$it》…" }
                ?: "已选择视频，可直接总结…"
        // 课程类能力：输入框直接提示当前课程，和胶囊选中态对应
        course != null && (capability == null || capability.needsCourse) ->
            "就《${course.title}》提问…"
        capability != null -> "可以补充要求，也可以直接发送"
        else -> "问课程、查数据、做 PPT..."
    }
    // 课程问答 / 摘要必须先输入问题；视频总结、生成 PPT 等可以只选能力直接发。
    // 课程被锁 / 没选课程 / 视频总结没选视频时，发送统一置灰。
    val canSend = if (communityMode) {
        input.isNotBlank()
    } else {
        !blocked && (
            input.isNotBlank() || images.isNotEmpty() ||
                (capability != null && !capability.needsQuestion)
            )
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        width = 1.dp,
                        color = if (canSend) AxingInputBorder else Divider,
                        shape = RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // 选到「PPT」能力时才出现页数选择，避免平时占地方
                if (!communityMode && capability == AxingCapability.PPT) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) {
                        Text("PPT 页数", fontSize = 11.sp, color = TextHint)
                        Spacer(Modifier.width(8.dp))
                        listOf(6, 10, 15).forEach { pages ->
                            PptPageChip(
                                pages = pages,
                                selected = pptPages == pages,
                                onClick = { onPptPages(pages) }
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }
                if (!communityMode && images.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        images.forEach { uri ->
                            Box {
                                AsyncImage(
                                    model = uri,
                                    contentDescription = "待发送图片",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-6).dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF3A3A44))
                                        .clickable { onRemoveImage(uri) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        NavIcons.Close,
                                        contentDescription = "移除图片",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                BasicTextField(
                    value = input,
                    onValueChange = onInputChange,
                    textStyle = TextStyle(fontSize = 13.sp, color = TextPrimary, lineHeight = 19.sp),
                    cursorBrush = SolidColor(Primary),
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    decorationBox = { inner ->
                        Box {
                            if (input.isBlank()) {
                                Text(
                                    text = placeholder,
                                    fontSize = 13.sp,
                                    color = TextHint,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            inner()
                        }
                    }
                )

                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (communityMode) {
                        // 社区模式不提供图片入口和课程胶囊，只留输入 + 发送
                        Spacer(Modifier.weight(1f))
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable(onClick = onPickImage),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                NavIcons.Add,
                                contentDescription = "添加图片",
                                tint = Primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        LazyRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(AxingInputCapabilities) { cap ->
                                CapabilityChip(
                                    capability = cap,
                                    selected = capability == cap,
                                    onClick = { onSelectCapability(cap) },
                                    onClear = onClearCapability
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (canSend) Primary else MaterialTheme.colorScheme.outlineVariant)
                            .clickable(enabled = canSend, onClick = onSend),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            AxingIcons.Send,
                            contentDescription = "发送",
                            tint = if (canSend) Color.White else Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PptPageChip(pages: Int, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) Primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (selected) Primary else Divider),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = "$pages 页",
            fontSize = 11.sp,
            color = if (selected) Color.White else TextSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun CapabilityChip(
    capability: AxingCapability,
    selected: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit
) {
    val (icon, tint) = capabilityIcon(capability)
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) Primary else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) Primary else Divider
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(
                start = 10.dp,
                end = if (selected) 6.dp else 12.dp,
                top = 7.dp,
                bottom = 7.dp
            ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) Color.White else tint,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = capability.label,
                fontSize = 12.sp,
                color = if (selected) Color.White else TextSecondary
            )
            if (selected) {
                Spacer(Modifier.width(2.dp))
                Icon(
                    AxingIcons.ChevronDown,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onClear
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        NavIcons.Close,
                        contentDescription = "取消能力",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 课程选择弹层
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AxingCoursePicker(
    mode: AxingPickerMode,
    selected: AxingCourse?,
    courses: List<AxingCourse>,
    total: Int,
    loading: Boolean,
    error: String?,
    videoCourse: AxingCourse?,
    videos: List<AxingVideo>,
    videosLoading: Boolean,
    videosError: String?,
    videosLocked: Boolean,
    selectedVideoId: Long,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onSelect: (AxingCourse) -> Unit,
    onOpenVideos: (AxingCourse) -> Unit,
    onRetryVideos: () -> Unit,
    onSelectVideo: (AxingVideo) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        if (videoCourse != null) {
            VideoPickerContent(
                course = videoCourse,
                videos = videos,
                loading = videosLoading,
                error = videosError,
                locked = videosLocked,
                selectedVideoId = selectedVideoId,
                onRetry = onRetryVideos,
                onSelect = onSelectVideo,
                onBack = onBack,
                onDismiss = onDismiss
            )
        } else {
            CoursePickerContent(
                mode = mode,
                selected = selected,
                courses = courses,
                total = total,
                loading = loading,
                error = error,
                onRetry = onRetry,
                onLoadMore = onLoadMore,
                onSelect = onSelect,
                onOpenVideos = onOpenVideos,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun CoursePickerContent(
    mode: AxingPickerMode,
    selected: AxingCourse?,
    courses: List<AxingCourse>,
    total: Int,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onSelect: (AxingCourse) -> Unit,
    onOpenVideos: (AxingCourse) -> Unit,
    onDismiss: () -> Unit
) {
    val videoMode = mode == AxingPickerMode.VIDEO
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
            .padding(bottom = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "选一门课程",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (videoMode) {
                        "选择课程后查看视频列表"
                    } else {
                        selected?.let { "已默认《${it.title}》，也可以换一门课" }
                            ?: "选好后阿星会按这门课回答"
                    },
                    fontSize = 14.sp,
                    color = TextHint
                )
            }
            CircleIconButton(NavIcons.Close, "关闭", onDismiss)
        }
        Spacer(Modifier.height(18.dp))
        when {
            loading && courses.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("正在加载课程…", fontSize = 14.sp, color = TextSecondary)
            }
            error != null && courses.isEmpty() -> Column {
                Text(text = error, fontSize = 14.sp, color = TextSecondary)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onRetry) { Text("重试") }
            }
            courses.isEmpty() && selected == null -> Text(
                text = "暂无可选课程",
                fontSize = 14.sp,
                color = TextHint
            )
            else -> LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                val openRow: (AxingCourse) -> Unit = { course ->
                    if (videoMode) onOpenVideos(course) else onSelect(course)
                }
                // 进入时带过来的课不在当前页里时，先钉在最上面
                val pinned = selected?.takeIf { current -> courses.none { it.id == current.id } }
                if (pinned != null) {
                    item(key = "current-course") {
                        CoursePickerRow(
                            course = pinned,
                            selected = !videoMode,
                            showArrow = videoMode,
                            onClick = { openRow(pinned) }
                        )
                    }
                    item(key = "current-divider") {
                        HorizontalDivider(
                            color = Divider,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
                items(courses, key = { it.id }) { course ->
                    CoursePickerRow(
                        course = course,
                        selected = !videoMode && course.id == selected?.id,
                        showArrow = videoMode,
                        onClick = { openRow(course) }
                    )
                }
                if (courses.size < total) {
                    item(key = "load-more") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !loading, onClick = onLoadMore)
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (loading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("正在加载…", fontSize = 13.sp, color = TextHint)
                            } else {
                                Text(
                                    text = "加载更多（${courses.size}/$total）",
                                    fontSize = 13.sp,
                                    color = Primary
                                )
                            }
                        }
                    }
                }
                if (error != null) {
                    item(key = "load-error") {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(text = error, fontSize = 13.sp, color = TextSecondary)
                            TextButton(onClick = onRetry) { Text("重试") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoPickerContent(
    course: AxingCourse,
    videos: List<AxingVideo>,
    loading: Boolean,
    error: String?,
    locked: Boolean,
    selectedVideoId: Long,
    onRetry: () -> Unit,
    onSelect: (AxingVideo) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp)
            .padding(bottom = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            CircleIconButton(NavIcons.ArrowBack, "返回课程列表", onBack)
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = course.title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text("选择一节视频做总结", fontSize = 13.sp, color = TextHint)
            }
            CircleIconButton(NavIcons.Close, "关闭", onDismiss)
        }
        Spacer(Modifier.height(18.dp))
        when {
            loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("正在加载视频…", fontSize = 14.sp, color = TextSecondary)
            }
            locked -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    NavIcons.Lock,
                    contentDescription = "未购买",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "该课程还未购买，购买后才能查看视频列表",
                    fontSize = 14.sp,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
            error != null && videos.isEmpty() -> Column {
                Text(text = error, fontSize = 14.sp, color = TextSecondary)
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onRetry) { Text("重试") }
            }
            videos.isEmpty() -> Text(
                text = "该课程暂无视频",
                fontSize = 14.sp,
                color = TextHint
            )
            else -> LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                items(videos, key = { it.id }) { video ->
                    VideoPickerRow(
                        video = video,
                        selected = video.id == selectedVideoId,
                        onClick = { onSelect(video) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CoursePickerRow(
    course: AxingCourse,
    selected: Boolean,
    showArrow: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected && !showArrow) PrimaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = course.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected && !showArrow) Primary else TextPrimary
            )
            if (course.subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(text = course.subtitle, fontSize = 13.sp, color = TextHint)
            }
        }
        if (showArrow) {
            // 视频总结：课程右边是右箭头，点进去看该课程的视频列表
            if (course.locked) {
                Icon(
                    NavIcons.Lock,
                    contentDescription = "未购买",
                    tint = TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Icon(
                AxingIcons.ChevronRight,
                contentDescription = "查看视频列表",
                tint = TextHint,
                modifier = Modifier.size(18.dp)
            )
        } else {
            if (selected) {
                Icon(
                    NavIcons.Check,
                    contentDescription = "当前课程",
                    tint = Primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(text = "当前", fontSize = 12.sp, color = Primary)
            }
            // 付费未购买（且不是作者/管理员）：右侧加锁标
            if (course.locked) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    NavIcons.Lock,
                    contentDescription = "未购买",
                    tint = TextSecondary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun VideoPickerRow(
    video: AxingVideo,
    selected: Boolean,
    onClick: () -> Unit
) {
    val meta = buildList {
        if (video.chapter.isNotBlank()) add(video.chapter)
        if (video.duration > 0) add(formatDuration(video.duration))
    }.joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) PrimaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Primary else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = meta,
                    fontSize = 13.sp,
                    color = TextHint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Icon(
                NavIcons.Check,
                contentDescription = "已选择",
                tint = Primary,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Icon(
                NavIcons.Play,
                contentDescription = null,
                tint = TextHint,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 历史对话抽屉
// ---------------------------------------------------------------------------

@Composable
private fun AxingHistoryDrawer(
    visible: Boolean,
    activeSessionId: Long,
    items: List<AxingHistoryItem>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onOpenHistory: (AxingHistoryItem) -> Unit,
    onSessionMenu: (AxingHistoryItem) -> Unit,
    onOpenMemory: () -> Unit,
    streamingReply: Boolean,
    onToggleStreaming: () -> Unit,
    /** 社区模式没有课程「新对话」和流式开关：入口只能是帖子 */
    showNewChat: Boolean = true,
    showStreaming: Boolean = true,
    hasMoreSessions: Boolean,
    onLoadMoreSessions: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally { -it },
            exit = slideOutHorizontally { -it },
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 20.dp)
                ) {
                    Spacer(Modifier.height(18.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AxingAvatar(size = 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "阿星",
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        CircleIconButton(NavIcons.Close, "关闭抽屉", onDismiss)
                    }
                    Spacer(Modifier.height(18.dp))
                    if (showNewChat) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(PrimaryContainer)
                                .clickable(onClick = onNewChat),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Spacer(Modifier.width(14.dp))
                            Icon(
                                AxingIcons.NewChat,
                                contentDescription = null,
                                tint = Primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "新对话",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Primary
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(text = "历史对话", fontSize = 12.sp, color = TextHint)
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                    ) {
                        when {
                            loading && items.isEmpty() -> Row(
                                modifier = Modifier.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("正在加载历史…", fontSize = 13.sp, color = TextSecondary)
                            }
                            error != null && items.isEmpty() -> Column(
                                modifier = Modifier.padding(vertical = 8.dp)
                            ) {
                                Text(text = error, fontSize = 13.sp, color = TextSecondary)
                                TextButton(onClick = onRetry) { Text("重试") }
                            }
                            items.isEmpty() -> Text(
                                text = "还没有历史对话",
                                fontSize = 13.sp,
                                color = TextHint,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                            else -> items.forEach { item ->
                                val selected = item.sessionId == activeSessionId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) PrimaryContainer else Color.Transparent)
                                        .clickable { onOpenHistory(item) }
                                        .padding(start = 8.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            fontSize = 16.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) Primary else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                sceneIcon(item.scene),
                                                contentDescription = null,
                                                tint = sceneTint(item.scene),
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(
                                                text = item.meta,
                                                fontSize = 12.sp,
                                                color = if (selected) {
                                                    Primary.copy(alpha = 0.7f)
                                                } else {
                                                    TextHint
                                                }
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { onSessionMenu(item) },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            NavIcons.MoreVert,
                                            contentDescription = "会话操作",
                                            tint = if (selected) Primary else TextHint,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                            }
                        }
                        if (hasMoreSessions) {
                            TextButton(
                                onClick = onLoadMoreSessions,
                                enabled = !loading,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (loading) "正在加载更多…" else "加载更多历史",
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                    if (showStreaming) {
                        HorizontalDivider(color = Divider)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                AxingIcons.Act,
                                contentDescription = null,
                                tint = TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = "流式回答", fontSize = 15.sp, color = TextPrimary)
                                Text(
                                    text = "逐字返回；关闭时提供记忆候选",
                                    fontSize = 11.sp,
                                    color = TextHint
                                )
                            }
                            Switch(
                                checked = streamingReply,
                                onCheckedChange = { onToggleStreaming() }
                            )
                        }
                    }
                    HorizontalDivider(color = Divider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenMemory)
                            .padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            AxingIcons.Memory,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "记忆管理",
                            fontSize = 15.sp,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            AxingIcons.ChevronRight,
                            contentDescription = null,
                            tint = TextHint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun toast(context: Context, message: String) {
    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
}
