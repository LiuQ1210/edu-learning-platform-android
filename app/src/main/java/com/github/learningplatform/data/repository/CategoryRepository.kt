package com.github.learningplatform.data.repository

import com.github.learningplatform.core.network.int
import com.github.learningplatform.core.network.long
import com.github.learningplatform.core.network.okTable
import com.github.learningplatform.core.network.str
import com.github.learningplatform.data.local.CacheKeys
import com.github.learningplatform.data.local.CacheStore
import com.github.learningplatform.data.local.CacheTtl
import com.github.learningplatform.data.local.cachedList
import com.github.learningplatform.data.remote.CategoryApi
import com.github.learningplatform.data.remote.dto.CategoryNodeDto
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 类别仓库（对接后端 `/api/v1/category/list`）。
 *
 * 后端返回的是**平铺列表**，每项带 `parentId` / `level`，按
 * `level, order_num, category_id` 升序排列；课程类别现在最多三级：
 * 一级「信息技术」→ 二级「编程开发 / 数据与存储…」→ 三级「Java / MySQL…」。
 *
 * 客户端在这里把平铺列表还原成树，UI 只关心 `children`。
 * 课程列表的 `categoryId` 后端会按整棵子树匹配，所以点一级/二级
 * 都能查到其下所有三级分类的课程。
 *
 * 客户端内部沿用数字 type（1=文章 2=课程），这里转换成后端的 `article` / `course`。
 */
@Singleton
class CategoryRepository @Inject constructor(
    private val categoryApi: CategoryApi,
    private val cache: CacheStore
) {

    /**
     * 平铺列表，保留后端顺序；文章分类、编辑页选分类等只用到一层的场景走这里。
     */
    suspend fun getFlat(type: Int, forceRefresh: Boolean = false): List<CategoryNodeDto> {
        val categoryType = if (type == CATEGORY_TYPE_ARTICLE) "article" else "course"
        val key = CacheKeys.categoryTree(type)
        if (forceRefresh) {
            cache.remove(key)
        }
        return cache.cachedList<CategoryNodeDto>(
            key = key,
            ttlMillis = CacheTtl.CATEGORY_TREE
        ) {
            categoryApi.getCategories(categoryType).okTable().rows.map {
                CategoryNodeDto(
                    categoryId = it.long("categoryId"),
                    parentId = it.long("parentId"),
                    categoryName = it.str("categoryName"),
                    level = it.int("level", 1)
                )
            }
        }
    }

    /**
     * 多级树。一级节点为根，二、三级挂在 `children` 下。
     *
     * 注意：缓存里存的是平铺列表，树在读取时现拼，
     * 这样同一个缓存既能给首页的根节点，也能给分类页的完整层级。
     */
    suspend fun getTree(type: Int, forceRefresh: Boolean = false): List<CategoryNodeDto> =
        buildTree(getFlat(type, forceRefresh))

    private fun buildTree(flat: List<CategoryNodeDto>): List<CategoryNodeDto> {
        if (flat.isEmpty()) return emptyList()

        val ids = flat.mapTo(HashSet()) { it.categoryId }
        val childrenByParent = flat.groupBy { it.parentId }
        val visited = HashSet<Long>()

        fun build(node: CategoryNodeDto): CategoryNodeDto {
            // 防御脏数据里的环，避免递归栈溢出
            if (!visited.add(node.categoryId)) return node.copy(children = emptyList())
            val children = childrenByParent[node.categoryId].orEmpty()
                .filter { it.categoryId != node.categoryId }
                .map(::build)
            return node.copy(children = children)
        }

        // parentId=0 的是根；父节点不在当前结果里的孤儿也当根，避免整棵树消失
        return flat.filter { it.parentId == 0L || it.parentId !in ids }.map(::build)
    }

    private companion object {
        const val CATEGORY_TYPE_ARTICLE = 1
    }
}
