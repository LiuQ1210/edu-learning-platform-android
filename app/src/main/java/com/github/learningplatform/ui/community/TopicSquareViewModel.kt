package com.github.learningplatform.ui.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.learningplatform.data.remote.dto.ArticleTagDto
import com.github.learningplatform.data.repository.ArticleRepository
import com.github.learningplatform.ui.readableMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TopicSquareUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val topics: List<ArticleTagDto> = emptyList()
)

/** 话题广场：一次拉取前 50 个话题（后端按文章数倒序） */
@HiltViewModel
class TopicSquareViewModel @Inject constructor(
    private val articleRepository: ArticleRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TopicSquareUiState())
    val uiState: StateFlow<TopicSquareUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            try {
                val topics = articleRepository.getTags()
                _uiState.value = TopicSquareUiState(isLoading = false, topics = topics)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _uiState.value = TopicSquareUiState(
                    isLoading = false,
                    error = e.readableMessage()
                )
            }
        }
    }
}
