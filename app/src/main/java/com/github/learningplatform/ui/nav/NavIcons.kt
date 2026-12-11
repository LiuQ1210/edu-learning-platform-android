package com.github.learningplatform.ui.nav

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 本地图标集。
 *
 * 为什么不用 androidx.compose.material.icons：material-icons-core 与
 * material-icons-extended 均已于 1.7.8（2025-02）停止发布，Compose BOM 不再管理它们。
 * 这里内联路径数据，零外部依赖。
 *
 * 两套风格：
 *  - 底栏用**圆润描边**（[lineIcon]），线帽与连接都是圆的，和设计稿的插画气质一致；
 *  - 列表/操作按钮用**填充**（[fillIcon]），小尺寸下更清晰。
 */
private fun fillIcon(
    name: String,
    pathData: String,
    fillType: PathFillType = PathFillType.NonZero
): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(pathData),
        fill = SolidColor(Color.Black),
        pathFillType = fillType
    ).build()

/**
 * 描边图标。
 *
 * **必须用 `addPath` 而不是 `path { }` DSL**：`path()` 的 `pathBuilder` 是
 * BuilderScope 且被标记为内部实现，编译能过但 vector 不渲染（表现是底栏选中胶囊
 * 里空空如也）。`addPath(pathData = ...)` 走的是和填充图标完全相同的、已验证可用的
 * 代码路径，只是多给 stroke 参数。
 *
 * @param width 线宽。24dp 视口下 1.9 是「看得出圆润但不糊」的临界值，再粗会黏在一起
 */
private fun lineIcon(name: String, pathData: String, width: Float = 1.9f): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(pathData),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()

object NavIcons {

    // ---------------------------------------------------------------- 底部 Tab
    // 内容统一落在 4..20 的安全区，圆角半径约 1.8，四个图标的圆润程度保持一致

    /** 首页：圆顶房子（描边） */
    val HomeOutline: ImageVector = lineIcon(
        "HomeOutline",
        "M4 10.4a1.8 1.8 0 0 1 .65 -1.38l6.2 -5.1a1.8 1.8 0 0 1 2.3 0l6.2 5.1A1.8 1.8 0 0 1 20 10.4V18a2 2 0 0 1 -2 2H6a2 2 0 0 1 -2 -2z"
    )

    /** 课程：翻开的书本（描边） */
    val CourseOutline: ImageVector = lineIcon(
        "CourseOutline",
        "M4 7.3C6.4 5.9 9.4 5.9 12 7.3v10.9C9.4 16.8 6.4 16.8 4 18.2z" +
            "M20 7.3C17.6 5.9 14.6 5.9 12 7.3v10.9c2.6 -1.4 5.6 -1.4 8 0z" +
            "M12 7.3v10.9"
    )


    /** 视频：圆角播放键（描边） */
    val VideoOutline: ImageVector = lineIcon(
        "VideoOutline",
        "M4.2 6.4a2 2 0 0 1 2 -2h11.6a2 2 0 0 1 2 2v11.2a2 2 0 0 1 -2 2H6.2a2 2 0 0 1 -2 -2zM10.3 9.2l4.9 2.8 -4.9 2.8z"
    )

    /** 社区：对话气泡（描边） */
    val CommunityOutline: ImageVector = lineIcon(
        "CommunityOutline",
        "M4.2 7.6a2 2 0 0 1 2 -2h11.6a2 2 0 0 1 2 2v7.2a2 2 0 0 1 -2 2H10.6l-4 3.2v-3.2h-.4a2 2 0 0 1 -2 -2z"
    )

    /** 个人主页：头像（描边） */
    val ProfileOutline: ImageVector = lineIcon(
        "ProfileOutline",
        "M15.6 8.5a3.6 3.6 0 1 1 -7.2 0 3.6 3.6 0 0 1 7.2 0zM4.3 19.8c.4 -3.2 3.7 -4.8 7.7 -4.8s7.3 1.6 7.7 4.8z"
    )

