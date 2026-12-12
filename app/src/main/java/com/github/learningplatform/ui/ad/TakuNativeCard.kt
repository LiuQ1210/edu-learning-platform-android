package com.github.learningplatform.ui.ad

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.anythink.core.api.ATAdInfo
import com.anythink.core.api.IATThirdPartyMaterial
import com.anythink.nativead.api.ATNativeAdView
import com.anythink.nativead.api.ATNativeEventListener
import com.anythink.nativead.api.ATNativeImageView
import com.anythink.nativead.api.ATNativePrepareInfo
import com.anythink.nativead.api.NativeAd
import com.github.learningplatform.data.ad.TakuAds

/**
 * 信息流里的原生广告卡片（首页轮播下方、社区列表内）。
 *
 * 改成「库存 + 预取」模式，解决之前「要下拉刷新才出现」的问题：
 *  - 旧实现：请求写在卡片的 DisposableEffect 里，卡片只有进视口才被组合，
 *    用户滑到广告位才开始请求（1~3 秒空窗）；离开视口又会 cancel 在途请求，白跑。
 *  - 新实现：页面层进来就 [TakuAds.prefetchNative] 预取；卡片只负责「取库存 + 渲染」，
 *    取走后立刻补下一条。滑到广告位时素材已经在了，感知是秒出。
 *
 * 加载中显示等高骨架，避免列表在广告到达时跳动；无填充/失败则整块不占位。
 */
@Composable
fun TakuNativeAdCard(
    placementId: String,
    heightDp: Int = 96,
    modifier: Modifier = Modifier
) {
    if (placementId.isBlank()) return

    val context = LocalContext.current
    var handle by remember(placementId) { mutableStateOf<TakuAds.NativeAdHandle?>(null) }
    var retried by remember(placementId) { mutableStateOf(false) }
    val state = TakuAds.nativeStateOf(placementId)

    // 兜底预取：页面层通常已经调过，这里保证「卡片被组合时一定有一次请求在跑」。
    // 幂等，已有库存/正在加载时直接返回。
    LaunchedEffect(placementId, heightDp) {
        TakuAds.prefetchNative(context, placementId, heightDp)
    }

    // 失败后重试一次（TakuAds 内部还有次数上限与 60s 冷却，不会无限打请求）。
    LaunchedEffect(state, placementId) {
        if (state == TakuAds.NativeLoadState.FAILED && !retried) {
            retried = true
            kotlinx.coroutines.delay(5_000)
            TakuAds.prefetchNative(context, placementId, heightDp)
        }
    }

    // 库存就绪 → 取走渲染，并立即补一条，下次进入页面直接命中。
    LaunchedEffect(state, placementId) {
        if (handle == null && state == TakuAds.NativeLoadState.READY) {
            handle = TakuAds.takeNative(placementId)
            TakuAds.prefetchNative(context, placementId, heightDp)
        }
    }

    DisposableEffect(placementId) {
        onDispose {
            handle?.destroy()
            handle = null
        }
    }

    val current = handle
    when {
        current != null -> NativeAdCardView(current.ad, placementId, heightDp, modifier)
        state == TakuAds.NativeLoadState.LOADING -> NativeAdSkeleton(heightDp, modifier)
        // 无填充 / 失败：整块不占位，避免留白和列表跳动
        else -> Unit
    }
}

/**
 * 加载中的骨架。
 *
 * 高度按「图片区 + 文本区」估算（heightDp + 96dp），和真实卡片略有出入，
 * 但比「先空着、广告到了再撑开」的跳动要好。真实卡片渲染后由它接管。
 */
@Composable
private fun NativeAdSkeleton(heightDp: Int, modifier: Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height((heightDp + 96).dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF4F5F7))
    )
}

@Composable
private fun NativeAdCardView(ad: NativeAd, placementId: String, heightDp: Int, modifier: Modifier) {
    val context = LocalContext.current
    val adView = remember(ad, heightDp) { createCardView(context, ad, placementId, heightDp) }

    DisposableEffect(ad) {
        onDispose { (adView as? ATNativeAdView)?.destory() }
    }

    AndroidView(factory = { adView }, modifier = modifier.fillMaxWidth())
}

private fun createCardView(
    context: Context,
    ad: NativeAd,
    placementId: String,
    heightDp: Int
): View {
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (value * density).toInt()

    val material = ad.adMaterial as? IATThirdPartyMaterial

    val badge = TextView(context).apply {
        text = "广告"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        setTextColor(0xFF8A94A6.toInt())
        setPadding(dp(6), dp(2), dp(6), dp(2))
        background = GradientDrawable().apply {
            cornerRadius = dp(4).toFloat()
            setColor(0xFFF2F4F7.toInt())
        }
    }

    val mainImage = ATNativeImageView(context).apply {
        scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        material?.mainImageUrl?.takeIf { it.isNotBlank() }?.let { setImage(it) }
    }

    val title = TextView(context).apply {
        text = material?.title.orEmpty()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(0xFF1A1A1A.toInt())
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    val desc = TextView(context).apply {
        val text = material?.descriptionText.orEmpty()
        this.text = text
        visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setTextColor(0xFF7A8699.toInt())
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    val cta = TextView(context).apply {
        text = material?.callToActionText?.takeIf { it.isNotBlank() } ?: "查看详情"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setTextColor(0xFFFFFFFF.toInt())
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(6), dp(16), dp(6))
        background = GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            setColor(0xFF3677EF.toInt())
        }
    }

    val ctaRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
        addView(cta, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(10))
        background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(0xFFFFFFFF.toInt())
            setStroke(dp(1), 0xFFECECEC.toInt())
        }
        addView(badge, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(
            mainImage,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp))
                .apply { topMargin = dp(6) },
        )
        addView(
            title,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) },
        )
        addView(
            desc,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(2) },
        )
        addView(
            ctaRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) },
        )
    }

    val adView = ATNativeAdView(context).apply {
        addView(root, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    ad.setNativeEventListener(object : ATNativeEventListener {
        override fun onAdImpressed(view: ATNativeAdView, adInfo: ATAdInfo?) {
            TakuAds.log("原生曝光[$placementId]")
        }

        override fun onAdClicked(view: ATNativeAdView, adInfo: ATAdInfo?) {
            TakuAds.log("原生被点击[$placementId]")
        }

        override fun onAdVideoStart(view: ATNativeAdView) = Unit

        override fun onAdVideoEnd(view: ATNativeAdView) = Unit

        override fun onAdVideoProgress(view: ATNativeAdView, progress: Int) = Unit
    })

    // 先渲染（把素材挂进容器），再 prepare（绑定可点击区域/曝光统计）
    ad.renderAdContainer(adView, root)

    val prepareInfo = ATNativePrepareInfo().apply {
        parentView = root
        titleView = title
        descView = desc
        mainImageView = mainImage
        ctaView = cta
    }
    ad.prepare(adView, prepareInfo)

    return adView
}
