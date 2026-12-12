package com.github.learningplatform.data.repository

/**
 * 协议正文兜底与占位符替换。
 *
 * 后端协议正文由运营后台维护，历史上模板里留了「【平台名称】」「【运营主体名称】」
 * 这类占位符。客户端展示前统一替换成真实主体与生效日期，避免测试 / 上线时把
 * 占位符直接露给用户；后端正文为空时也给出一份可读的本地兜底文案。
 */
object AgreementContent {

    private const val USER_AGREEMENT = "user_agreement"
    private const val PRIVACY_POLICY = "privacy_policy"
    private const val ABOUT_US = "about_us"

    const val PLATFORM_NAME = "智能广告基座学习平台"
    const val OPERATOR_NAME = "贵州慧科未来科技有限公司"
    const val EFFECTIVE_DATE = "2026年12月1日"

    private val placeholders = listOf(
        "【平台名称】" to PLATFORM_NAME,
        "【运营主体名称】" to OPERATOR_NAME,
        "【运营主体】" to OPERATOR_NAME,
        "【公司名称】" to OPERATOR_NAME,
        "【生效日期】" to EFFECTIVE_DATE,
        "【更新日期】" to EFFECTIVE_DATE,
        "【生效时间】" to EFFECTIVE_DATE,
        // 后端模板把日期写成了整段占位文案（【YYYY年MM月DD日】），
        // 只替换「【生效日期】」这类键名匹配不到，页面会直接露出模板占位。
        "【YYYY年MM月DD日】" to EFFECTIVE_DATE,
        "[YYYY年MM月DD日]" to EFFECTIVE_DATE,
        // 兼容模板里误用半角方括号的情况
        "[平台名称]" to PLATFORM_NAME,
        "[运营主体名称]" to OPERATOR_NAME,
        "[公司名称]" to OPERATOR_NAME,
        "[生效日期]" to EFFECTIVE_DATE,
        "[更新日期]" to EFFECTIVE_DATE
    )

    fun replacePlaceholders(raw: String): String {
        var text = raw
        placeholders.forEach { (from, to) -> text = text.replace(from, to) }
        return text
    }

