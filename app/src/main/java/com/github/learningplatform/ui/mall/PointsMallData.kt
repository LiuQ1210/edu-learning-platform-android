package com.github.learningplatform.ui.mall

import androidx.compose.ui.graphics.Color
import com.github.learningplatform.data.remote.dto.ShopProductDto

/**
 * 积分商城展示模型与本地筛选档位。
 *
 * 商品数据全部来自后端 `GET /api/v1/shop/product/list`（见 [ShopProductDto.toMallPrize]），
 * 客户端只保留档位筛选、缺省配色等展示规则，不再内置奖品样例。
 */

/** 积分档位筛选 */
data class MallPriceRange(
    val label: String,
    val min: Int,
    val max: Int
) {
    fun contains(points: Int): Boolean = points in min..max
}

/** 商城奖品（后端商品映射后的展示模型） */
data class MallPrize(
    val id: String,
    val title: String,
    val categoryKey: String,
    val categoryLabel: String,
    /** 所需积分 */
    val points: Int,
    /** 参考原价；优惠券类可以为空 */
    val originalPrice: String?,
    /** 占位图（没有商品图时用 emoji） */
    val emoji: String,
    /** 角标：热门 / 新品 / 限量 / 超值 */
    val tag: String?,
    /** 商品图地址（后端 coverUrl，为空时用渐变 + emoji 占位） */
    val coverUrl: String = "",
    /** 商品库存（后端 stock，0 表示兑完） */
    val stock: Int = 0,
    /** 商品图占位渐变色 */
    val visualStart: Color,
    val visualEnd: Color
)

val mallPriceRanges: List<MallPriceRange> = listOf(
    MallPriceRange("全部", 0, Int.MAX_VALUE),
    MallPriceRange("1000 以下", 0, 999),
    MallPriceRange("1000-2000", 1000, 2000),
    MallPriceRange("2000 以上", 2001, Int.MAX_VALUE)
)

/** 后端商品无 emoji / 原价 / 角标 / 渐变字段，统一用这套占位色兜底 */
internal val MallPlaceholderStart = Color(0xFFE3ECFF)
internal val MallPlaceholderEnd = Color(0xFFF7FAFF)

/** 后端商品 DTO → 商城展示模型 */
internal fun ShopProductDto.toMallPrize(): MallPrize = MallPrize(
    id = productId.toString(),
    title = productName,
    categoryKey = categoryId.toString(),
    categoryLabel = categoryName,
    points = pointsPrice,
    originalPrice = null,
    emoji = "",
    tag = null,
    coverUrl = coverUrl,
    stock = stock,
    visualStart = MallPlaceholderStart,
    visualEnd = MallPlaceholderEnd
)
