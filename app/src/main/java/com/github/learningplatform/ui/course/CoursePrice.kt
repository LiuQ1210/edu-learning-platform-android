package com.github.learningplatform.ui.course

import com.github.learningplatform.data.remote.dto.CourseDetailDto
import com.github.learningplatform.data.remote.dto.CourseDto
import java.math.BigDecimal
import java.math.RoundingMode

// ---------------------------------------------------------------------------
// 课程价格：一律取后端 learning_course.price / is_free
//
// 之前这里是按 courseId 写死的映射表（202→69、203→79…），后端其实已经下发
// price 与 isFree，导致详情页显示的价格和后端下单金额对不上（比如真下单价是 0，
// 页面却显示 ¥69，点了购买被后端回「免费课程请直接加入」）。现在统一按后端字段判定：
//   isFree = 1 或 price <= 0  → 免费（返回 null）
//   否则                        → 一口价 price
// ---------------------------------------------------------------------------

/** 是否免费课程：后端标记免费，或价格不大于 0（都按免费处理） */
fun isFreeCourse(price: Double, isFree: Boolean): Boolean = isFree || price <= 0.0

/** 返回课程一口价；null 表示免费 */
fun coursePriceOf(price: Double, isFree: Boolean): Double? =
    if (isFreeCourse(price, isFree)) null else price

fun coursePriceOf(course: CourseDto): Double? = coursePriceOf(course.price, course.isFree == 1)

fun coursePriceOf(detail: CourseDetailDto): Double? = coursePriceOf(detail.price, detail.isFree == 1)

/** 整数价不带小数（69），最多保留两位小数（49.9 / 99.99），避免 99.99 被四舍五入成 100.0 */
fun formatCoursePrice(price: Double): String =
    BigDecimal.valueOf(price)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