    /** 正文为空或替换后仍为空时使用的本地兜底 HTML */
    fun fallbackHtml(agreementType: String): String = when (agreementType) {
        USER_AGREEMENT -> wrap(
            """
            <h2>用户协议</h2>
            <p>欢迎使用${PLATFORM_NAME}。本协议由${OPERATOR_NAME}（以下简称“我们”）与您共同订立。
            在注册、登录或使用本平台服务前，请您仔细阅读并充分理解本协议全部内容。</p>

            <h3>一、账号与注册</h3>
            <p>1. 您应使用真实、有效的手机号注册账号，并妥善保管账号及密码。</p>
            <p>2. 因您主动泄露、出借账号或保管不善造成的损失，由您自行承担。</p>
            <p>3. 如发现账号被他人使用或存在安全风险，请立即通过本协议末尾的方式联系我们。</p>

            <h3>二、服务内容</h3>
            <p>1. 平台提供课程学习、短视频、社区交流、学习记录等功能，具体以实际提供的服务为准。</p>
            <p>2. 平台内容仅供您个人学习使用，未经权利人书面许可，不得复制、转售、商用或二次分发。</p>
            <p>3. 我们可能根据运营需要调整课程与功能，涉及您重要权益的变更会提前通知。</p>

            <h3>三、用户行为规范</h3>
            <p>您不得发布违法违规、侵犯他人权益、虚假广告或干扰平台正常运营的内容。
            对违反规范的内容与账号，我们有权依法依约采取删除、限制功能、封禁等措施。</p>

            <h3>四、知识产权</h3>
            <p>平台及平台内的课程、视频、图文、商标、界面设计等知识产权归${OPERATOR_NAME}或相应权利人所有。</p>

            <h3>五、免责与责任限制</h3>
            <p>因不可抗力、网络故障、第三方服务异常等非我们可控原因导致服务中断的，
            我们会尽力恢复，但在法律允许范围内不承担由此产生的间接损失。</p>

            <h3>六、协议更新与联系方式</h3>
            <p>本协议更新后会在平台内公布，继续使用即视为接受更新内容。
            运营主体：${OPERATOR_NAME}；平台名称：${PLATFORM_NAME}。</p>
            <p>生效日期：${EFFECTIVE_DATE}</p>
            """.trimIndent()
        )

        PRIVACY_POLICY -> wrap(
            """
            <h2>隐私政策</h2>
            <p>${OPERATOR_NAME}（以下简称“我们”）深知个人信息对您的重要性，并会依照
            《中华人民共和国个人信息保护法》等法律法规处理您的个人信息。</p>

            <h3>一、我们收集的信息</h3>
            <p>1. 账号信息：手机号、用户名、昵称、头像等您主动填写的信息。</p>
            <p>2. 学习信息：课程观看记录、学习进度、收藏、点赞、评论、笔记等。</p>
            <p>3. 设备与日志信息：设备型号、操作系统版本、网络状态、崩溃日志等，
            用于保障服务稳定与安全。</p>
            <p>4. 广告相关信息：为实现广告展示与效果统计，我们可能收集设备标识符、
            网络状态等信息。广告 SDK 仅在您同意本政策后初始化。</p>

            <h3>二、我们如何使用信息</h3>
            <p>用于账号登录与安全校验、记录学习进度、改进内容推荐、提供社区互动、
            处理订单与售后、排查故障以及履行法律法规要求的义务。</p>

            <h3>三、信息共享与委托处理</h3>
            <p>我们不会向第三方出售您的个人信息。仅在以下情形共享或委托处理：
            获得您的单独同意；为提供支付、短信、云存储、广告等服务而委托合作方处理；
            法律法规或监管部门要求。</p>

            <h3>四、信息的存储与保护</h3>
            <p>您的个人信息存储在中华人民共和国境内。我们采取加密传输、访问控制、
            权限隔离等措施保护信息安全，并仅在实现目的所必需的期限内保留。</p>

            <h3>五、您的权利</h3>
            <p>您有权访问、更正、删除您的个人信息，撤回同意，注销账号。
            您可以在「设置」中管理资料与缓存，或通过本政策末尾的方式联系我们。</p>

            <h3>六、未成年人保护</h3>
            <p>若您为未满十四周岁的未成年人，请在监护人陪同并同意后使用本平台。</p>

            <h3>七、政策更新与联系方式</h3>
            <p>本政策更新后会在平台内公布。运营主体：${OPERATOR_NAME}；
            平台名称：${PLATFORM_NAME}。</p>
            <p>生效日期：${EFFECTIVE_DATE}</p>
            """.trimIndent()
        )

        ABOUT_US -> wrap(
            """
            <h2>关于我们</h2>
            <p>${PLATFORM_NAME}由${OPERATOR_NAME}建设与运营。</p>
            <p>平台面向学习者提供课程学习、短视频、社区交流、学习记录与智能学习助手等服务，
            致力于用更清晰的内容组织与更顺畅的学习体验，帮助用户持续、高效地完成学习目标。</p>

            <h3>我们的理念</h3>
            <p>以学习者为中心，尊重知识产权与个人信息安全，持续打磨稳定、易用的学习产品。</p>

            <h3>联系我们</h3>
            <p>运营主体：${OPERATOR_NAME}</p>
            <p>平台名称：${PLATFORM_NAME}</p>
            <p>生效日期：${EFFECTIVE_DATE}</p>
            """.trimIndent()
        )

        else -> wrap("<h2>协议</h2><p>暂无内容。</p><p>生效日期：${EFFECTIVE_DATE}</p>")
    }

    fun titleOrDefault(agreementType: String, title: String): String =
        replacePlaceholders(title).ifBlank {
            when (agreementType) {
                USER_AGREEMENT -> "用户协议"
                PRIVACY_POLICY -> "隐私政策"
                ABOUT_US -> "关于我们"
                else -> "协议"
            }
        }

    private fun wrap(body: String): String =
        "<div class=\"agreement\">$body</div>"
}
