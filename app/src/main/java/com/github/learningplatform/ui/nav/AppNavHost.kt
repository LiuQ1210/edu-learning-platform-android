package com.github.learningplatform.ui.nav

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.github.learningplatform.ui.ad.rememberSplashAdGate
import com.github.learningplatform.ui.article.ArticleDetailScreen
import com.github.learningplatform.ui.axing.AxingAssistantScreen
import com.github.learningplatform.ui.theme.BottomNavContainer
import com.github.learningplatform.ui.theme.BottomNavUnselected
import com.github.learningplatform.ui.theme.TabHomeInk
import com.github.learningplatform.ui.theme.TabHomeWash
import com.github.learningplatform.ui.theme.TabVideoInk
import com.github.learningplatform.ui.theme.TabVideoWash
import com.github.learningplatform.ui.theme.TabCommunityInk
import com.github.learningplatform.ui.theme.TabCommunityWash
import com.github.learningplatform.ui.theme.TabProfileInk
import com.github.learningplatform.ui.theme.TabProfileWash
import com.github.learningplatform.ui.article.ArticleEditScreen
import com.github.learningplatform.ui.article.MyArticlesScreen
import com.github.learningplatform.ui.article.TagArticlesScreen
import com.github.learningplatform.ui.auth.ForgotPasswordScreen
import com.github.learningplatform.ui.auth.LoginScreen
import com.github.learningplatform.ui.auth.RegisterScreen
import com.github.learningplatform.ui.checkin.CheckinRecordScreen
import com.github.learningplatform.ui.checkin.CheckinTaskScreen
import com.github.learningplatform.ui.checkin.TaskCenterNavBus
import com.github.learningplatform.ui.checkin.TaskCenterTarget
import com.github.learningplatform.ui.community.CommunityScreen
import com.github.learningplatform.ui.community.TopicSquareScreen
import com.github.learningplatform.ui.course.CourseCartScreen
import com.github.learningplatform.ui.course.CourseCheckoutScreen
import com.github.learningplatform.ui.course.CourseDetailScreen
import com.github.learningplatform.ui.course.HomeScreen
import com.github.learningplatform.ui.course.SearchScreen
import com.github.learningplatform.ui.mine.BlogHomeScreen
import com.github.learningplatform.ui.mine.ChangePasswordScreen
import com.github.learningplatform.ui.mine.AgreementScreen
import com.github.learningplatform.ui.mine.EditProfileScreen
import com.github.learningplatform.ui.mine.FavoritesScreen
import com.github.learningplatform.ui.mine.LikesScreen
import com.github.learningplatform.ui.mine.MyCoursesScreen
import com.github.learningplatform.ui.mine.MyOrdersScreen
import com.github.learningplatform.ui.mine.ProfileScreen
import com.github.learningplatform.ui.mine.StudyStatsScreen
import com.github.learningplatform.ui.mine.NotificationsScreen
import com.github.learningplatform.ui.mine.FollowingScreen
import com.github.learningplatform.ui.mine.FansScreen
import com.github.learningplatform.ui.community.CommunityProfileScreen
import com.github.learningplatform.ui.mine.SettingsScreen
import com.github.learningplatform.ui.mine.ShippingAddressScreen
import com.github.learningplatform.ui.mine.WatchHistoryScreen
import com.github.learningplatform.ui.mall.ExchangeRecordsScreen
import com.github.learningplatform.ui.mall.PointsLogScreen
import com.github.learningplatform.ui.mall.PointsMallScreen
import com.github.learningplatform.ui.mall.PrizeExchangeScreen
import com.github.learningplatform.ui.mall.PrizeExchangeSuccessScreen
import com.github.learningplatform.ui.note.NoteDetailScreen
import com.github.learningplatform.ui.note.NotesScreen
import com.github.learningplatform.ui.video.PlayerScreen
import com.github.learningplatform.ui.video.VideoScreen

