package com.example.ui.attachments

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

private const val TAG = "ArticleAiGenerator"

sealed interface ArticleAiUiState {
    data object Idle : ArticleAiUiState
    data object Loading : ArticleAiUiState
    data class Streaming(val text: String) : ArticleAiUiState
    data class Success(val text: String) : ArticleAiUiState
    data class Error(val message: String) : ArticleAiUiState
}

class ArticleAiViewModel : ViewModel() {

    private val model by lazy {
        Firebase.ai.generativeModel("gemini-3.8-flash")
    }

    private val _uiState = MutableStateFlow<ArticleAiUiState>(ArticleAiUiState.Idle)
    val uiState: StateFlow<ArticleAiUiState> = _uiState.asStateFlow()

    fun reset() {
        _uiState.value = ArticleAiUiState.Idle
    }

    fun generateArticleSection(
        instruction: String,
        articleTitle: String,
        existingText: String
    ) {
        val cleanInstruction = instruction.trim()
        if (cleanInstruction.isBlank()) {
            _uiState.value = ArticleAiUiState.Error("Введите инструкцию для ИИ.")
            return
        }

        viewModelScope.launch {
            _uiState.value = ArticleAiUiState.Loading
            val prompt = buildString {
                appendLine("Ты — редактор статей в мессенджере Telegram. Отвечай на языке запроса (по умолчанию русский) чётко, структурированно и без лишних вступлений.")
                if (articleTitle.isNotBlank()) {
                    appendLine("Название статьи: $articleTitle")
                }
                if (existingText.isNotBlank()) {
                    appendLine("Текущий черновик:")
                    appendLine(existingText.take(1500))
                }
                appendLine("Задача пользователя: $cleanInstruction")
            }

            val accumulated = StringBuilder()
            try {
                withTimeout(60_000L) {
                    model.generateContentStream(prompt).collect { chunk ->
                        val chunkText = chunk.text.orEmpty()
                        if (chunkText.isNotEmpty()) {
                            accumulated.append(chunkText)
                            _uiState.value = ArticleAiUiState.Streaming(accumulated.toString())
                        }
                    }
                }
                val finalOutput = accumulated.toString().trim()
                if (finalOutput.isNotBlank()) {
                    _uiState.value = ArticleAiUiState.Success(finalOutput)
                } else {
                    _uiState.value = ArticleAiUiState.Error("Модель вернула пустой ответ.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Article AI generation timed out", e)
                _uiState.value = ArticleAiUiState.Error("Превышено время ожидания (60 сек). Попробуйте ещё раз.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Firebase AI article generation failed", e)
                _uiState.value = ArticleAiUiState.Error(
                    e.localizedMessage ?: "Не удалось сгенерировать текст через Firebase AI."
                )
            }
        }
    }
}
