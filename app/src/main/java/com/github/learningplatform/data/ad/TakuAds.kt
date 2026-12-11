package com.github.learningplatform.data.ad

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.anythink.core.api.ATAdConst
import com.anythink.core.api.ATAdInfo
import com.anythink.core.api.ATSDK
import com.anythink.core.api.ATSDKGlobalSetting
import com.anythink.core.api.ATUserDeviceInfo
import com.anythink.core.api.AdError
import com.anythink.nativead.api.ATNative
import com.anythink.nativead.api.ATNativeNetworkListener
import com.anythink.nativead.api.NativeAd
import com.anythink.rewardvideo.api.ATRewardVideoAd
import com.anythink.rewardvideo.api.ATRewardVideoListener
import com.anythink.splashad.api.ATSplashAd
import com.anythink.splashad.api.ATSplashAdExtraInfo
import com.anythink.splashad.api.ATSplashAdListener
import com.github.learningplatform.BuildConfig
import com.github.learningplatform.R
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Taku 聚合广告（当前只有酷盈 ADX）的接入点。
 *
 * 所有回调节点统一打 `TakuTest` 标签的日志，调试阶段直接看 Logcat 验证链路。
 */
object TakuAds {
    private const val TAG = "TakuTest"

    /** 服务端广告领分要求至少观看 15 秒，回调没带够时长时按这个值兜底 */
    private const val MIN_REWARD_SECONDS = 15

    /**
     * 供 UI 感知初始化状态：广告请求要等隐私同意、SDK 初始化完成后才能发起。
     * 用 Compose 状态承载，同意后相关页面会自动开始加载。
     */
    var initialized by mutableStateOf(false)
        private set

    /**
     * 当前生效的广告配置：启动时先用缓存/默认值，拉到后端配置后由
     * [com.github.learningplatform.data.repository.AdConfigRepository] 覆盖。
     */
    var config by mutableStateOf(AdConfig.defaults())
        private set

    /** 后端配置切换后同步运行时状态（主要处理激励视频 placement 变化） */
    fun applyConfig(newConfig: AdConfig) {
        val oldRewardPlacement = config.reward?.takuPlacementId
        config = newConfig
        // 广告位被下线/换了 placement 时，把旧库存释放掉，避免拿着一个已经不该展示的广告
        pruneNativeStock(newConfig.slots.values.map { it.takuPlacementId }.toSet())
        if (!initialized) return

        val newRewardPlacement = newConfig.reward?.takuPlacementId
        if (oldRewardPlacement != newRewardPlacement && rewardContinuation == null) {
            rewardAd?.destroyAd()
            rewardAd = null
            rewardReady = false
            rewardLoading = false
            rewardFailed = false
            if (newRewardPlacement != null) {
                appContext?.let { ensureRewardLoaded(it) }
            }
            log("广告配置更新，激励视频 placement：$oldRewardPlacement -> $newRewardPlacement")
        }
    }

    /** 是否配置了激励视频广告位；未配置时不插入广告入口页 */
    val rewardConfigured: Boolean get() = config.reward != null

    /** 激励视频是否已加载就绪，入口页据此启用「观看广告」按钮 */
    var rewardReady by mutableStateOf(false)
        private set

    var rewardLoading by mutableStateOf(false)
        private set

    var rewardFailed by mutableStateOf(false)
        private set

    private var rewardAd: ATRewardVideoAd? = null
    private var rewardContinuation: CancellableContinuation<RewardOutcome>? = null
    private var rewardShowId: String? = null
    private var rewardPlayStartAt = 0L

    /** 一次激励视频播放的结果；只有 [Completed] 可以领积分 */
    sealed interface RewardOutcome {
        data class Completed(val showId: String, val seconds: Int) : RewardOutcome

        /** 没看到发奖就关闭，不发积分 */
        data object ClosedEarly : RewardOutcome

        /** 广告还没加载好，调用方应提示稍后再试 */
        data object NotReady : RewardOutcome

        data object ShowFailed : RewardOutcome

        data object NotConfigured : RewardOutcome
    }

    private var appContext: Context? = null

    private var splashAd: ATSplashAd? = null

    /** 本次开屏加载的结果：true=可展示，false=无填充/超时。重复调用复用同一个实例 */
    private var splashResult: CompletableDeferred<Boolean>? = null

