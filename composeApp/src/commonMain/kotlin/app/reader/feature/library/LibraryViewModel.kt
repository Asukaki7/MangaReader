package app.reader.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.reader.core.FileVault
import app.reader.core.PickedFile
import app.reader.data.db.entity.BookEntity
import app.reader.data.importer.ImportOrchestrator
import app.reader.data.repository.BookRepository
import app.reader.domain.model.Book
import app.reader.domain.model.BookType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: BookRepository,
    private val orchestrator: ImportOrchestrator,
    private val fileVault: FileVault,
) : ViewModel() {

    val books: StateFlow<List<Book>> = repository.observeAllBooks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0), emptyList())

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun importFile(fileName: String, data: ByteArray) {
        viewModelScope.launch {
            _importing.value = true
            _error.value = null
            val result = orchestrator.import(fileName, data)
            result.onFailure { e ->
                _error.value = e.message ?: "导入失败"
            }
            _importing.value = false
        }
    }

    /** 批量导入多张图片为一本漫画 */
    fun importImages(files: List<PickedFile>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            _importing.value = true
            _error.value = null
            val pairs = files.map { it.name to it.data }
            // 用文件名的共同前缀作为书名，无共同前缀则用「未命名漫画」
            val folderName = deriveTitle(files.map { it.name })
            val result = orchestrator.importImages(pairs, folderName)
            result.onFailure { e ->
                _error.value = e.message ?: "导入失败"
            }
            _importing.value = false
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch {
            // 删除文件和数据库记录
            fileVault.delete(bookId)
            repository.deleteBook(bookId)
        }
    }

    fun clearError() {
        _error.value = null
    }

    // 根据书籍类型判断打开方式
    fun isNovelType(book: Book): Boolean =
        book.type == BookType.TXT || book.type == BookType.EPUB

    // 获取封面的绝对路径
    fun coverAbsolutePath(book: Book): String? =
        book.coverPath?.let { fileVault.absolutePath(it) }
}

/** 从文件名列表中提取共同前缀作为书名 */
private fun deriveTitle(names: List<String>): String {
    if (names.size == 1) return names.first().substringBeforeLast('.')
    val basenames = names.map { it.substringBeforeLast('.') }
    val prefix = basenames.reduce { acc, s -> acc.commonPrefixWith(s) }
    // 去除尾部的数字和分隔符
    val cleaned = prefix.trimEnd { it.isDigit() || it == '_' || it == '-' || it == ' ' }
    return cleaned.ifBlank { "未命名漫画" }
}
