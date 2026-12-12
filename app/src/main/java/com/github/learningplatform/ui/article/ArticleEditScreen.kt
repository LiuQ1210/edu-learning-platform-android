package com.github.learningplatform.ui.article

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.github.learningplatform.ui.common.BackTopBar
import com.github.learningplatform.ui.common.ErrorState
import com.github.learningplatform.ui.common.LoadingState
import com.github.learningplatform.ui.nav.NavIcons
import com.github.learningplatform.ui.theme.Primary
import com.github.learningplatform.ui.theme.surfaceWashBrush
import com.github.learningplatform.ui.theme.pageGradientBrush
import com.github.learningplatform.ui.theme.Surface as SurfaceColor
import com.github.learningplatform.ui.theme.TextHint
import com.github.learningplatform.ui.theme.TextPrimary
import com.github.learningplatform.ui.theme.TextSecondary

/**
 * 文章编辑 / 发布（接口 7.3 新建、7.4 编辑；后端 `/post/add`、`/post/edit`）。
 *
 * [articleId] > 0 时走编辑：先拉 `/post/info` 回填标题、分类、话题与正文，
 * 保存时调用 `/post/edit`；普通用户保存后服务端会重新置为「待审核」。
 *
 * 不设置封面：列表/详情页的封面由后端下发（列表接口本来就允许空），
 * 发布/编辑时不传 coverUrl，交给服务端决定默认表现。
 *
 * 已知限制：content 字段是 HTML。这里用纯文本编辑 + 段落换行转换为 <p>，
 * 满足「能发出文章」的最小闭环；接入富文本编辑器时只需替换 [BodyEditor]。
 */
