package com.example.ui.attachments

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest

private val ArticleBgDark = Color(0xFF141519)
private val ArticleCardDark = Color(0xFF1E1F25)
private val ArticleAccent = Color(0xFF9E7BFF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticleAttachmentTab(
    onBack: () -> Unit,
    onSendArticle: (ArticleDraftPayload) -> Unit,
    modifier: Modifier = Modifier,
    sheetState: AttachmentSheetUiState? = null,
    aiViewModel: ArticleAiViewModel = viewModel()
) {
    val context = LocalContext.current
    val expandProgress = sheetState?.expandProgress ?: 1f
    val topSafeInsetDp = sheetState?.topSafeInsetDp ?: 0.dp
    val bottomOverlayInsetDp = sheetState?.bottomCarouselInsetDp ?: 78.dp
    val partialDragHandlePadding = (14f * (1f - expandProgress)).dp

    var draft by remember { mutableStateOf(ArticleDraftPayload()) }
    val undoStack = remember { mutableStateListOf<ArticleDraftPayload>() }
    val redoStack = remember { mutableStateListOf<ArticleDraftPayload>() }

    fun pushDraftUpdate(next: ArticleDraftPayload, recordHistory: Boolean = true) {
        if (recordHistory && next != draft) {
            if (undoStack.size >= 40) undoStack.removeAt(0)
            undoStack.add(draft)
            redoStack.clear()
        }
        draft = next
    }

    var focusedBlockIndex by remember { mutableIntStateOf(0) }
    var showFormatBar by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showListMenu by remember { mutableStateOf(false) }
    var showMediaAttachMenu by remember { mutableStateOf(false) }
    var editingLatexBlockId by remember { mutableStateOf<String?>(null) }
    var showAiDialog by remember { mutableStateOf(false) }

    val aiUiState by aiViewModel.uiState.collectAsStateWithLifecycle()

    val visualMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(6)
    ) { uris ->
        if (uris.isNotEmpty()) {
            val newMediaBlocks = uris.map { uri ->
                val info = AttachmentMediaRepository.inspectPickedUri(context, uri)
                val kind = if (info.mimeType.startsWith("video/")) "video" else "photo"
                ArticleBlock.MediaBlock(
                    mediaKind = kind,
                    uri = uri.toString(),
                    title = info.name,
                    mimeType = info.mimeType,
                    sizeBytes = info.sizeBytes
                )
            }
            pushDraftUpdate(draft.copy(blocks = draft.blocks + newMediaBlocks))
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val newFileBlocks = uris.map { uri ->
                val info = AttachmentMediaRepository.inspectPickedUri(context, uri)
                val kind = when {
                    info.mimeType.startsWith("video/") -> "video"
                    info.mimeType.startsWith("image/") -> "photo"
                    else -> "file"
                }
                ArticleBlock.MediaBlock(
                    mediaKind = kind,
                    uri = uri.toString(),
                    title = info.name,
                    mimeType = info.mimeType,
                    sizeBytes = info.sizeBytes
                )
            }
            pushDraftUpdate(draft.copy(blocks = draft.blocks + newFileBlocks))
        }
    }

    if (showAiDialog) {
        ArticleAiGeneratorSheet(
            aiUiState = aiUiState,
            onDismiss = {
                aiViewModel.reset()
                showAiDialog = false
            },
            onGenerate = { instruction ->
                aiViewModel.generateArticleSection(
                    instruction = instruction,
                    articleTitle = draft.title.ifBlank { draft.subtitle },
                    existingText = draft.buildPlainTextSummary()
                )
            },
            onInsertResult = { generatedText ->
                val targetBlock = ArticleBlock.Paragraph(text = generatedText.trim())
                val updated = if (draft.blocks.size == 1 &&
                    draft.blocks.first() is ArticleBlock.Paragraph &&
                    (draft.blocks.first() as ArticleBlock.Paragraph).text.isBlank()
                ) {
                    draft.copy(blocks = listOf(targetBlock))
                } else {
                    draft.copy(blocks = draft.blocks + targetBlock)
                }
                pushDraftUpdate(updated)
                aiViewModel.reset()
                showAiDialog = false
            }
        )
    }

    editingLatexBlockId?.let { targetId ->
        val existingBlock = draft.blocks.filterIsInstance<ArticleBlock.LatexBlock>().find { it.id == targetId }
        LatexFormulaEditorSheet(
            initialFormula = existingBlock?.formula.orEmpty(),
            onDismiss = { editingLatexBlockId = null },
            onConfirm = { formula ->
                val updatedBlocks = if (existingBlock != null) {
                    draft.blocks.map { if (it.id == targetId) existingBlock.copy(formula = formula) else it }
                } else {
                    draft.blocks + ArticleBlock.LatexBlock(formula = formula)
                }
                pushDraftUpdate(draft.copy(blocks = updatedBlocks))
                editingLatexBlockId = null
            }
        )
    }

    val hasContent = draft.title.isNotBlank() ||
        draft.subtitle.isNotBlank() ||
        draft.blocks.any { b ->
            when (b) {
                is ArticleBlock.Paragraph -> b.text.isNotBlank()
                is ArticleBlock.Heading -> b.text.isNotBlank()
                is ArticleBlock.ListBlock -> b.items.any { it.isNotBlank() }
                is ArticleBlock.TableBlock -> b.rows.flatten().any { it.isNotBlank() }
                is ArticleBlock.LatexBlock -> b.formula.isNotBlank()
                is ArticleBlock.MediaBlock -> true
            }
        }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ArticleBgDark)
            .then(sheetState?.contentNestedScrollModifier ?: Modifier)
            .testTag("article_attachment_tab")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar: Back + "Статья" + Undo / Redo Pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topSafeInsetDp + partialDragHandlePadding + 6.dp, start = 12.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = CircleShape,
                        color = ArticleCardDark,
                        modifier = Modifier
                            .size(40.dp)
                            .clickable(onClick = onBack)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("Статья", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ArticleCardDark,
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                if (undoStack.isNotEmpty()) {
                                    redoStack.add(draft)
                                    draft = undoStack.removeAt(undoStack.lastIndex)
                                }
                            },
                            enabled = undoStack.isNotEmpty(),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Отменить",
                                tint = if (undoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    undoStack.add(draft)
                                    draft = redoStack.removeAt(redoStack.lastIndex)
                                }
                            },
                            enabled = redoStack.isNotEmpty(),
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Redo,
                                contentDescription = "Повторить",
                                tint = if (redoStack.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.3f),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }

            // Document Content Editor
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = bottomOverlayInsetDp + 110.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (draft.title.isEmpty()) {
                            Text("Название", color = Color.White.copy(alpha = 0.35f), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                        BasicTextField(
                            value = draft.title,
                            onValueChange = { pushDraftUpdate(draft.copy(title = it)) },
                            textStyle = TextStyle(color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold),
                            cursorBrush = SolidColor(ArticleAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("article_title_input")
                        )
                    }
                }

                item {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (draft.subtitle.isEmpty()) {
                            Text("Заголовок", color = Color.White.copy(alpha = 0.38f), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        }
                        BasicTextField(
                            value = draft.subtitle,
                            onValueChange = { pushDraftUpdate(draft.copy(subtitle = it)) },
                            textStyle = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = 17.sp, fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(ArticleAccent),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("article_subtitle_input")
                        )
                    }
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.08f),
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                itemsIndexed(draft.blocks, key = { _, b -> b.id }) { idx, block ->
                    ArticleBlockEditorItem(
                        block = block,
                        isFocused = idx == focusedBlockIndex,
                        onFocus = { focusedBlockIndex = idx },
                        onUpdate = { updatedBlock ->
                            val newList = draft.blocks.toMutableList()
                            newList[idx] = updatedBlock
                            pushDraftUpdate(draft.copy(blocks = newList))
                        },
                        onEditLatex = { editingLatexBlockId = block.id },
                        onDelete = {
                            if (draft.blocks.size > 1) {
                                val newList = draft.blocks.toMutableList()
                                newList.removeAt(idx)
                                pushDraftUpdate(draft.copy(blocks = newList))
                            }
                        }
                    )
                }
            }
        }

        // Bottom Floating Formatting / AI / Media Bar + Sheet Navigation Offset
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 10.dp, end = 10.dp, bottom = bottomOverlayInsetDp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Optional Emoji Quick Picker Strip
            AnimatedVisibility(visible = showEmojiBar) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF22232B),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        listOf("✨", "🔥", "📌", "💡", "🚀", "📊", "✅", "❤️", "⚡", "📎", "🎯", "🧠").forEach { emoji ->
                            Text(
                                text = emoji,
                                fontSize = 20.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val safeIdx = focusedBlockIndex.coerceIn(0, draft.blocks.lastIndex)
                                        val b = draft.blocks[safeIdx]
                                        val updated = when (b) {
                                            is ArticleBlock.Paragraph -> b.copy(text = b.text + emoji)
                                            is ArticleBlock.Heading -> b.copy(text = b.text + emoji)
                                            else -> ArticleBlock.Paragraph(text = emoji)
                                        }
                                        val list = draft.blocks.toMutableList()
                                        if (b is ArticleBlock.Paragraph || b is ArticleBlock.Heading) {
                                            list[safeIdx] = updated
                                        } else {
                                            list.add(updated)
                                        }
                                        pushDraftUpdate(draft.copy(blocks = list))
                                    }
                                    .padding(4.dp)
                            )
                        }
                    }
                }
            }

            // Optional Text Formatting Bar (Aa)
            AnimatedVisibility(visible = showFormatBar) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF22232B),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.08f))
                ) {
                    val safeIdx = focusedBlockIndex.coerceIn(0, draft.blocks.lastIndex)
                    val curPara = draft.blocks[safeIdx] as? ArticleBlock.Paragraph
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FormatToggleChip("B", active = curPara?.isBold == true) {
                            if (curPara != null) {
                                val list = draft.blocks.toMutableList()
                                list[safeIdx] = curPara.copy(isBold = !curPara.isBold)
                                pushDraftUpdate(draft.copy(blocks = list))
                            }
                        }
                        FormatToggleChip("I", active = curPara?.isItalic == true) {
                            if (curPara != null) {
                                val list = draft.blocks.toMutableList()
                                list[safeIdx] = curPara.copy(isItalic = !curPara.isItalic)
                                pushDraftUpdate(draft.copy(blocks = list))
                            }
                        }
                        FormatToggleChip("❝ Цитата", active = curPara?.isQuote == true) {
                            if (curPara != null) {
                                val list = draft.blocks.toMutableList()
                                list[safeIdx] = curPara.copy(isQuote = !curPara.isQuote)
                                pushDraftUpdate(draft.copy(blocks = list))
                            }
                        }
                        FormatToggleChip("H2 Заголовок", active = draft.blocks[safeIdx] is ArticleBlock.Heading) {
                            val list = draft.blocks.toMutableList()
                            list.add(ArticleBlock.Heading())
                            pushDraftUpdate(draft.copy(blocks = list))
                            focusedBlockIndex = list.lastIndex
                        }
                    }
                }
            }

            // Main Floating Toolbar matching Telegram Article Editor
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = Color(0xFF1F2028),
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // +Ai Button (Gemini)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ArticleAccent.copy(alpha = 0.2f),
                        modifier = Modifier
                            .clickable { showAiDialog = true }
                            .padding(horizontal = 2.dp)
                            .testTag("article_ai_button")
                    ) {
                        Text(
                            text = "+Ai",
                            color = ArticleAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }

                    IconButton(
                        onClick = { showEmojiBar = !showEmojiBar },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Filled.SentimentSatisfied,
                            contentDescription = "Эмодзи",
                            tint = if (showEmojiBar) ArticleAccent else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { showFormatBar = !showFormatBar },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Text(
                            "Aa",
                            color = if (showFormatBar) ArticleAccent else Color.White.copy(alpha = 0.9f),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // List type menu button
                    Box {
                        IconButton(
                            onClick = { showListMenu = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.FormatListBulleted,
                                contentDescription = "Список или блок",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showListMenu,
                            onDismissRequest = { showListMenu = false },
                            containerColor = Color(0xFF25262E)
                        ) {
                            ArticleListStyle.entries.forEach { style ->
                                DropdownMenuItem(
                                    text = { Text(style.label, color = Color.White) },
                                    onClick = {
                                        showListMenu = false
                                        val nextBlock = if (style == ArticleListStyle.NONE) {
                                            ArticleBlock.Paragraph()
                                        } else {
                                            ArticleBlock.ListBlock(style = style)
                                        }
                                        val list = draft.blocks + nextBlock
                                        pushDraftUpdate(draft.copy(blocks = list))
                                        focusedBlockIndex = list.lastIndex
                                    }
                                )
                            }
                        }
                    }

                    // Table 2x2+ Insert
                    IconButton(
                        onClick = {
                            val list = draft.blocks + ArticleBlock.TableBlock()
                            pushDraftUpdate(draft.copy(blocks = list))
                            focusedBlockIndex = list.lastIndex
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("article_add_table_button")
                    ) {
                        Icon(
                            Icons.Filled.TableChart,
                            contentDescription = "Вставить таблицу",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Sigma LaTeX Insert
                    IconButton(
                        onClick = {
                            val newLatex = ArticleBlock.LatexBlock(formula = "E = mc^2")
                            val list = draft.blocks + newLatex
                            pushDraftUpdate(draft.copy(blocks = list))
                            editingLatexBlockId = newLatex.id
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("article_add_latex_button")
                    ) {
                        Text(
                            "Σ",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Attach Photos, Videos or Files into Article
                    Box {
                        IconButton(
                            onClick = { showMediaAttachMenu = true },
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("article_attach_media_button")
                        ) {
                            Icon(
                                Icons.Filled.AttachFile,
                                contentDescription = "Прикрепить фото, видео или файл",
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showMediaAttachMenu,
                            onDismissRequest = { showMediaAttachMenu = false },
                            containerColor = Color(0xFF25262E)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Фото или видео", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = ArticleAccent) },
                                onClick = {
                                    showMediaAttachMenu = false
                                    visualMediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Файл или документ", color = Color.White) },
                                leadingIcon = { Icon(Icons.Filled.InsertDriveFile, contentDescription = null, tint = Color(0xFF3E95EA)) },
                                onClick = {
                                    showMediaAttachMenu = false
                                    documentPicker.launch(arrayOf("*/*"))
                                }
                            )
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    // Silent broadcast toggle icon + Purple Send Circle
                    IconButton(
                        onClick = {
                            pushDraftUpdate(draft.copy(isSilentBroadcast = !draft.isSilentBroadcast), recordHistory = false)
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (draft.isSilentBroadcast) Icons.Filled.Lock else Icons.Filled.Notifications,
                            contentDescription = "Тихая отправка",
                            tint = if (draft.isSilentBroadcast) ArticleAccent else Color.White.copy(alpha = 0.55f),
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (hasContent) ArticleAccent else ArticleAccent.copy(alpha = 0.35f),
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(enabled = hasContent) { onSendArticle(draft) }
                            .testTag("article_send_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Отправить статью",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatToggleChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (active) ArticleAccent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            color = if (active) ArticleAccent else Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ArticleBlockEditorItem(
    block: ArticleBlock,
    isFocused: Boolean,
    onFocus: () -> Unit,
    onUpdate: (ArticleBlock) -> Unit,
    onEditLatex: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    when (block) {
        is ArticleBlock.Paragraph -> {
            val containerColor = if (block.isQuote) Color(0xFF21222A) else Color.Transparent
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(containerColor)
                    .clickable(onClick = onFocus)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (block.isQuote) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(28.dp)
                            .background(ArticleAccent, RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Box(modifier = Modifier.weight(1f)) {
                    if (block.text.isEmpty()) {
                        Text("Текст статьи...", color = Color.White.copy(alpha = 0.35f), fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = block.text,
                        onValueChange = {
                            onFocus()
                            onUpdate(block.copy(text = it))
                        },
                        textStyle = TextStyle(
                            color = Color.White.copy(alpha = 0.94f),
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            fontWeight = if (block.isBold) FontWeight.Bold else FontWeight.Normal,
                            fontStyle = if (block.isItalic) FontStyle.Italic else FontStyle.Normal
                        ),
                        cursorBrush = SolidColor(ArticleAccent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        is ArticleBlock.Heading -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (block.text.isEmpty()) {
                        Text("Подзаголовок...", color = Color.White.copy(alpha = 0.38f), fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                    BasicTextField(
                        value = block.text,
                        onValueChange = {
                            onFocus()
                            onUpdate(block.copy(text = it))
                        },
                        textStyle = TextStyle(color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(ArticleAccent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Удалить блок", tint = Color.White.copy(alpha = 0.45f), modifier = Modifier.size(16.dp))
                }
            }
        }

        is ArticleBlock.ListBlock -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ArticleCardDark,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (block.style == ArticleListStyle.COLLAPSIBLE) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                IconButton(
                                    onClick = { onUpdate(block.copy(isCollapsed = !block.isCollapsed)) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        if (block.isCollapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                                        contentDescription = null,
                                        tint = ArticleAccent
                                    )
                                }
                                BasicTextField(
                                    value = block.collapsibleTitle,
                                    onValueChange = { onUpdate(block.copy(collapsibleTitle = it)) },
                                    textStyle = TextStyle(color = ArticleAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                    cursorBrush = SolidColor(ArticleAccent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        } else {
                            Text(block.style.label, color = ArticleAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(15.dp))
                        }
                    }

                    if (!block.isCollapsed || block.style != ArticleListStyle.COLLAPSIBLE) {
                        block.items.forEachIndexed { itemIdx, itemText ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                when (block.style) {
                                    ArticleListStyle.CHECKLIST -> {
                                        val isChecked = block.checkedIndices.contains(itemIdx)
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = {
                                                val nextSet = if (isChecked) block.checkedIndices - itemIdx else block.checkedIndices + itemIdx
                                                onUpdate(block.copy(checkedIndices = nextSet))
                                            },
                                            colors = CheckboxDefaults.colors(checkedColor = ArticleAccent, checkmarkColor = Color.White),
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    ArticleListStyle.NUMBERED -> {
                                        Text("${itemIdx + 1}.", color = ArticleAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                                    }
                                    else -> {
                                        Text("•", color = ArticleAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(18.dp))
                                    }
                                }
                                BasicTextField(
                                    value = itemText,
                                    onValueChange = { txt ->
                                        val nextItems = block.items.toMutableList()
                                        nextItems[itemIdx] = txt
                                        onUpdate(block.copy(items = nextItems))
                                    },
                                    textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                                    cursorBrush = SolidColor(ArticleAccent),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Text(
                            text = "+ Добавить пункт",
                            color = ArticleAccent,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clickable { onUpdate(block.copy(items = block.items + "")) }
                                .padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        is ArticleBlock.TableBlock -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ArticleCardDark,
                border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.1f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Таблица ${block.rows.size}×${block.rows.firstOrNull()?.size ?: 2}", color = ArticleAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "+ Строка",
                                color = ArticleAccent,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable {
                                    val cols = block.rows.firstOrNull()?.size ?: 2
                                    onUpdate(block.copy(rows = block.rows + listOf(List(cols) { "" })))
                                }
                            )
                            Text(
                                "+ Столбец",
                                color = ArticleAccent,
                                fontSize = 12.sp,
                                modifier = Modifier.clickable {
                                    onUpdate(block.copy(rows = block.rows.map { it + "" }))
                                }
                            )
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Удалить таблицу",
                                tint = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.size(16.dp).clickable(onClick = onDelete)
                            )
                        }
                    }

                    block.rows.forEachIndexed { rIdx, rowCells ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowCells.forEachIndexed { cIdx, cellText ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF282932))
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                ) {
                                    if (cellText.isEmpty()) {
                                        Text("Ячейка", color = Color.White.copy(alpha = 0.3f), fontSize = 12.sp)
                                    }
                                    BasicTextField(
                                        value = cellText,
                                        onValueChange = { valTxt ->
                                            val newRows = block.rows.mapIndexed { rr, row ->
                                                if (rr == rIdx) row.mapIndexed { cc, old -> if (cc == cIdx) valTxt else old } else row
                                            }
                                            onUpdate(block.copy(rows = newRows))
                                        },
                                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                                        cursorBrush = SolidColor(ArticleAccent),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        is ArticleBlock.LatexBlock -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF211F2D),
                border = BorderStroke(1.dp, ArticleAccent.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onEditLatex)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Σ", color = ArticleAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = block.formula.ifBlank { "Нажмите для ввода LaTeX формулы" },
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDelete, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        is ArticleBlock.MediaBlock -> {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ArticleCardDark,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (block.mediaKind == "photo" || block.mediaKind == "video") {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(Uri.parse(block.uri)).crossfade(true).build(),
                                contentDescription = block.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (block.mediaKind == "video") {
                                Icon(Icons.Filled.PlayCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF3E95EA)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.InsertDriveFile, contentDescription = null, tint = Color.White)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(block.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = when (block.mediaKind) {
                                "video" -> "Видео"
                                "photo" -> "Фото"
                                else -> "Файл"
                            } + if (block.sizeBytes > 0L) " • ${block.sizeBytes / 1024} KB" else "",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Убрать вложение", tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LatexFormulaEditorSheet(
    initialFormula: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var formula by remember(initialFormula) { mutableStateOf(initialFormula) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF191A20)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Формула LaTeX", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = formula,
                onValueChange = { formula = it },
                placeholder = { Text("\\sum_{i=1}^{n} x_i^2", color = Color.White.copy(alpha = 0.45f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = ArticleAccent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                    focusedContainerColor = Color(0xFF23242C),
                    unfocusedContainerColor = Color(0xFF23242C)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { onConfirm(formula.trim()) },
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ArticleAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Готово", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArticleAiGeneratorSheet(
    aiUiState: ArticleAiUiState,
    onDismiss: () -> Unit,
    onGenerate: (String) -> Unit,
    onInsertResult: (String) -> Unit
) {
    var instruction by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF191A20)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(ArticleAccent.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = ArticleAccent, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("Генерация текста", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }

            OutlinedTextField(
                value = instruction,
                onValueChange = { instruction = it },
                placeholder = { Text("Инструкция для ИИ...", color = Color.White.copy(alpha = 0.45f)) },
                maxLines = 4,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = ArticleAccent,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                    focusedContainerColor = Color(0xFF23242C),
                    unfocusedContainerColor = Color(0xFF23242C)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("article_ai_instruction_input")
            )

            when (aiUiState) {
                is ArticleAiUiState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = ArticleAccent, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Gemini формирует текст...", color = Color.White.copy(alpha = 0.75f), fontSize = 13.5.sp)
                    }
                }
                is ArticleAiUiState.Streaming -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF23242C),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)
                    ) {
                        Text(
                            text = aiUiState.text,
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 14.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is ArticleAiUiState.Success -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF23242C),
                        border = BorderStroke(1.dp, ArticleAccent.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                    ) {
                        Text(
                            text = aiUiState.text,
                            color = Color.White,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    Button(
                        onClick = { onInsertResult(aiUiState.text) },
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34C759)),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Text("Вставить в статью", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
                is ArticleAiUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF421C22),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = aiUiState.message,
                            color = Color(0xFFFF8A8A),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                ArticleAiUiState.Idle -> Unit
            }

            Button(
                onClick = { onGenerate(instruction) },
                enabled = instruction.isNotBlank() && aiUiState !is ArticleAiUiState.Loading,
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ArticleAccent),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("article_ai_generate_submit")
            ) {
                Text("Сгенерировать", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
