package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.OrderHistoryRepository
import com.example.data.local.AppDatabase
import com.example.data.local.CopiedOrderEntity
import com.example.ocr.ImageLoadException
import com.example.ocr.MatchConfidence
import com.example.ocr.OcrProcessingException
import com.example.ocr.OrderExtractionResult
import com.example.ocr.ScreenshotOcrEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    SCAN,
    HISTORY
}

sealed interface ScanUiState {
    data object Idle : ScanUiState
    data object Scanning : ScanUiState
    data class Success(
        val bitmap: Bitmap,
        val extraction: OrderExtractionResult
    ) : ScanUiState
    data class Error(val message: String) : ScanUiState
}

private const val ORDER_LABEL = "No Pesanan Penerima:"

fun formatOrderText(orderNumber: String, includeLabelPrefix: Boolean): String {
    val trimmed = orderNumber.trim()
    if (trimmed.isEmpty()) return ""
    val bare = if (trimmed.startsWith(ORDER_LABEL, ignoreCase = true)) {
        trimmed.substring(ORDER_LABEL.length).trim()
    } else {
        trimmed
    }
    if (bare.isEmpty()) return ""
    return if (includeLabelPrefix) "$ORDER_LABEL $bare" else bare
}

data class MainUiState(
    val selectedTab: AppTab = AppTab.SCAN,
    val scanState: ScanUiState = ScanUiState.Idle,
    val orderNumberDraft: String = "",
    val isEditingOrder: Boolean = false,
    val includeLabelPrefix: Boolean = false,
    val showTextBoxes: Boolean = true,
    val justCopiedBanner: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val ocrEngine = ScreenshotOcrEngine(application)
    private val repository = OrderHistoryRepository(
        AppDatabase.getInstance(application).copiedOrderDao()
    )

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val recentOrders: StateFlow<List<CopiedOrderEntity>> = repository.observeRecentOrders()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _snackbarEvents = MutableSharedFlow<String>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private var scanJob: Job? = null
    private var copiedResetJob: Job? = null

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun processScreenshotUri(uri: Uri) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedTab = AppTab.SCAN,
                    scanState = ScanUiState.Scanning,
                    isEditingOrder = false,
                    justCopiedBanner = false
                )
            }
            try {
                val output = ocrEngine.scanUri(uri)
                if (output.extraction.detectedLines.isEmpty()) {
                    output.bitmap.recycle()
                    _uiState.update {
                        it.copy(
                            scanState = ScanUiState.Error(
                                getApplication<Application>().getString(R.string.error_no_text)
                            )
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            scanState = ScanUiState.Success(
                                bitmap = output.bitmap,
                                extraction = output.extraction
                            ),
                            orderNumberDraft = output.extraction.bestOrderNumber.orEmpty(),
                            isEditingOrder = output.extraction.bestOrderNumber.isNullOrBlank()
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to process URI: $uri", e)
                _uiState.update { it.copy(scanState = ScanUiState.Error(formatScanError(e))) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        ocrEngine.close()
    }

    fun onOrderDraftChanged(value: String) {
        _uiState.update { it.copy(orderNumberDraft = value, justCopiedBanner = false) }
    }

    fun toggleEditingOrder() {
        _uiState.update { it.copy(isEditingOrder = !it.isEditingOrder) }
    }

    fun setIncludeLabelPrefix(include: Boolean) {
        _uiState.update { it.copy(includeLabelPrefix = include, justCopiedBanner = false) }
    }

    fun toggleShowTextBoxes() {
        _uiState.update { it.copy(showTextBoxes = !it.showTextBoxes) }
    }

    fun selectCandidate(candidate: String) {
        _uiState.update {
            it.copy(
                orderNumberDraft = candidate,
                isEditingOrder = false,
                justCopiedBanner = false
            )
        }
    }

    fun copyPrimaryOrder() {
        val current = _uiState.value
        val number = formatOrderText(current.orderNumberDraft, includeLabelPrefix = false)
        if (number.isEmpty()) return

        val formatted = formatOrderText(number, current.includeLabelPrefix)
        val extraction = (current.scanState as? ScanUiState.Success)?.extraction
        copyToClipboard(
            orderNumber = number,
            textToCopy = formatted,
            matchedLabel = extraction?.matchedLabel ?: getConfidenceLabel(extraction?.confidence),
            recordHistory = true,
            isPrimary = true
        )
    }

    fun copyRawLine(text: String) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        copyToClipboard(
            orderNumber = cleaned,
            textToCopy = cleaned,
            matchedLabel = null,
            recordHistory = false,
            isPrimary = false
        )
    }

    fun copyHistoryItem(item: CopiedOrderEntity) {
        copyToClipboard(
            orderNumber = item.orderNumber,
            textToCopy = item.copiedText,
            matchedLabel = item.matchedLabel,
            recordHistory = true,
            isPrimary = false
        )
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch { repository.deleteItem(id) }
    }

    fun clearHistory() {
        viewModelScope.launch { repository.clearAll() }
    }

    fun resetToIdle() {
        scanJob?.cancel()
        copiedResetJob?.cancel()
        _uiState.update {
            it.copy(
                scanState = ScanUiState.Idle,
                orderNumberDraft = "",
                isEditingOrder = false,
                justCopiedBanner = false
            )
        }
    }

    private fun copyToClipboard(
        orderNumber: String,
        textToCopy: String,
        matchedLabel: String?,
        recordHistory: Boolean,
        isPrimary: Boolean
    ) {
        val context = getApplication<Application>()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("No Pesanan Penerima", textToCopy))

        if (isPrimary) {
            copiedResetJob?.cancel()
            _uiState.update { it.copy(justCopiedBanner = true, isEditingOrder = false) }
            copiedResetJob = viewModelScope.launch {
                delay(2_200)
                _uiState.update { it.copy(justCopiedBanner = false) }
            }
        }

        viewModelScope.launch {
            if (recordHistory) {
                repository.recordCopy(
                    orderNumber = orderNumber,
                    copiedText = textToCopy,
                    matchedLabel = matchedLabel
                )
            }
            _snackbarEvents.emit(context.getString(R.string.msg_copied_prefix, textToCopy))
        }
    }

    private fun formatScanError(e: Exception): String {
        val app = getApplication<Application>()
        val detail = e.message?.takeIf { it.isNotBlank() }
        return when (e) {
            is ImageLoadException -> if (detail != null) {
                app.getString(R.string.error_load_image_detail, detail)
            } else {
                app.getString(R.string.error_load_image)
            }
            is OcrProcessingException -> app.getString(
                R.string.error_ocr_failed_detail,
                detail ?: e::class.java.simpleName
            )
            else -> app.getString(
                R.string.error_load_image_detail,
                e.localizedMessage?.takeIf { it.isNotBlank() } ?: e::class.java.simpleName
            )
        }
    }

    private fun getConfidenceLabel(confidence: MatchConfidence?): String? {
        val app = getApplication<Application>()
        return when (confidence) {
            MatchConfidence.EXACT_LABEL -> app.getString(R.string.label_order_number)
            MatchConfidence.CANDIDATE_PATTERN -> app.getString(R.string.badge_candidate)
            else -> null
        }
    }

    companion object {
        private const val TAG = "MainViewModel"
    }
}