@Composable
fun ArticleEditScreen(
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
    /** > 0 表示编辑已有文章；不传表示新建 */
    articleId: Long? = null,
    viewModel: ArticleEditViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(articleId) { viewModel.init(articleId) }

    LaunchedEffect(uiState.message) {
        uiState.message?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(uiState.finished) {
        if (uiState.finished) {
            onSaved(uiState.savedArticleId ?: articleId ?: 0L)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            // 新建 / 编辑共用：编辑走 POST /post/edit，保存后重新进入审核
            BackTopBar(
                title = if (uiState.isEditing) "编辑文章" else "发布文章",
                onBack = onBack
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = { viewModel.submit() },
                        enabled = !uiState.submitting && uiState.canPublish,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(50),
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Primary)
                    ) {
                        Text(
                            when {
                                uiState.submitting && uiState.isEditing -> "保存中..."
                                uiState.submitting -> "提交中..."
                                uiState.isEditing -> "保存修改"
                                else -> "发布"
                            }
                        )
                    }
                }
            }
        }
    ) { padding ->
        val pageModifier = Modifier
            .padding(padding)
            .fillMaxSize()
            .background(pageGradientBrush(strong = true))
        if (uiState.isEditing && uiState.loading) {
            LoadingState(modifier = pageModifier)
        } else if (uiState.isEditing && uiState.loadError != null) {
            ErrorState(
                message = uiState.loadError.orEmpty(),
                modifier = pageModifier,
                onRetry = viewModel::retryLoad
            )
        } else {
        Column(
            modifier = pageModifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            if (uiState.isEditing) {
                Text(
                    text = "修改已发布文章后会重新进入审核，审核通过前不会对外公开。",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextHint
                )
                Spacer(Modifier.height(12.dp))
            }
            FieldLabel("标题")
            BasicTextField(
                value = uiState.title,
                onValueChange = viewModel::onTitleChange,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = TextPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(surfaceWashBrush())
                    .padding(14.dp),
                decorationBox = { inner ->
                    if (uiState.title.isEmpty()) {
                        Text("请输入标题", color = TextHint, style = MaterialTheme.typography.titleMedium)
                    }
                    inner()
                }
            )

            Spacer(Modifier.height(16.dp))
            FieldLabel("分类")
            if (uiState.categories.isEmpty()) {
                Text("暂无分类", color = TextHint, style = MaterialTheme.typography.bodySmall)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.categories, key = { it.first }) { (id, name) ->
                        val selected = uiState.categoryId == id
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) Primary else SurfaceColor,
                            modifier = Modifier.clickable { viewModel.selectCategory(id) }
                        ) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) Color.White else TextSecondary,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            FieldLabel("标签（最多选 5 个）")
            if (uiState.tags.isEmpty()) {
                Text("暂无标签", color = TextHint, style = MaterialTheme.typography.bodySmall)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.tags, key = { it.tagId }) { tag ->
                        val selected = tag.tagId in uiState.selectedTagIds
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) Primary.copy(alpha = 0.12f) else SurfaceColor,
                            modifier = Modifier.clickable { viewModel.toggleTag(tag.tagId) }
                        ) {
                            Text(
                                text = "#${tag.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) Primary else TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            // 正文：插图按钮放标题行右侧，选图后上传并在光标处插入 ![](url)
            val imagePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.GetContent()
            ) { uri -> uri?.let { viewModel.onImagePicked(it) } }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FieldLabel("正文")
                TextButton(
                    onClick = { imagePicker.launch("image/*") },
                    enabled = !uiState.imageUploading
                ) {
                    if (uiState.imageUploading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = Primary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "上传中…",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextHint
                        )
                    } else {
                        Text(
                            "插入图片",
                            style = MaterialTheme.typography.labelLarge,
                            color = Primary
                        )
                    }
                }
            }
            BodyEditor(
                value = uiState.content,
                onValueChange = viewModel::onContentChange,
                pendingInsert = uiState.pendingImageMarkdown,
                onInsertConsumed = viewModel::consumePendingImage
            )
            // 已插入的图片按顺序预览，跟详情页里正文图片的位置一一对应
            if (uiState.imageUrls.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(uiState.imageUrls) { url ->
                        AsyncImage(
                            model = url,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (uiState.imageUrls.isEmpty()) {
                    "${uiState.content.length} 字 · 空行分段"
                } else {
                    "${uiState.content.length} 字 · ${uiState.imageUrls.size} 张图 · 空行分段"
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextHint
            )
        }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = TextPrimary,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

@Composable
private fun BodyEditor(
    value: String,
    onValueChange: (String) -> Unit,
    pendingInsert: String?,
    onInsertConsumed: () -> Unit
) {
    // 用 TextFieldValue 才能知道光标位置，插图时才插得准；
    // 外部只传纯文本，这里自己维护选区
    var field by remember { mutableStateOf(TextFieldValue(value)) }

    // 正文被外部整体替换（编辑旧文章回填）时同步，用户正常输入不会触发
    LaunchedEffect(value) {
        if (value != field.text) {
            field = field.copy(text = value, selection = TextRange(value.length))
        }
    }

    // 图片上传完成：插到光标处，光标跟到片段末尾，方便继续往下写
    LaunchedEffect(pendingInsert) {
        val insert = pendingInsert ?: return@LaunchedEffect
        val start = field.selection.start
        val end = field.selection.end
        val newText = field.text.replaceRange(start, end, insert)
        field = field.copy(text = newText, selection = TextRange(start + insert.length))
        onValueChange(newText)
        onInsertConsumed()
    }

    BasicTextField(
        value = field,
        onValueChange = {
            field = it
            onValueChange(it.text)
        },
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextPrimary),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 240.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(surfaceWashBrush())
            .padding(14.dp),
        decorationBox = { inner ->
            if (field.text.isEmpty()) {
                Row {
                    Icon(
                        NavIcons.Edit,
                        contentDescription = null,
                        tint = TextHint,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .height(16.dp)
                            .width(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "在这里写正文，空行表示分段",
                        color = TextHint,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            inner()
        }
    )
}
