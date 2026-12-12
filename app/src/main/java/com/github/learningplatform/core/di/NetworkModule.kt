package com.github.learningplatform.core.di

import com.github.learningplatform.core.network.RetrofitClient
import com.github.learningplatform.data.remote.AgentApi
import com.github.learningplatform.data.remote.AgreementApi
import com.github.learningplatform.data.remote.AdApi
import com.github.learningplatform.data.remote.ArticleApi
import com.github.learningplatform.data.remote.AuthApi
import com.github.learningplatform.data.remote.BannerApi
import com.github.learningplatform.data.remote.CategoryApi
import com.github.learningplatform.data.remote.CheckinApi
import com.github.learningplatform.data.remote.CourseApi
import com.github.learningplatform.data.remote.FileApi
import com.github.learningplatform.data.remote.FollowApi
import com.github.learningplatform.data.remote.InteractionApi
import com.github.learningplatform.data.remote.NoteApi
import com.github.learningplatform.data.remote.NotificationApi
import com.github.learningplatform.data.remote.PointsApi
import com.github.learningplatform.data.remote.RatingApi
import com.github.learningplatform.data.remote.ReportApi
import com.github.learningplatform.data.remote.SearchApi
import com.github.learningplatform.data.remote.ShopApi
import com.github.learningplatform.data.remote.StudyApi
import com.github.learningplatform.data.remote.TopicApi
import com.github.learningplatform.data.remote.UserApi
import com.github.learningplatform.data.remote.VideoApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 按接口文档 v3.0 的模块划分提供 API */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides @Singleton
    fun provideAuthApi(client: RetrofitClient): AuthApi = client.create()

    @Provides @Singleton
    fun provideUserApi(client: RetrofitClient): UserApi = client.create()

    @Provides @Singleton
    fun provideCategoryApi(client: RetrofitClient): CategoryApi = client.create()

    @Provides @Singleton
    fun provideSearchApi(client: RetrofitClient): SearchApi = client.create()

    @Provides @Singleton
    fun provideCourseApi(client: RetrofitClient): CourseApi = client.create()

    /** 短视频列表 */
    @Provides @Singleton
    fun provideVideoApi(client: RetrofitClient): VideoApi = client.create()

    @Provides @Singleton
    fun provideArticleApi(client: RetrofitClient): ArticleApi = client.create()

    @Provides @Singleton
    fun provideInteractionApi(client: RetrofitClient): InteractionApi = client.create()

    @Provides @Singleton
    fun provideCheckinApi(client: RetrofitClient): CheckinApi = client.create()

    @Provides @Singleton
    fun provideNoteApi(client: RetrofitClient): NoteApi = client.create()

    /** 文件上传（v3.1 增补 15.1 / 15.2）*/
    @Provides @Singleton
    fun provideFileApi(client: RetrofitClient): FileApi = client.create()

    /** 评分 */
    @Provides @Singleton
    fun provideRatingApi(client: RetrofitClient): RatingApi = client.create()

    /** 通用评论 */
    @Provides @Singleton
    fun provideCommentApi(client: RetrofitClient): com.github.learningplatform.data.remote.CommentApi = client.create()

    /** 举报：原因字典 + 帖子/评论举报 */
    @Provides @Singleton
    fun provideReportApi(client: RetrofitClient): ReportApi = client.create()

    /** 关注 */
    @Provides @Singleton
    fun provideFollowApi(client: RetrofitClient): FollowApi = client.create()

    /** 通知 */
    @Provides @Singleton
    fun provideNotificationApi(client: RetrofitClient): NotificationApi = client.create()

    /** 广告配置（匿名接口，开屏/未登录也可用） */
    @Provides @Singleton
    fun provideAdApi(client: RetrofitClient): AdApi = client.create()

    /** 积分 */
    @Provides @Singleton
    fun providePointsApi(client: RetrofitClient): PointsApi = client.create()

    /** 学习数据（课程视频观看时长上报） */
    @Provides @Singleton
    fun provideStudyApi(client: RetrofitClient): StudyApi = client.create()

    /** 首页轮播图 */
    @Provides @Singleton
    fun provideBannerApi(client: RetrofitClient): BannerApi = client.create()

    /** 话题字典 / 话题详情 */
    @Provides @Singleton
    fun provideTopicApi(client: RetrofitClient): TopicApi = client.create()

    /** 积分商城：商品 / 分类 / 兑换 / 记录 / 地址 */
    @Provides @Singleton
    fun provideShopApi(client: RetrofitClient): ShopApi = client.create()

    /** 平台协议：用户协议 / 隐私政策 / 关于我们 */
    @Provides @Singleton
    fun provideAgreementApi(client: RetrofitClient): AgreementApi = client.create()

    /** 阿星智能体：问答 / 会话 / 异步任务（读超时单独放宽） */
    @Provides @Singleton
    fun provideAgentApi(client: RetrofitClient): AgentApi = client.createAgent()
}