    /** 首页（填充版，用于列表/操作位） */
    val School: ImageVector = fillIcon(
        "School",
        "M5 13.18v4L12 21l7-3.82v-4L12 17l-7-3.82zM12 3 1 9l11 6 9-4.91V17h2V9L12 3z"
    )

    /** 视频（填充版） */
    val Video: ImageVector = fillIcon(
        "Video",
        "M21 3H3c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h18c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-10 13V8l6 4-6 4z"
    )

    /** 社区（填充版） */
    val Community: ImageVector = fillIcon(
        "Community",
        "M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zM6 9h12v2H6V9zm8 5H6v-2h8v2zm4-6H6V6h12v2z"
    )

    /** 头像（填充版） */
    val Person: ImageVector = fillIcon(
        "Person",
        "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z"
    )

    // ---------------------------------------------------------------- 通用
    val ArrowBack: ImageVector = fillIcon(
        "ArrowBack",
        "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z"
    )

    val ArrowForward: ImageVector = fillIcon(
        "ArrowForward",
        "M12 4l-1.41 1.41L16.17 11H4v2h12.17l-5.58 5.59L12 20l8-8-8-8z"
    )

    val Search: ImageVector = fillIcon(
        "Search",
        "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"
    )

    /** 图片占位：封面为空 / 加载失败时使用 */
    val Image: ImageVector = fillIcon(
        "Image",
        "M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z"
    )

    /** 购物车（描边）：顶部 Tab 入口 */
    val CartOutline: ImageVector = lineIcon(
        "CartOutline",
        "M3 4.2h2.1l2.2 9.9a1.6 1.6 0 0 0 1.56 1.24h8.2a1.6 1.6 0 0 0 1.56 -1.22L20.4 7.6H6.1" +
            "M9.6 19.2a1.05 1.05 0 1 1 -2.1 0 1.05 1.05 0 0 1 2.1 0z" +
            "M18.3 19.2a1.05 1.05 0 1 1 -2.1 0 1.05 1.05 0 0 1 2.1 0z"
    )

    val Close: ImageVector = fillIcon(
        "Close",
        "M19 6.41 17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z"
    )

    val Menu: ImageVector = fillIcon(
        "Menu",
        "M3 18h18v-2H3v2zm0-5h18v-2H3v2zm0-7v2h18V6H3z"
    )

    /** 通知铃铛 */
    val Notifications: ImageVector = fillIcon(
        "Notifications",
        "M12 22c1.1 0 2-.9 2-2h-4c0 1.1.9 2 2 2zm6-6v-5c0-3.07-1.63-5.64-4.5-6.32V4c0-.83-.67-1.5-1.5-1.5s-1.5.67-1.5 1.5v.68C7.64 5.36 6 7.92 6 11v5l-2 2v1h16v-1l-2-2z"
    )

    val Play: ImageVector = fillIcon("Play", "M8 5v14l11-7z")

    val Pause: ImageVector = fillIcon("Pause", "M6 19h4V5H6v14zm8-14v14h4V5h-4z")

    val Add: ImageVector = fillIcon(
        "Add",
        "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z"
    )

    val Edit: ImageVector = fillIcon(
        "Edit",
        "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34a.9959.9959 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z"
    )

    val Delete: ImageVector = fillIcon(
        "Delete",
        "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z"
    )

    val Star: ImageVector = fillIcon(
        "Star",
        "M12 17.27 18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z"
    )

    val Favorite: ImageVector = fillIcon(
        "Favorite",
        "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"
    )

    /**
     * 空心爱心：社区列表的「点赞」计数位。
     * 用描边而非 material 的 favorite_border —— 圆线帽和底栏图标的圆润度一致，
     * 22dp 左右的小尺寸下也不会因为尖角显得毛躁。
     */
    val FavoriteOutline: ImageVector = lineIcon(
        "FavoriteOutline",
        "M12 19.6C8.2 16.6 4.6 13.3 4.6 9.5A4.1 4.1 0 0 1 12 7.1a4.1 4.1 0 0 1 7.4 2.4c0 3.8-3.6 7.1-7.4 10.1z",
        1.8f
    )

