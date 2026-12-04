package com.github.learningplatform.ui.video

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.github.learningplatform.core.constants.Constants
import com.github.learningplatform.ui.axing.AxingIcons
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.common.WriteNoteDialog
import com.github.learningplatform.ui.course.CoursePurchaseDialog
import com.github.learningplatform.ui.course.coursePriceOf
import com.github.learningplatform.ui.nav.NavIcons
import java.util.Locale
import kotlinx.coroutines.delay
import timber.log.Timber



/**
 * 播放页（接口文档 6.3 播放凭证 / 6.4 进度心跳）。
 *
 * 为什么放在全屏路由而不是主框架内：长视频需要横屏沉浸，且系统返回键语义不同
 * （先退出全屏再返回上一页）。
 *
 * 进度上报：每 20 秒一次（文档建议 15-30 秒），退出时补一次，
 * 携带 deviceType=3 表示 Android。
 */
// media3 的 PlayerView 等 API 标记为 @UnstableApi，需要显式 opt-in 才能通过 lint。
// 播放页会主动切横屏/竖屏（视频全屏体验），因此抑制「锁定屏幕方向」的 lint 警告。
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Suppress("SourceLockedOrientationActivity")
@Composable
fun PlayerScreen(
    courseId: Long,
    lessonId: Long?,
    onBack: () -> Unit,
    /** 打开阿星：带上课程标题和当前小节，视频总结按小节发起 */
    onOpenAxing: (courseId: Long, courseTitle: String, videoId: Long) -> Unit,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    /*
     * 打开笔记弹窗那一刻的播放位置。
     *
     * 为什么不在弹窗里实时读：视频此时还在播，位置每帧都在变，
     * 时间戳会一直跳，用户看到「笔记位置」的数字在动会以为是 bug。
     * 打开时定格一次，语义也更对 —— 这条笔记就是记在这一刻的。
     */
    var noteTimestamp by remember { mutableStateOf<Int?>(null) }
    // 试看购买条点「立即购买」后弹价格确认
    var showBuyDialog by remember { mutableStateOf(false) }

    LaunchedEffect(courseId, lessonId) { viewModel.load(courseId, lessonId) }

    // 购买结果用 Toast 反馈（播放页没有 snackbar 宿主）
    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }
    }

    val player = remember { ExoPlayer.Builder(context).build() }

    // 播放地址就绪后装载并起播
    LaunchedEffect(uiState.playInfo?.playUrl) {
        val url = uiState.playInfo?.playUrl
        if (!url.isNullOrBlank()) {
            Timber.i("播放装载: url=%s", url)
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = true
        } else {
            Timber.w(
                "播放未装载: playInfo=%s playUrl='%s' error=%s",
                uiState.playInfo, url, uiState.error
            )
        }
    }

    var positionSec by remember { mutableFloatStateOf(0f) }
    var durationSec by remember { mutableFloatStateOf(0f) }
    var isPlaying by remember { mutableStateOf(true) }
    /** 【任务⑥：中断与恢复】播放异常时置非空，覆盖层提示 + 重试；就绪后自动清空 */
    var playbackError by remember { mutableStateOf<String?>(null) }
    val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
    var speedIdx by remember { mutableStateOf(1) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }

    // 进度采样 + 心跳：只在播放中推进，暂停时不上报
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                // 暂停/缓冲时把已累计的观看秒数尽快上报。
                // 但播放结束也会走这里，顺序与 STATE_ENDED 回调不保证；
                // 若已到末尾必须按「看完」上报，否则最后几秒会以 finished=false 发出去，
                // 服务端就永远收不到完成标记（seconds 必须 > 0，不能再补一条空上报）。
                if (!playing) {
                    val reachedEnd = player.duration > 0 &&
                        player.currentPosition >= player.duration - 500
                    if (reachedEnd) viewModel.onPlaybackFinished() else viewModel.onPlaybackPaused()
                }
            }

            /*
             * 下面两个回调是排查「画面不动」的关键。
             *
             * 只看 UI 上的 00:00 分不清三种情况：正在缓冲、加载失败、解码失败。
             * 三者的表现都是「位置不动」，但原因和修法完全不同。
             * onPlaybackStateChanged / onPlayerError 能把它们区分开。
             */
            override fun onPlaybackStateChanged(state: Int) {
                val name = when (state) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> "UNKNOWN($state)"
                }
                Timber.i(
                    "播放状态=%s 时长=%dms 位置=%dms",
                    name, player.duration, player.currentPosition
                )
                // 重试成功、真正读出首帧后清掉上一次的失败提示
                if (state == Player.STATE_READY) playbackError = null
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Timber.e(
                    error,
                    "播放失败 errorCode=%d name=%s",
                    error.errorCode, error.errorCodeName
                )
                // 【必须做】不能只打日志：加载失败的界面和「正在缓冲」完全一样 ——
                // 黑屏 + 位置停在 00:00，用户只会以为卡死了（曾经因为写死的播放地址
                // 返回 404，整门课都是这个表现）。这里把原因交给下面的覆盖层，
                // 至少能看到「播放中断 + 重试」。
                playbackError = error.toUserMessage()
            }
        }
        player.addListener(listener)
        onDispose {
            val reachedEnd = player.duration > 0 &&
                player.currentPosition >= player.duration - 500
            // 补报剩余观看秒数；请求挂在 ViewModel 的 appScope 上，不会被清理取消
            viewModel.onPlayerDetached(isFinished = reachedEnd)
            player.removeListener(listener)
            player.release()
        }
    }

    // 【任务⑥】中断与恢复：切后台（来电/Home 键）自动暂停，回前台自动恢复播放。
    // 记录切出前的播放态，回来时仅当之前正在播放才恢复。
    val lifecycleOwner = LocalLifecycleOwner.current
    var wasPlayingBeforeStop by remember { mutableStateOf(true) }
    DisposableEffect(player, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasPlayingBeforeStop = player.isPlaying
                    player.pause()
                }
                Lifecycle.Event.ON_START ->
                    if (wasPlayingBeforeStop && playbackError == null) player.play()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 【任务⑥】中断后的重试：重新装载同一地址并起播；失败会再次触发 onPlayerError
    fun retryPlayback() {
        playbackError = null
        val url = uiState.playInfo?.playUrl
        if (!url.isNullOrBlank()) {
            player.clearMediaItems()
            player.setMediaItem(MediaItem.fromUri(url))
            player.prepare()
            player.playWhenReady = true
        }
    }

    // 每秒采样播放位置，并在真正播放时累计观看秒数。
    // 累计器每满 20 秒、暂停、播放结束、退出页面时由 ViewModel 上报增量，
    // 积分是否到账以服务端返回为准。
    LaunchedEffect(player) {
        while (true) {
            delay(1000)
            positionSec = (player.currentPosition / 1000f).coerceAtLeast(0f)
            durationSec = (player.duration.coerceAtLeast(0L) / 1000f)
            if (player.isPlaying) {
                viewModel.onPlayingSecond(durationSec.toInt())
            }
            if (player.duration > 0 && player.currentPosition >= player.duration - 500) {
                viewModel.onPlaybackFinished()
                break
            }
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
                onRetry = { viewModel.load(courseId, lessonId) }
            )
            else -> {
                AndroidView(
                    factory = {
                        PlayerView(it).apply {
                            useController = false
                            this.player = player
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // 底部进度条
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        // 背景铺满到屏幕底部，控件本身让开手势导航条区域，
                        // 否则播放键/进度条的下半截会落在系统触摸区内，按不动
                        .background(Color.Black.copy(alpha = 0.45f))
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                        Icon(
                            if (isPlaying) NavIcons.Pause else NavIcons.Play,
                            contentDescription = if (isPlaying) "暂停" else "播放",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Text(
                        text = formatTime(positionSec.toInt()),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )

                    Slider(
                        value = if (durationSec > 0f) positionSec / durationSec else 0f,
                        onValueChange = { ratio ->
                            if (durationSec > 0f) {
                                positionSec = ratio * durationSec
                                player.seekTo((positionSec * 1000).toLong())
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = formatTime(durationSec.toInt()),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )

                    // 倍速按钮
                    Box {
                        TextButton(
                            onClick = { showSpeedMenu = true },
                            colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = Color.White)
                        ) {
                            Text(
                                text = String.format(Locale.CHINA, "%.2fx", speeds[speedIdx]),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = showSpeedMenu,
                            onDismissRequest = { showSpeedMenu = false }
                        ) {
                            speeds.forEachIndexed { i, sp ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(String.format(Locale.CHINA, "%.2fx", sp)) },
                                    onClick = {
                                        speedIdx = i
                                        player.setPlaybackSpeed(sp)
                                        showSpeedMenu = false
                                    }
                                )
                            }
                        }
                    }

                    // 全屏按钮：横屏放大 / 竖屏恢复
                    IconButton(onClick = {
                        val activity = context as? android.app.Activity
                        if (!isFullscreen) {
                            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                            isFullscreen = true
                        } else {
                            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            isFullscreen = false
                        }
                    }) {
                        Text(
                            text = if (isFullscreen) "⤡" else "⛶",
                            color = Color.White,
                            fontSize = 18.sp
                        )
                    }
                }

                // 试看中提示条：只在收费课程的前两节出现，点「立即购买」弹价格确认
                if (uiState.isPreviewLesson && !uiState.isFreeCourse) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .navigationBarsPadding()
                            .padding(bottom = 62.dp)
                            .clip(RoundedCornerShape(8.dp))
                            // 整条都可点，指头不用去够右侧「立即购买」几个字
                            .background(Color(0xFF2E2E2E).copy(alpha = 0.86f))
                            .clickable { showBuyDialog = true }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "试看中，购买课程即可观看所有视频",
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 13.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "立即购买",
                            color = BuyPink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }

                // 【任务⑥】播放中断覆盖层：出错时提示原因并提供重试，避免无声卡死
                playbackError?.let { err ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.78f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "播放中断",
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = err,
                                color = Color.White.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = ::retryPlayback) {
                                Text("重试")
                            }
                        }
                    }
                }


            }
        }

        /*
         * 顶部返回条。
         *
         * 两个关键点：
         *
         * 1) 必须放在 when 外面。放在「播放正常」分支里时，加载中/加载失败
         *    （ErrorState）这条路径上没有任何返回入口，只能靠系统返回键。
         *
         * 2) 必须加 statusBarsPadding。本页是 edge-to-edge 全屏页（MainActivity
         *    调了 enableEdgeToEdge），窗口从屏幕 0,0 开始画，但系统状态栏窗口
         *    仍然占着顶部那一条（刘海/挖孔机约 24~50dp）并吃掉该区域的触摸事件。
         *    不给这一行让出 inset，返回键就被压在状态栏底下：看得见、点不动。
         */
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(NavIcons.ArrowBack, contentDescription = "返回", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.title.ifBlank { "课程播放" },
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                if (!uiState.playInfo?.watermarkText.isNullOrBlank()) {
                    Text(
                        text = uiState.playInfo?.watermarkText.orEmpty(),
                        color = Color.White.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            // 写笔记：视频笔记会带上当前播放位置。
            // 播放地址还没下发时不显示，避免对着空播放器写一条位置为 0 的笔记。
            if (uiState.playInfo?.playUrl != null) {
                IconButton(onClick = {
                    // 直接取 ExoPlayer 的真实位置，不要用 ViewModel 里缓存的
                    // lastKnownSeconds —— 那个只在 15-30 秒一次的心跳里更新，会偏
                    noteTimestamp = (player.currentPosition / 1000).toInt().coerceAtLeast(0)
                    viewModel.showNoteDialog()
                }) {
                    Icon(
                        NavIcons.Note,
                        contentDescription = "写笔记",
                        tint = Color.White
                    )
                }
            }

            // 问阿星：带上当前小节，进去就能直接做「视频总结」
            uiState.resolvedLessonId?.let { videoId ->
                IconButton(onClick = {
                    onOpenAxing(courseId, uiState.courseTitle, videoId)
                }) {
                    Icon(
                        AxingIcons.Sparkle,
                        contentDescription = "问阿星",
                        tint = Color.White
                    )
                }
            }
        }
    }

    if (uiState.isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Color.White)
        }
    }

    // 退出时恢复竖屏
    DisposableEffect(Unit) {
        onDispose {
            val activity = context as? android.app.Activity
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    if (uiState.showNoteDialog) {
        WriteNoteDialog(
            sourceType = Constants.TARGET_COURSE,
            sourceTitle = uiState.title,
            // 位置在弹窗打开时取一次：写笔记期间视频还在播，
            // 若每帧都重取会导致时间戳跳动，用户看到数字在变
            videoTimestamp = noteTimestamp,
            saving = uiState.noteSaving,
            onDismiss = viewModel::dismissNoteDialog,
            onSave = { title, content ->
                viewModel.createNote(title, content, noteTimestamp ?: 0)
            }
        )
    }
    if (showBuyDialog) {
        CoursePurchaseDialog(
            courseTitle = uiState.courseTitle.ifBlank { uiState.title },
            price = coursePriceOf(uiState.coursePrice, uiState.isFreeCourse),
            onDismiss = { showBuyDialog = false },
            onBuy = {
                showBuyDialog = false
                viewModel.purchaseCourse()
            }
        )
    }
}

private val BuyPink = Color(0xFFF05B78)

private fun formatTime(seconds: Int): String {
    if (seconds <= 0) return "00:00"
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) String.format(Locale.CHINA, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.CHINA, "%02d:%02d", m, s)
}

/**
 * 把 ExoPlayer 的错误码翻译成用户看得懂的一句话。
 *
 * 错误码（2004 / ERROR_CODE_IO_BAD_HTTP_STATUS）只对开发有用；而 404、连不上网、
 * 解码失败三者的处置完全不同（换地址 / 查网络 / 换设备），提示必须能区分开。
 */
private fun PlaybackException.toUserMessage(): String = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
        val httpCode = (cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        if (httpCode != null) "视频地址无法访问（HTTP $httpCode）" else "视频地址无法访问"
    }
    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "视频文件不存在"
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "网络连接失败，请检查网络"
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "网络超时，请稍后重试"
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> "视频解码失败，该格式暂不支持"
    else -> "播放失败（${errorCodeName}）"
}
