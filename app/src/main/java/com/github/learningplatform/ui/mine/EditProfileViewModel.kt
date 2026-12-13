package com.github.learningplatform.ui.mine

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.local.UserPreferences
import com.github.learningplatform.data.remote.dto.UpdateProfileRequest
import com.github.learningplatform.data.remote.dto.UploadScene
import com.github.learningplatform.data.repository.FileRepository
import com.github.learningplatform.data.repository.UserAvatarRepository
import com.github.learningplatform.data.repository.UserRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EditProfileUiState(
    val nickname: String = "",
    val avatar: String = "",
    val gender: Int = 0,
    val bio: String = "",
    val saving: Boolean = false,
    /** 头像上传中（选图后先传 /api/v1/upload 拿 url，再随资料保存） */
    val avatarUploading: Boolean = false,
    val saved: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class EditProfileViewModel @Inject constructor(
    private val userRepository: UserRepository,
    private val fileRepository: FileRepository,
    private val userPreferences: UserPreferences,
    private val userAvatarRepository: UserAvatarRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditProfileUiState())
    val uiState: StateFlow<EditProfileUiState> = _uiState.asStateFlow()

    private var loaded = false

    fun load() {
        if (loaded) return
        loaded = true
        viewModelScope.launch {
            try {
                val profile = userRepository.getProfile()
                _uiState.value = _uiState.value.copy(
                    nickname = profile.nickname.ifBlank { profile.username },
                    avatar = profile.avatar,
                    gender = profile.gender,
                    bio = profile.bio
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(message = e.readableMessage())
            }
        }
    }

    fun onNicknameChange(value: String) {
        _uiState.value = _uiState.value.copy(nickname = value)
    }

    /**
     * 相册选图：先把 content Uri 落缓存文件，上传到 `/api/v1/upload` 拿到服务端 url 后回写头像；
     * 真正落库发生在点「保存」时随资料表单一起提交。上传失败保留原头像并提示。
     */
    fun onAvatarPicked(uri: Uri) {
        if (_uiState.value.avatarUploading) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(avatarUploading = true, message = null)
            try {
                val file = fileRepository.uriToCacheFile(uri)
                val dto = fileRepository.upload(file, UploadScene.AVATAR)
                _uiState.value = _uiState.value.copy(avatarUploading = false, avatar = dto.url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(avatarUploading = false, message = e.readableMessage())
            }
        }
    }

    fun onGenderChange(value: Int) {
        _uiState.value = _uiState.value.copy(gender = value)
    }

    fun onBioChange(value: String) {
        _uiState.value = _uiState.value.copy(bio = value)
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null)
    }

    fun save() {
        val state = _uiState.value
        if (state.saving || state.avatarUploading) return
        if (state.nickname.isBlank()) {
            _uiState.value = state.copy(message = "昵称不能为空")
            return
        }
        viewModelScope.launch {
            _uiState.value = state.copy(saving = true)
            try {
                userRepository.updateProfile(
                    UpdateProfileRequest(
                        nickname = state.nickname,
                        avatar = state.avatar.ifBlank { null },
                        gender = state.gender,
                        bio = state.bio.ifBlank { null }
                    )
                )
                // 同步本地缓存昵称/头像，个人主页与社区主页首屏都直接用最新资料。
                // 只有持久化登录（记住我）才回写：否则 saveLoginInfo 会写入
                // 「有 userId、没有 token」的脏登录态，冷启动时被误判为已登录，
                // 随后所有鉴权接口 401（个人主页最先暴露）。
                val persistedToken = userPreferences.getToken()
                if (persistedToken.isNotBlank()) {
                    userPreferences.saveLoginInfo(
                        token = persistedToken,
                        userId = userPreferences.userId.first(),
                        userName = state.nickname,
                        phone = userPreferences.phone.first(),
                        avatar = state.avatar,
                        nickname = state.nickname
                    )
                }
                // 评论区头像走 UserAvatarRepository 缓存，换头像后要让它失效
                userAvatarRepository.invalidate(
                    userPreferences.currentUserId().toLongOrNull() ?: 0L
                )
                _uiState.value = _uiState.value.copy(
                    saving = false,
                    saved = true,
                    message = "已保存"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = _uiState.value.copy(saving = false, message = e.readableMessage())
            }
        }
    }
}