/**
 * 应用根导航。
 *
 * 结构（单 NavHost + 主框架嵌套，避免子页面把底栏顶掉）：
 *   root NavHost
 *     |- login / register / checkin / checkin_record / player   （全屏，无底栏）
 *     `- main（MainScaffold：底栏 + 主 NavHost，含 4 个 Tab 及需保留底栏的子页面）
 *
 * 登录态门禁：启动时读 DataStore，已登录直接进 main，否则进 login。
 */
@Composable
fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    appViewModel: AppViewModel = hiltViewModel()
) {
    val startState by appViewModel.startState.collectAsStateWithLifecycle()
    // 启动页同时承担开屏广告的等待窗口：广告就绪并展示后才放行主界面
    val splashAdPassed = rememberSplashAdGate()

    val context = LocalContext.current
    val sessionExpiredCount by appViewModel.sessionExpiredCount.collectAsStateWithLifecycle()
    LaunchedEffect(sessionExpiredCount) {
        if (sessionExpiredCount == 0) return@LaunchedEffect
        // 所有需要登录的请求（改密 / 评论 / 保存资料等）401 后都会走到这里
        android.widget.Toast.makeText(context, "登录已失效，请重新登录", android.widget.Toast.LENGTH_LONG)
            .show()
        // 清空整个回退栈回登录页；直接改 startState 触发外层 when 重建也能落地，
        // 这里再显式导航一次，覆盖「本次进程内先登录过、startState 已是 LOGGED_OUT」的情况
        runCatching {
            navController.navigate(Routes.LOGIN) {
                popUpTo(navController.graph.startDestinationId) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    when {
        // 启动页：对齐设计稿的奶油渐变 + 柔光圆 + 品牌名
        startState == AppStartState.LOADING || !splashAdPassed -> SplashScreen()
        startState == AppStartState.LOGGED_IN -> RootNavHost(navController, Routes.MAIN)
        else -> RootNavHost(navController, Routes.LOGIN)
    }
}

@Composable
private fun RootNavHost(navController: NavHostController, startDestination: String) {
    NavHost(navController = navController, startDestination = startDestination) {

        composable(Routes.LOGIN) { entry ->
            // 找回密码成功时把手机号写进登录页的 SavedStateHandle：
            // 登录页的 ViewModel 一直存活，直接改 DataStore 不会触发回填。
            val resetPhone by entry.savedStateHandle
                .getStateFlow<String?>(RESET_PHONE_KEY, null)
                .collectAsStateWithLifecycle()

            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(Routes.MAIN) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                },
                onNavigateToRegister = { navController.navigate(Routes.REGISTER) },
                onNavigateToForgotPassword = { navController.navigate(Routes.FORGOT_PASSWORD) },
                resetPhone = resetPhone,
                onResetPhoneHandled = { entry.savedStateHandle[RESET_PHONE_KEY] = null }
            )
        }

        composable(Routes.REGISTER) {
            RegisterScreen(
                // 注册成功不自动登录，返回登录页由用户手动登录
                onRegisterSuccess = { navController.popBackStack() },
                onNavigateToLogin = { navController.popBackStack() }
            )
        }

        composable(Routes.FORGOT_PASSWORD) {
            ForgotPasswordScreen(
                onBack = { navController.popBackStack() },
                onResetSuccess = { phone ->
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(RESET_PHONE_KEY, phone)
                    navController.popBackStack()
                }
            )
        }

        composable(Routes.MAIN) {
            MainScaffold(
                onOpenCheckin = { navController.navigate(Routes.CHECKIN) },
                onOpenPlayer = { courseId, lessonId ->
                    navController.navigate(Routes.player(courseId, lessonId))
                },
                // 收货信息属于账号资料，设置页在 main 图内，需由根图打开
                onOpenShippingAddress = { navController.navigate(Routes.SHIPPING_ADDRESS) },
                // 阿星是全屏页（无底栏），从主框架向上冒泡到根图
                onOpenAxing = { courseId, courseTitle ->
                    navController.navigate(Routes.axing(courseId, courseTitle))
                },
                // 退出登录必须回到根图的登录页，并清掉整条主框架回退栈
                onLoggedOut = {
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(Routes.MAIN) { inclusive = true }
                    }
                }
            )
        }

        // 签到：全屏（手势绘制 / 定位面板需要整屏空间）
        composable(Routes.CHECKIN) {
            CheckinTaskScreen(
                onBack = { navController.popBackStack() },
                onOpenRecords = { navController.navigate(Routes.CHECKIN_RECORD) },
                onOpenRules = { navController.navigate("checkin_rules") },
                onOpenMall = { balance, todayPoints ->
                    navController.navigate(Routes.pointsMall(balance, todayPoints))
                }
            )
        }

        // 积分商城：把任务中心的余额 / 今日任务积分带过去
        composable(
            route = Routes.POINTS_MALL,
            arguments = listOf(
                navArgument("balance") {
                    type = NavType.IntType
                    defaultValue = 0
                },
                navArgument("todayPoints") {
                    type = NavType.IntType
                    defaultValue = 0
                }
            )
        ) { entry ->
            val balance = entry.arguments?.getInt("balance") ?: 0
            PointsMallScreen(
                balance = balance,
                todayPoints = entry.arguments?.getInt("todayPoints") ?: 0,
                onExchangePrize = { prize ->
                    navController.navigate(Routes.prizeExchange(prize.id, balance))
                },
                onOpenRecords = { navController.navigate(Routes.EXCHANGE_RECORDS) },
                onOpenPointsLog = { navController.navigate(Routes.POINTS_LOG) },
                onBack = { navController.popBackStack() }
            )
        }

        // 积分明细：商城积分卡右上角「积分明细 >」进入
        composable(Routes.POINTS_LOG) {
            PointsLogScreen(onBack = { navController.popBackStack() })
        }

        // 奖品兑换：商品详情与默认地址来自后端，确认后调用兑换接口
        composable(
            route = Routes.PRIZE_EXCHANGE,
            arguments = listOf(
                navArgument("prizeId") { type = NavType.StringType },
                navArgument("balance") {
                    type = NavType.IntType
                    defaultValue = -1
                }
            )
        ) { entry ->
            val productId = entry.arguments?.getString("prizeId").orEmpty()
            PrizeExchangeScreen(
                productId = productId,
                balance = entry.arguments?.getInt("balance") ?: -1,
                onEditAddress = { navController.navigate(Routes.SHIPPING_ADDRESS) },
                onSuccess = { result ->
                    // 成功页替换确认页：返回不会再回到已完成的兑换
                    navController.navigate(
                        Routes.prizeExchangeSuccess(productId, result.balance, result.redemptionCode)
                    ) {
                        popUpTo(Routes.PRIZE_EXCHANGE) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        // 兑换成功：结果展示页，返回即回到商城
        composable(
            route = Routes.PRIZE_EXCHANGE_SUCCESS,
            arguments = listOf(
                navArgument("prizeId") { type = NavType.StringType },
                navArgument("remaining") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("code") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { entry ->
            PrizeExchangeSuccessScreen(
                productId = entry.arguments?.getString("prizeId").orEmpty(),
                redemptionCode = entry.arguments?.getString("code").orEmpty(),
                remaining = entry.arguments?.getInt("remaining") ?: -1,
                onViewRecords = { navController.navigate(Routes.EXCHANGE_RECORDS) },
                onBackToMall = { navController.popBackStack() }
            )
        }

        // 兑换记录：后端 `GET /api/v1/shop/order/list`，商城顶部与兑换成功页都可进入
        composable(Routes.EXCHANGE_RECORDS) {
            ExchangeRecordsScreen(
                onGoMall = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }

        // 收货信息：从设置页或兑换确认页进入，保存后返回原页面
        composable(Routes.SHIPPING_ADDRESS) {
            ShippingAddressScreen(onBack = { navController.popBackStack() })
        }

        composable(Routes.CHECKIN_RECORD) {
            CheckinRecordScreen(onBack = { navController.popBackStack() })
        }

        composable("checkin_rules") {
            com.github.learningplatform.ui.checkin.PointsRulesScreen(onBack = { navController.popBackStack() })
        }

        // 阿星助手：全屏（自带历史抽屉与课程选择弹层）
        composable(
            route = Routes.AXING,
            arguments = listOf(
                navArgument("courseId") {
                    type = NavType.LongType
                    defaultValue = 0L
                },
                navArgument("courseTitle") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("videoId") {
                    type = NavType.LongType
                    defaultValue = 0L
                }
            )
        ) { entry ->
            AxingAssistantScreen(
                courseId = entry.arguments?.getLong("courseId") ?: 0L,
                courseTitle = entry.arguments?.getString("courseTitle").orEmpty(),
                videoId = entry.arguments?.getLong("videoId") ?: 0L,
                onClose = { navController.popBackStack() }
            )
        }

        // 播放器：全屏 + 横竖屏自适应
        composable(
            route = Routes.PLAYER,
            arguments = listOf(
                navArgument("courseId") { type = NavType.LongType },
                navArgument("lessonId") {
                    type = NavType.LongType
                    defaultValue = 0L
                }
            )
        ) { entry ->
            val courseId = entry.arguments?.getLong("courseId") ?: 0L
            val lessonId = entry.arguments?.getLong("lessonId")?.takeIf { it > 0L }
            PlayerScreen(
                courseId = courseId,
                lessonId = lessonId,
                onBack = { navController.popBackStack() },
                onOpenAxing = { axingCourseId, courseTitle, videoId ->
                    navController.navigate(Routes.axing(axingCourseId, courseTitle, videoId))
                }
            )
        }
    }
}

/**
 * 主框架：底部导航 + 内层 NavHost。
 *
 * 底栏的显示/隐藏由内层当前 route 决定：只有 [Routes.barRoutes] 才显示，
 * 子页面（课程详情、文章详情、我的课程……）自动隐藏，但仍然共享内层回退栈。
 */
@Composable
fun MainScaffold(
    onOpenCheckin: () -> Unit,
    onOpenPlayer: (Long, Long?) -> Unit,
    /** 设置页的「收货信息」：页面注册在根图，需由这里向上透传 */
    onOpenShippingAddress: () -> Unit,
    /** 阿星助手：全屏页注册在根图，课程上下文一并带过去 */
    onOpenAxing: (Long, String) -> Unit,
    /**
     * 退出登录：必须由根 NavHost 处理。
     * 内层 navController 的图里没有登录页，用它 navigate(LOGIN) 会直接抛异常。
     */
    onLoggedOut: () -> Unit
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route
    // video 带 focusId 参数后实际 route 是 "video?focusId=123"，精确匹配 "video" 会失败，
    // 导致底栏不显示、像全屏页一样退不出去；改成前缀匹配。
    val showBar = Routes.barRoutes.any { currentRoute?.startsWith(it) == true }

    // 任务中心「去学习课程 / 去浏览帖子」：全屏任务页拿不到内层 NavController，
    // 通过 TaskCenterNavBus 回到主框架后再切到对应 Tab。
    // 短视频不再计分，所以「观看课程视频」落到首页课程 Tab，而不是短视频 Tab。
    val pendingTaskTarget by TaskCenterNavBus.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingTaskTarget) {
        val target = pendingTaskTarget ?: return@LaunchedEffect
        val route = when (target) {
            TaskCenterTarget.COURSE -> Routes.HOME
            TaskCenterTarget.COMMUNITY -> Routes.COMMUNITY
        }
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
        TaskCenterNavBus.consume()
    }

    Scaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = showBar,
                enter = slideInVertically { it },
                exit = slideOutVertically { it }
            ) {
                NavigationBar(
                    // 显式给底色：NavigationBar 默认取 surfaceContainer（带紫调的基线色）。
                    // 这里纯白底，选中态由每个 Tab 自己的 ink / wash 决定
                    containerColor = BottomNavContainer,
                    contentColor = BottomNavUnselected,
                    // 不写死高度、也不清空 windowInsets，交给 Material3 自动叠加 navigationBars 安全区，
                    // 手势条 / 三键导航 / 不同屏幕比例下都不会压住文字。
                ) {
                    BottomNavItem.entries.forEach { item ->
                        // 同样按前缀匹配：video?focusId=123 也要高亮「视频」tab
                        val selected = currentDestination?.hierarchy?.any { it.route?.startsWith(item.route) == true } == true
                        // 每个 Tab 一个色对：选中用该 Tab 的墨色 + 同色系淡垫，深浅模式自动切换
                        val (ink, wash) = when (item) {
                            BottomNavItem.HOME -> TabHomeInk to TabHomeWash
                            BottomNavItem.VIDEO -> TabVideoInk to TabVideoWash
                            BottomNavItem.COMMUNITY -> TabCommunityInk to TabCommunityWash
                            BottomNavItem.PROFILE -> TabProfileInk to TabProfileWash
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                            // 每个 Tab 一个色对：选中用该 Tab 的墨色 + 同色系淡垫。
                            // 不共用主色蓝 —— 那会让四个 Tab 选中时长得一样，也压不住奶油底。
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ink,
                                selectedTextColor = ink,
                                indicatorColor = wash,
                                unselectedIconColor = BottomNavUnselected,
                                unselectedTextColor = BottomNavUnselected
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(innerPadding)
        ) {
            // ---------------- 4 个 Tab ----------------
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenSearch = { navController.navigate(Routes.search()) },
                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                    onOpenCourse = { navController.navigate(Routes.courseDetail(it)) },
                    onOpenAxing = { onOpenAxing(0L, "") },
                    onOpenCart = { navController.navigate(Routes.COURSE_CART) }
                )
            }

            composable(
                route = "${Routes.VIDEO}?focusId={focusId}",
                arguments = listOf(navArgument("focusId") {
                    type = NavType.StringType
                    defaultValue = "0"
                    nullable = true
                })
            ) { backStack ->
                val focusId = backStack.arguments?.getString("focusId")?.toLongOrNull() ?: 0L
                val videoViewModel: com.github.learningplatform.ui.video.VideoViewModel = hiltViewModel()
                LaunchedEffect(focusId) {
                    if (focusId > 0L) videoViewModel.setFocus(focusId)
                }
                VideoScreen(
                    onOpenPlayer = onOpenPlayer,
                    // 评论头像上拉框：进入作者文章 / 课程或完整主页
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) },
                    onOpenCourse = { navController.navigate(Routes.courseDetail(it)) },
                    onOpenFullProfile = { navController.navigate(Routes.blogHome(it)) }
                )
            }

            composable(Routes.COMMUNITY) {
                CommunityScreen(
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) },
                    onOpenPublish = { navController.navigate(Routes.ARTICLE_PUBLISH) },
                    // 社区搜索只搜文章（type=1），课程首页搜索只搜课程（默认 type=2）
                    onOpenSearch = { navController.navigate(Routes.search(type = 1)) },
                    onOpenTopics = { navController.navigate(Routes.TOPIC_SQUARE) }
                )
            }

            composable(Routes.PROFILE) {
                ProfileScreen(
                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATIONS) },
                    onOpenCheckin = onOpenCheckin,
                    onOpenFollowing = { navController.navigate(Routes.FOLLOWING) },
                    onOpenFans = { navController.navigate(Routes.FANS) },
                    onOpenCommunityProfile = { navController.navigate(Routes.blogHome(0L, self = true)) },
                    onOpenMyCourses = { navController.navigate(Routes.MY_COURSES) },
                    onOpenMyOrders = { navController.navigate(Routes.MY_ORDERS) },
                    onOpenStudyStats = { navController.navigate(Routes.STUDY_STATS) },
                    onOpenHistory = { navController.navigate(Routes.WATCH_HISTORY) },
                    onOpenFavorites = { navController.navigate(Routes.MY_FAVORITES) },
                    onOpenLikes = { navController.navigate(Routes.MY_LIKES) },
                    onOpenNotes = { navController.navigate(Routes.NOTES) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onLoggedOut = onLoggedOut
                )
            }

            // ---------------- 课程 ----------------
            composable(
                route = Routes.COURSE_DETAIL,
                arguments = listOf(navArgument("courseId") { type = NavType.LongType })
            ) { entry ->
                CourseDetailScreen(
                    courseId = entry.arguments?.getLong("courseId") ?: 0L,
                    onBack = { navController.popBackStack() },
                    onOpenPlayer = onOpenPlayer,
                    onOpenAxing = onOpenAxing,
                    // 发布者卡片 → 他人主页（本人则按 self 进自己的主页）
                    onOpenPublisher = { userId, self ->
                        navController.navigate(Routes.blogHome(userId, self))
                    },
                    onOpenCart = { navController.navigate(Routes.COURSE_CART) }
                )
            }

            composable(Routes.COURSE_CART) {
                CourseCartScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCourse = { courseId -> navController.navigate(Routes.courseDetail(courseId)) },
                    onCheckout = { courseIds ->
                        navController.navigate(Routes.courseCheckout(courseIds))
                    }
                )
            }

            composable(
                route = Routes.COURSE_CHECKOUT,
                arguments = listOf(
                    navArgument("courseIds") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val courseIds = entry.arguments
                    ?.getString("courseIds")
                    .orEmpty()
                    .split(",")
                    .mapNotNull { it.trim().toLongOrNull() }
                    .filter { it > 0 }
                    .distinct()
                CourseCheckoutScreen(
                    courseIds = courseIds,
                    onBack = { navController.popBackStack() },
                    onOpenCourse = { courseId -> navController.navigate(Routes.courseDetail(courseId)) },
                    onOpenOrders = {
                        navController.navigate(Routes.MY_ORDERS) {
                            // 支付完成后已购课程会被移出购物车，回退时不要停在空购物车
                            popUpTo(Routes.COURSE_CART) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(
                route = Routes.SEARCH,
                arguments = listOf(
                    navArgument("keyword") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("type") {
                        type = NavType.IntType
                        defaultValue = 2
                    }
                )
            ) { entry ->
                SearchScreen(
                    initialKeyword = entry.arguments?.getString("keyword").orEmpty(),
                    initialType = entry.arguments?.getInt("type") ?: 2,
                    onBack = { navController.popBackStack() },
                    onOpenCourse = { navController.navigate(Routes.courseDetail(it)) },
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) }
                )
            }

            // ---------------- 社区 ----------------
            composable(
                route = Routes.ARTICLE_DETAIL,
                arguments = listOf(navArgument("articleId") { type = NavType.LongType })
            ) { entry ->
                ArticleDetailScreen(
                    articleId = entry.arguments?.getLong("articleId") ?: 0L,
                    onBack = { navController.popBackStack() },
                    onOpenAuthor = { navController.navigate(Routes.blogHome(it)) },
                    onOpenTag = { navController.navigate(Routes.tagArticles(it)) },
                    onEdit = { navController.navigate(Routes.articleEdit(it)) },
                    // 评论区头像上拉框：进入该用户的文章 / 课程或完整主页
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) },
                    onOpenCourse = { navController.navigate(Routes.courseDetail(it)) },
                    onOpenFullProfile = { navController.navigate(Routes.blogHome(it)) }
                )
            }

            composable(Routes.ARTICLE_PUBLISH) {
                ArticleEditScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            // 编辑已有文章：详情页 / 我的发布 / 我的主页都从这里进
            composable(
                route = Routes.ARTICLE_EDIT,
                arguments = listOf(navArgument("articleId") { type = NavType.LongType })
            ) { entry ->
                ArticleEditScreen(
                    articleId = entry.arguments?.getLong("articleId") ?: 0L,
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            // 我的发布：后端 /post/myList 已实现，这里接上页面（状态筛选在客户端做）
            composable(Routes.MY_ARTICLES) {
                MyArticlesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) },
                    onPublish = { navController.navigate(Routes.ARTICLE_PUBLISH) },
                    onEditArticle = { navController.navigate(Routes.articleEdit(it)) }
                )
            }

            composable(
                route = Routes.TAG_ARTICLES,
                arguments = listOf(navArgument("tagId") { type = NavType.LongType })
            ) { entry ->
                TagArticlesScreen(
                    tagId = entry.arguments?.getLong("tagId") ?: 0L,
                    onBack = { navController.popBackStack() },
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) }
                )
            }

            composable(Routes.TOPIC_SQUARE) {
                TopicSquareScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTopic = { navController.navigate(Routes.tagArticles(it)) }
                )
            }

            composable(
                route = Routes.BLOG_HOME,
                arguments = listOf(navArgument("userId") { type = NavType.LongType })
            ) { entry ->
                BlogHomeScreen(
                    userId = entry.arguments?.getLong("userId") ?: 0L,
                    onBack = { navController.popBackStack() },
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) }
                )
            }

            // ---------------- 我的 ----------------
            composable(Routes.EDIT_PROFILE) {
                EditProfileScreen(
                    onBack = { navController.popBackStack() },
                    onSaved = { navController.popBackStack() }
                )
            }

            composable(Routes.MY_COURSES) {
                MyCoursesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCourse = { navController.navigate(Routes.courseDetail(it)) }
                )
            }

            // 我的订单：课程订单 + 积分兑换（都走后端，按当前登录用户过滤）
            composable(Routes.MY_ORDERS) {
                MyOrdersScreen(
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.STUDY_STATS) {
                StudyStatsScreen(
                    onBack = { navController.popBackStack() },
                    // 课程统一进课程详情页（与首页 / 我的课程一致），再从详情页选小节播放
                    onOpenCourse = { courseId -> navController.navigate(Routes.courseDetail(courseId)) },
                    // 阅读数据点进去看「读过哪些文章」：观看历史默认落文章 tab
                    onOpenReadingHistory = { navController.navigate(Routes.watchHistory(1)) },
                    onOpenNotes = { navController.navigate(Routes.NOTES) }
                )
            }

            composable(Routes.MY_FAVORITES) {
                FavoritesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTarget = { type, id ->
                        when (type) {
                            1 -> navController.navigate(Routes.articleDetail(id))
                            // 从收藏列表带 id 进短视频：压栈 video 时弹掉收藏列表这层，
                            // 否则 video?focusId 会被 tab 切换的 saveState 当成 video tab state，
                            // 导致点底栏「我的」切不回个人主页。返回键从 video 回到 profile。
                            3 -> navController.navigate(Routes.video(id)) {
                                launchSingleTop = true
                                popUpTo(Routes.HOME) { inclusive = false }
                            }
                            else -> navController.navigate(Routes.courseDetail(id))
                        }
                    }
                )
            }

            composable(Routes.MY_LIKES) {
                LikesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTarget = { type, id ->
                        when (type) {
                            1 -> navController.navigate(Routes.articleDetail(id))
                            3 -> navController.navigate(Routes.video(id)) {
                                launchSingleTop = true
                                popUpTo(Routes.HOME) { inclusive = false }
                            }
                            else -> navController.navigate(Routes.courseDetail(id))
                        }
                    }
                )
            }

            composable(
                route = Routes.WATCH_HISTORY_PATTERN,
                arguments = listOf(
                    navArgument("targetType") {
                        type = NavType.IntType
                        defaultValue = 2
                    }
                )
            ) {
                WatchHistoryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenTarget = { type, id ->
                        when (type) {
                            1 -> navController.navigate(Routes.articleDetail(id))
                            3 -> navController.navigate(Routes.video(id)) {
                                launchSingleTop = true
                                popUpTo(Routes.HOME) { inclusive = false }
                            }
                            else -> navController.navigate(Routes.courseDetail(id))
                        }
                    }
                )
            }

            composable(Routes.NOTES) {
                NotesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenNote = { navController.navigate(Routes.noteDetail(it)) }
                )
            }

            composable(
                route = Routes.NOTE_DETAIL,
                arguments = listOf(navArgument("noteId") { type = NavType.LongType })
            ) { entry ->
                NoteDetailScreen(
                    noteId = entry.arguments?.getLong("noteId") ?: 0L,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenChangePassword = { navController.navigate(Routes.CHANGE_PASSWORD) },
                    onOpenShippingAddress = onOpenShippingAddress,
                    onOpenAgreement = { type -> navController.navigate(Routes.agreement(type)) },
                    onLoggedOut = onLoggedOut
                )
            }

            composable(
                route = Routes.AGREEMENT,
                arguments = listOf(navArgument("type") { type = NavType.StringType })
            ) { entry ->
                AgreementScreen(
                    agreementType = entry.arguments?.getString("type").orEmpty(),
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Routes.CHANGE_PASSWORD) {
                ChangePasswordScreen(
                    onBack = { navController.popBackStack() },
                    // 改密成功后后端已吊销全部 Token，必须回根图的登录页
                    onDone = onLoggedOut
                )
            }

            composable(Routes.NOTIFICATIONS) {
                NotificationsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenCourse = { courseId, lessonId ->
                        com.github.learningplatform.ui.course.LessonHighlightBus.highlightLessonId = lessonId
                        navController.navigate(Routes.courseDetail(courseId))
                    },
                    onOpenArticle = { articleId, commentId ->
                        com.github.learningplatform.ui.article.CommentHighlightBus.highlightCommentId = commentId
                        navController.navigate(Routes.articleDetail(articleId))
                    },
                    onOpenVideo = { videoId, commentId ->
                        com.github.learningplatform.ui.video.VideoCommentHighlightBus.highlightCommentId = commentId
                        navController.navigate(Routes.video(focusId = videoId)) {
                            launchSingleTop = true
                            popUpTo(Routes.HOME) { inclusive = false }
                        }
                    },
                    onOpenUser = { userId -> navController.navigate(Routes.blogHome(userId)) }
                )
            }

            composable(Routes.FOLLOWING) {
                FollowingScreen(
                    onBack = { navController.popBackStack() },
                    onOpenUser = { userId -> navController.navigate(Routes.blogHome(userId)) }
                )
            }

            composable(Routes.FANS) {
                FansScreen(
                    onBack = { navController.popBackStack() },
                    onOpenUser = { userId -> navController.navigate(Routes.blogHome(userId)) }
                )
            }

            composable(
                route = Routes.BLOG_HOME + "?self={self}",
                arguments = listOf(
                    navArgument("userId") { type = NavType.LongType },
                    navArgument("self") {
                        type = NavType.BoolType
                        defaultValue = false
                    }
                )
            ) { backStack ->
                val userId = backStack.arguments?.getLong("userId") ?: 0L
                val isSelf = backStack.arguments?.getBoolean("self") ?: false
                CommunityProfileScreen(
                    userId = userId,
                    onBack = { navController.popBackStack() },
                    onOpenArticle = { navController.navigate(Routes.articleDetail(it)) },
                    onOpenCourse = { navController.navigate(Routes.courseDetail(it)) },
                    isSelf = isSelf,
                    onEdit = { navController.navigate(Routes.EDIT_PROFILE) },
                    onOpenMyArticles = { navController.navigate(Routes.MY_ARTICLES) },
                    onEditArticle = { navController.navigate(Routes.articleEdit(it)) }
                )
            }
        }
    }
}

/** 找回密码成功后，经 SavedStateHandle 把手机号带回登录页 */
private const val RESET_PHONE_KEY = "reset_phone"