    /** 空心五角星：社区列表的「收藏」计数位 */
    val StarOutline: ImageVector = lineIcon(
        "StarOutline",
        "M12 3.7l2.55 5.17 5.7.83-4.13 4.02.98 5.68L12 16.72l-5.1 2.68.98-5.68-4.13-4.02 5.7-.83z",
        1.8f
    )

    /** 收藏（书签） */
    val Bookmark: ImageVector = fillIcon(
        "Bookmark",
        "M17 3H7c-1.1 0-2 .9-2 2v16l7-3 7 3V5c0-1.1-.9-2-2-2z"
    )

    /** 播放历史：history */
    val History: ImageVector = fillIcon(
        "History",
        "M13 3c-4.97 0-9 4.03-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42C8.27 19.99 10.51 21 13 21c4.97 0 9-4.03 9-9s-4.03-9-9-9zm-1 5v5l4.28 2.54.72-1.21-3.5-2.08V8H12z"
    )

    /** 笔记本：menu_book */
    val Note: ImageVector = fillIcon(
        "Note",
        "M21 5c-1.11-.35-2.33-.5-3.5-.5-1.95 0-4.05.4-5.5 1.5-1.45-1.1-3.55-1.5-5.5-1.5S2.45 4.9 1 6v14.65c0 .25.25.5.5.5.1 0 .15-.05.25-.05C3.1 20.45 5.05 20 6.5 20c1.95 0 4.05.4 5.5 1.5 1.35-.85 3.8-1.5 5.5-1.5 1.65 0 3.35.3 4.75 1.05.1.05.15.05.25.05.25 0 .5-.25.5-.5V6c-.6-.45-1.25-.75-2-1zm0 13.5c-1.1-.35-2.3-.5-3.5-.5-1.7 0-4.15.65-5.5 1.5V8c1.35-.85 3.8-1.5 5.5-1.5 1.2 0 2.4.15 3.5.5v11.5z"
    )

    /** 待办：checklist */
    val Todo: ImageVector = fillIcon(
        "Todo",
        "M22 5.18 10.59 16.6l-4.24-4.24 1.41-1.41 2.83 2.83 10-10L22 5.18zm-2.21 5.04c.13.57.21 1.17.21 1.78 0 4.42-3.58 8-8 8s-8-3.58-8-8 3.58-8 8-8c1.58 0 3.04.46 4.28 1.25l1.44-1.44C16.1 2.67 14.13 2 12 2 6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10c0-1.19-.22-2.33-.6-3.39l-1.61 1.61z"
    )

    val Settings: ImageVector = fillIcon(
        "Settings",
        "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58c.18-.14.23-.41.12-.61l-1.92-3.32c-.12-.22-.37-.29-.59-.22l-2.39.96c-.5-.38-1.03-.7-1.62-.94l-.36-2.54c-.04-.24-.24-.41-.48-.41h-3.84c-.24 0-.43.17-.47.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96c-.22-.08-.47 0-.59.22L2.74 8.87c-.12.21-.08.47.12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58c-.18.14-.23.41-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h3.84c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32c.12-.22.07-.47-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z"
    )

    /** 退出登录：logout */
    val Logout: ImageVector = fillIcon(
        "Logout",
        "M17 7l-1.41 1.41L18.17 11H8v2h10.17l-2.58 2.58L17 17l5-5-5-5zM4 5h8V3H4c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h8v-2H4V5z"
    )

    val Lock: ImageVector = fillIcon(
        "Lock",
        "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zM9 8V6c0-1.66 1.34-3 3-3s3 1.34 3 3v2H9z"
    )