    private var splashOnFinished: (() -> Unit)? = null

    fun init(context: Context) {
        if (initialized) return
        val appContext = context.applicationContext
        this.appContext = appContext
        ATSDK.init(appContext, BuildConfig.TAKU_APP_ID, BuildConfig.TAKU_APP_KEY)
        ATSDK.start()
        // 关闭摇一摇互动：避免用户晃手机被误判为点击而跳到广告落地页。
        // 正常点击广告仍然由 SDK 处理，不影响广告点击计费。
        ATSDKGlobalSetting.setShakeControl(
            ATSDKGlobalSetting.SHAKE_TYPE.FORBID_ALL,
            emptyList(),
        )
        initialized = true
        log("SDK 初始化完成，版本 ${ATSDK.getSDKVersionName()}；已关闭摇一摇")

        if (BuildConfig.DEBUG) {
            ATSDK.setNetworkLogDebug(true)
            provideFallbackOaid(appContext)
        }

        // 激励视频：任务中心和短视频广告入口都会用，提前加载减少点击后的等待
        if (config.reward != null) ensureRewardLoaded(appContext)
    }

    /**
     * 模拟器没有 OAID，Taku ADX 的 S2S HeadBidding 会以 "Invalid Android OAID" 拒单，
     * 这里用 AndroidID 派生一个稳定伪值兜底。真机自带 OAID，不覆盖。
     */
    private fun provideFallbackOaid(context: Context) {
        if (!isEmulator()) return
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID,
        )
        if (androidId.isNullOrEmpty()) return
        val fakeOaid = UUID.nameUUIDFromBytes(androidId.toByteArray()).toString()
        ATSDK.setATUserDeviceInfo(ATUserDeviceInfo().apply { devOaid = fakeOaid })
        log("检测到模拟器，注入兜底 OAID=$fakeOaid")
    }

    private fun isEmulator(): Boolean =
        Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.contains("emulator") ||
            Build.HARDWARE.contains("goldfish") ||
            Build.HARDWARE.contains("ranchu")

    /** 原生广告的加载状态，UI 据此决定「骨架 / 广告 / 不占位」。 */
    enum class NativeLoadState { IDLE, LOADING, READY, FAILED }

    /**
     * 已加载好的原生广告句柄。
     *
     * 为什么连 [ATNative] 一起持有：广告对象由 ATNative 持有，只留 NativeAd 的话
     * ATNative 可能被回收，销毁时机就丢了。统一在卡片离开组合时释放。
     */
    class NativeAdHandle internal constructor(
        val ad: NativeAd,
        private val owner: ATNative,
    ) {
        fun destroy() {
            runCatching { ad.destory() }
            runCatching { owner.destroyAd() }
        }
    }

    private val nativeLock = Any()
    private val nativeStock = HashMap<String, Pair<NativeAdHandle, Long>>()
    private val nativeAttempts = HashMap<String, Int>()
    private val nativeLastFailAt = HashMap<String, Long>()
    private val nativeStates = mutableStateMapOf<String, NativeLoadState>()

    /** 库存有效期：超过后广告可能已失效，直接丢弃重拉 */
    private const val NATIVE_STOCK_TTL_MS = 20 * 60 * 1000L

    /** 单个广告位连续失败上限；超过后进入冷却，避免一直打请求 */
    private const val NATIVE_MAX_ATTEMPTS = 3
    private const val NATIVE_RETRY_COOLDOWN_MS = 60 * 1000L

    fun nativeStateOf(placementId: String): NativeLoadState =
        nativeStates[placementId] ?: NativeLoadState.IDLE

    /** dp 版本预取，页面层直接调用 */
    fun prefetchNative(context: Context, placementId: String, heightDp: Int) {
        val dm = context.resources.displayMetrics
        prefetchNative(context, placementId, dm.widthPixels, (heightDp * dm.density).toInt())
    }

    /**
     * 预取一条原生广告放进库存（幂等）。
     *
     * 为什么不在卡片里直接请求：卡片只有进视口才会被组合，社区页广告位在第 4 条之后，
     * 用户滑到那儿才开始请求，必然等 1~3 秒。页面一进来就预取，滑到时直接命中库存，
     * 感知是「秒出」。
     *
     * 一条原生广告只能挂一个视图，所以库存按 placementId 只留一条，被 [takeNative] 消费后
     * 再由调用方补货。
     */
    fun prefetchNative(context: Context, placementId: String, widthPx: Int, heightPx: Int) {
        if (placementId.isBlank()) return

        synchronized(nativeLock) {
            if (nativeStock.containsKey(placementId)) return
            if (nativeStates[placementId] == NativeLoadState.LOADING) return

            val attempts = nativeAttempts[placementId] ?: 0
            if (attempts >= NATIVE_MAX_ATTEMPTS) {
                val lastFail = nativeLastFailAt[placementId] ?: 0L
                if (SystemClock.elapsedRealtime() - lastFail < NATIVE_RETRY_COOLDOWN_MS) return
                nativeAttempts[placementId] = 0
            }
            nativeAttempts[placementId] = (nativeAttempts[placementId] ?: 0) + 1
            nativeStates[placementId] = NativeLoadState.LOADING
        }

        val appContext = context.applicationContext
        var atNative: ATNative? = null
        atNative = ATNative(
            appContext,
            placementId,
            object : ATNativeNetworkListener {
                override fun onNativeAdLoaded() {
                    val ad = atNative?.getNativeAd()
                    if (ad == null) {
                        log("原生加载成功但广告对象为空[$placementId]")
                        markNativeFailed(placementId)
                        return
                    }
                    synchronized(nativeLock) {
                        nativeStock[placementId] =
                            NativeAdHandle(ad, atNative!!) to SystemClock.elapsedRealtime()
                        nativeAttempts[placementId] = 0
                        nativeStates[placementId] = NativeLoadState.READY
                    }
                    log("原生就绪[$placementId]")
                }

                override fun onNativeAdLoadFail(error: AdError?) {
                    markNativeFailed(placementId)
                    log("原生加载失败[$placementId] code=${error?.code} desc=${error?.desc}")
                }
            },
        )
        atNative.setLocalExtra(
            mapOf(
                ATAdConst.KEY.AD_WIDTH to widthPx,
                ATAdConst.KEY.AD_HEIGHT to heightPx,
            ),
        )
        atNative.makeAdRequest()
        log("已请求加载原生[$placementId] size=${widthPx}x$heightPx")
    }

    private fun markNativeFailed(placementId: String) {
        synchronized(nativeLock) {
            nativeLastFailAt[placementId] = SystemClock.elapsedRealtime()
            nativeStates[placementId] = NativeLoadState.FAILED
        }
    }

    /**
     * 丢弃不再属于当前配置的库存。
     *
     * 场景：运营把某个广告位关掉或换了 placement。旧广告对象还留在 stock 里，
     * 既占内存，又可能在下次进入页面时被取出来展示一个「本不该出现」的广告。
     */
    private fun pruneNativeStock(validPlacementIds: Set<String>) {
        synchronized(nativeLock) {
            val iterator = nativeStock.entries.iterator()
            while (iterator.hasNext()) {
                val (placementId, entry) = iterator.next()
                if (placementId !in validPlacementIds) {
                    entry.first.destroy()
                    iterator.remove()
                    nativeStates[placementId] = NativeLoadState.IDLE
                    log("广告位已下线，释放原生库存[$placementId]")
                }
            }
        }
    }

    /**
     * 取走库存（消费即移除）。
     *
     * 过期或已失效的丢掉并返回 null，调用方随后会重新预取。
     */
    fun takeNative(placementId: String): NativeAdHandle? {
        synchronized(nativeLock) {
            val entry = nativeStock.remove(placementId) ?: return null
            val (candidate, createdAt) = entry
            val expired = SystemClock.elapsedRealtime() - createdAt > NATIVE_STOCK_TTL_MS
            if (expired || !candidate.ad.isValid) {
                candidate.destroy()
                nativeStates[placementId] = NativeLoadState.IDLE
                log("原生库存已过期/失效，丢弃[$placementId]")
                return null
            }
            nativeStates[placementId] = NativeLoadState.IDLE
            return candidate
        }
    }

    // ------------------------------------------------------------------ 激励视频

    /**
     * 预加载激励视频；加载中或已有库存时直接返回。
     *
     * 激励视频必须由用户点击触发，这里只负责备好库存，不会自动弹出。
     */
    fun ensureRewardLoaded(context: Context) {
        val rewardSlot = config.reward ?: return
        val placementId = rewardSlot.takuPlacementId
        if (placementId.isBlank()) return

        // 已有库存且仍可展示时直接复用。
        // 不能只看 rewardAd != null：广告过期/被消费后对象还在，但 isAdReady() 已经是 false，
        // 这时直接 return 会永远换不了新库存（表现为按钮一直“加载中”或一直 NotReady）。
        val current = rewardAd
        if (current != null) {
            if (runCatching { current.isAdReady() }.getOrDefault(false)) {
                rewardReady = true
                return
            }
            // 对象已创建、loaded 回调还没回来：正在加载，不要重复请求
            if (rewardLoading) return
            rewardAd = null
            rewardReady = false
            runCatching { current.destroyAd() }
            log("激励视频库存已失效，重新加载")
        }
        if (rewardLoading) return

        val appContext = context.applicationContext
        rewardLoading = true
        rewardReady = false
        rewardFailed = false

        val ad = ATRewardVideoAd(appContext, placementId)
        ad.setAdListener(object : ATRewardVideoListener {
            override fun onRewardedVideoAdLoaded() {
                if (rewardAd !== ad) return
                rewardLoading = false
                rewardReady = true
                rewardFailed = false
                log("激励视频加载成功")
            }

            override fun onRewardedVideoAdFailed(error: AdError?) {
                if (rewardAd !== ad) return
                rewardLoading = false
                rewardReady = false
                rewardFailed = true
                rewardAd = null
                ad.destroyAd()
                log("激励视频加载失败 code=${error?.code} desc=${error?.desc}")
            }

            override fun onRewardedVideoAdPlayStart(adInfo: ATAdInfo?) {
                if (rewardAd !== ad) return
                rewardPlayStartAt = SystemClock.elapsedRealtime()
                log("激励视频开始播放")
            }

            override fun onRewardedVideoAdPlayEnd(adInfo: ATAdInfo?) {
                if (rewardAd !== ad) return
                log("激励视频播放结束")
            }

            override fun onRewardedVideoAdPlayFailed(error: AdError?, adInfo: ATAdInfo?) {
                if (rewardAd !== ad) return
                log("激励视频播放失败 code=${error?.code} desc=${error?.desc}")
                finishReward(RewardOutcome.ShowFailed)
            }

            override fun onRewardedVideoAdClosed(adInfo: ATAdInfo?) {
                if (rewardAd !== ad) return
                val showId = rewardShowId
                rewardShowId = null
                val outcome = if (showId != null) {
                    val elapsed = ((SystemClock.elapsedRealtime() - rewardPlayStartAt) / 1000).toInt()
                    RewardOutcome.Completed(showId, elapsed.coerceAtLeast(MIN_REWARD_SECONDS))
                } else {
                    RewardOutcome.ClosedEarly
                }
                log("激励视频关闭 rewarded=${showId != null}")
                finishReward(outcome)
            }

            override fun onRewardedVideoAdPlayClicked(adInfo: ATAdInfo?) {
                if (rewardAd !== ad) return
                log("激励视频被点击")
            }

            override fun onReward(adInfo: ATAdInfo?) {
                if (rewardAd !== ad) return
                // showId 每条广告唯一，直接作为服务端的去重标识
                rewardShowId = adInfo?.getShowId()
                    ?.takeIf { it.isNotBlank() }
                    ?.take(64)
                    ?: UUID.randomUUID().toString()
                log("激励视频发奖回调 showId=$rewardShowId")
            }
        })
        rewardAd = ad
        ad.load()
        log("已请求加载激励视频 placement=$placementId")
    }

    /**
     * 展示激励视频并挂起等待结果。
     *
     * 只有 SDK 回调 onReward 才算完成；中途关闭返回 [RewardOutcome.ClosedEarly]，
     * 调用方不能据此发积分。
     */
    suspend fun playReward(activity: Activity): RewardOutcome {
        if (!rewardConfigured) return RewardOutcome.NotConfigured

        val ad = rewardAd
        if (ad == null || !ad.isAdReady()) {
            ensureRewardLoaded(activity)
            return RewardOutcome.NotReady
        }

        rewardShowId = null
        rewardPlayStartAt = SystemClock.elapsedRealtime()
        return suspendCancellableCoroutine { continuation ->
            rewardContinuation = continuation
            continuation.invokeOnCancellation {
                if (rewardContinuation === continuation) rewardContinuation = null
            }
            try {
                ad.show(activity)
            } catch (e: Throwable) {
                log("激励视频展示异常: ${e.message}")
                rewardContinuation = null
                rewardReady = false
                rewardAd = null
                ad.destroyAd()
                ensureRewardLoaded(activity)
                if (continuation.isActive) continuation.resume(RewardOutcome.ShowFailed)
            }
        }
    }

    /** 收尾：先回传结果，再销毁本次广告并补一条新的库存 */
    private fun finishReward(outcome: RewardOutcome) {
        val continuation = rewardContinuation
        rewardContinuation = null
        rewardShowId = null
        rewardReady = false
        rewardAd?.destroyAd()
        rewardAd = null
        appContext?.let { ensureRewardLoaded(it) }
        if (continuation?.isActive == true) continuation.resume(outcome)
    }

    /**
     * 预加载开屏。启动页展示期间并行调用，返回的 Deferred 在「加载成功 / 无填充 / 超时」时结算，
     * 调用方据此决定是展示广告还是直接进首页，避免出现「先到首页、再弹出广告」。
     */
    fun loadSplash(context: Context): Deferred<Boolean> {
        splashResult?.let { return it }
        val result = CompletableDeferred<Boolean>()
        splashResult = result

        val splashSlot = config.splash
        if (splashSlot == null || splashSlot.takuPlacementId.isBlank()) {
            log("未配置/已停用开屏广告位，跳过")
            result.complete(false)
            return result
        }
        val placementId = splashSlot.takuPlacementId
        if (splashAd != null) {
            result.complete(true)
            return result
        }

        val appContext = context.applicationContext
        val ad = ATSplashAd(
            appContext,
            placementId,
            object : ATSplashAdListener {
                override fun onAdLoaded(isTimeout: Boolean) {
                    log("开屏加载成功 timeout=$isTimeout")
                    result.complete(true)
                }

                override fun onAdLoadTimeout() {
                    log("开屏加载超时")
                    result.complete(false)
                }

                override fun onNoAdError(error: AdError?) {
                    log("开屏加载失败 code=${error?.code} desc=${error?.desc}")
                    result.complete(false)
                }

                override fun onAdShow(adInfo: ATAdInfo?) {
                    log("开屏展示")
                }

                override fun onAdClick(adInfo: ATAdInfo?) {
                    log("开屏被点击")
                }

                override fun onAdDismiss(adInfo: ATAdInfo?, extraInfo: ATSplashAdExtraInfo?) {
                    log("开屏关闭 dismissType=${extraInfo?.dismissType}")
                    finishSplash()
                }
            },
        )
        // 部分模板会读取这两个值在广告底部画品牌区；客户端另有兜底品牌条
        ad.setLocalExtra(
            mapOf(
                ATAdConst.KEY.APP_LOGO_ID to R.drawable.brand_mark,
                ATAdConst.KEY.APP_NAME to appContext.getString(R.string.app_name),
            ),
        )
        splashAd = ad
        ad.loadAd()
        log("已请求加载开屏 placement=$placementId")
        return result
    }

    /** 在 [container] 内展示已就绪的开屏；关闭、广告失败或未就绪都会回调一次 [onFinished]。 */
    fun showSplash(activity: Activity, container: ViewGroup, onFinished: () -> Unit = {}) {
        val ad = splashAd
        if (ad == null || !ad.isAdReady()) {
            log("showSplash 跳过：ready=${ad?.isAdReady()}")
            onFinished()
            return
        }
        splashOnFinished = onFinished
        log("showSplash 调用 show")
        ad.show(activity, container)
    }

    /** 广告关闭后收尾：先回调再销毁，避免调用方在回调里重复 release */
    private fun finishSplash() {
        val callback = splashOnFinished
        splashOnFinished = null
        releaseSplash()
        callback?.invoke()
    }

    fun releaseSplash() {
        splashAd?.onDestory()
        splashAd = null
        splashResult = null
        splashOnFinished = null
    }

    internal fun log(message: String) {
        Timber.tag(TAG).d(message)
    }
}

/** 从 Compose 的 LocalContext 里找出承载广告的 Activity */
internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