    val Email: ImageVector = fillIcon(
        "Email",
        "M20 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2zm0 4-8 5-8-5V6l8 5 8-5v2z"
    )

    val Visibility: ImageVector = fillIcon(
        "Visibility",
        "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z"
    )

    val VisibilityOff: ImageVector = fillIcon(
        "VisibilityOff",
        "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2z"
    )

    /** 位置：place */
    val Place: ImageVector = fillIcon(
        "Place",
        "M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5c-1.38 0-2.5-1.12-2.5-2.5s1.12-2.5 2.5-2.5 2.5 1.12 2.5 2.5-1.12 2.5-2.5 2.5z"
    )

    /** 日历：calendar_today */
    val Calendar: ImageVector = fillIcon(
        "Calendar",
        "M20 3h-1V1h-2v2H7V1H5v2H4c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 18H4V8h16v13z"
    )

    val Check: ImageVector = fillIcon("Check", "M9 16.17 4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z")

    val MoreVert: ImageVector = fillIcon(
        "MoreVert",
        "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z"
    )

    val Comment: ImageVector = fillIcon(
        "Comment",
        "M21.99 4c0-1.1-.89-2-1.99-2H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h14l4 4-.01-18zM18 14H6v-2h12v2zm0-3H6V9h12v2zm0-3H6V6h12v2z"
    )

    /** 空心对话框：社区列表的「评论」计数位（和 [Comment] 同一造型，只换描边） */
    val CommentOutline: ImageVector = lineIcon(
        "CommentOutline",
        "M4.4 5.6a2 2 0 0 1 2 -2h11.2a2 2 0 0 1 2 2v7.6a2 2 0 0 1 -2 2H10.4l-4 3.2v-3.2h-.4a2 2 0 0 1 -2 -2z" +
            "M8.2 8.4h7.6M8.2 11.4h4.8",
        1.8f
    )

    val Share: ImageVector = fillIcon(
        "Share",
        "M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7c.05-.23.09-.46.09-.7s-.04-.47-.09-.7l7.05-4.11c.54.5 1.25.81 2.04.81 1.66 0 3-1.34 3-3s-1.34-3-3-3-3 1.34-3 3c0 .24.04.47.09.7L8.04 9.81C7.5 9.31 6.79 9 6 9c-1.66 0-3 1.34-3 3s1.34 3 3 3c.79 0 1.5-.31 2.04-.81l7.12 4.16c-.05.21-.08.43-.08.65 0 1.61 1.31 2.92 2.92 2.92s2.92-1.31 2.92-2.92-1.31-2.92-2.92-2.92z"
    )

    val Refresh: ImageVector = fillIcon(
        "Refresh",
        "M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-8 8s3.58 8 8 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z"
    )

    /** 空状态：inbox */
    val Inbox: ImageVector = fillIcon(
        "Inbox",
        "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm0 12h-4c0 1.66-1.35 3-3 3s-3-1.34-3-3H5V5h14v10z"
    )

    /** 我的订单：receipt */
    val Receipt: ImageVector = fillIcon(
        "Receipt",
        "M18 17H6v-2h12v2zm0-4H6v-2h12v2zm0-4H6V7h12v2zM3 22l1.5-1.5L6 22l1.5-1.5L9 22l1.5-1.5L12 22l1.5-1.5L15 22l1.5-1.5L18 22l1.5-1.5L21 22V2l-1.5 1.5L18 2l-1.5 1.5L15 2l-1.5 1.5L12 2l-1.5 1.5L9 2l-1.5 1.5L6 2L4.5 3.5 3 2v20z"
    )

    /** 回到顶部：向上箭头（描边） */
    val ArrowUp: ImageVector = lineIcon("ArrowUp", "M5 15l7-7 7 7")

    /** 展开/收起指示：向下的小折线（描边；收起时在调用处 rotate 180°） */
    val ChevronDown: ImageVector = lineIcon("ChevronDown", "M7 9.5l5 5 5-5")
}