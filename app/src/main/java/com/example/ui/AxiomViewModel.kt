package com.example.ui

import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ai.MathSolverAiService
import com.example.data.MathHistoryRepository
import com.example.math.CompiledExpression
import com.example.math.CriticalPoint
import com.example.math.MathExpressionEngine
import com.example.math.MathParseResult
import com.example.model.ChatMessage
import com.example.model.PlottableFunction
import com.example.model.SolvedMathResult
import com.example.ui.theme.GraphCurvePalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "AxiomViewModel"

sealed interface SolverUiState {
    data object Idle : SolverUiState
    data class Loading(val receivedChars: Int = 0) : SolverUiState
    data class Success(val result: SolvedMathResult) : SolverUiState
    data class Error(val message: String) : SolverUiState
}

data class GraphCurve(
    val id: String = UUID.randomUUID().toString(),
    val expression: String,
    val label: String,
    val color: Color,
    val isVisible: Boolean = true,
    val compiled: CompiledExpression? = null,
    val parseError: String? = null
)

data class GraphUiState(
    val curves: List<GraphCurve> = emptyList(),
    val activeCurveId: String? = null,
    val newExpressionInput: String = "",
    val inputError: String? = null,
    val xMin: Double = -8.0,
    val xMax: Double = 8.0,
    val yMin: Double = -5.0,
    val yMax: Double = 5.0,
    val isTraceMode: Boolean = false,
    val inspectX: Double? = null,
    val showDerivative: Boolean = false,
    val showCriticalPoints: Boolean = true,
    val showIntegral: Boolean = false,
    val integralA: Double = -2.0,
    val integralB: Double = 2.0
) {
    val activeCurve: GraphCurve?
        get() = curves.firstOrNull { it.id == activeCurveId && it.compiled != null }
            ?: curves.firstOrNull { it.compiled != null }

    val integralValue: Double?
        get() {
            if (!showIntegral) return null
            val expr = activeCurve?.compiled ?: return null
            val value = expr.integrateSimpson(integralA, integralB)
            return if (value.isFinite()) value else null
        }

    val criticalPoints: List<CriticalPoint>
        get() {
            if (!showCriticalPoints) return emptyList()
            val expr = activeCurve?.compiled ?: return emptyList()
            return expr.findCriticalPoints(xMin, xMax)
        }
}

class AxiomViewModel(
    private val aiService: MathSolverAiService,
    private val repository: MathHistoryRepository
) : ViewModel() {

    private val _problemInput = MutableStateFlow("")
    val problemInput: StateFlow<String> = _problemInput.asStateFlow()

    private val _attachedBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedBitmap: StateFlow<Bitmap?> = _attachedBitmap.asStateFlow()

    private val _showKeypad = MutableStateFlow(false)
    val showKeypad: StateFlow<Boolean> = _showKeypad.asStateFlow()

    private val _solverState = MutableStateFlow<SolverUiState>(SolverUiState.Idle)
    val solverState: StateFlow<SolverUiState> = _solverState.asStateFlow()

    private val _followUpMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val followUpMessages: StateFlow<List<ChatMessage>> = _followUpMessages.asStateFlow()

    private val _streamingFollowUp = MutableStateFlow<String?>(null)
    val streamingFollowUp: StateFlow<String?> = _streamingFollowUp.asStateFlow()

    private val _graphState = MutableStateFlow(createInitialGraphState())
    val graphState: StateFlow<GraphUiState> = _graphState.asStateFlow()

    val savedProblems: StateFlow<List<SolvedMathResult>> = repository.savedProblems
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private fun createInitialGraphState(): GraphUiState {
        val initialCurves = listOf(
            compileCurve("x^3 - 3*x", "f₁(x)", GraphCurvePalette[0]),
            compileCurve("sin(2*x)", "f₂(x)", GraphCurvePalette[1])
        )
        return GraphUiState(
            curves = initialCurves,
            activeCurveId = initialCurves.first().id
        )
    }

    private fun compileCurve(expression: String, label: String, color: Color): GraphCurve {
        return when (val parsed = MathExpressionEngine.compile(expression)) {
            is MathParseResult.Success -> GraphCurve(
                expression = expression.trim(),
                label = label,
                color = color,
                compiled = parsed.expression
            )
            is MathParseResult.Error -> GraphCurve(
                expression = expression.trim(),
                label = label,
                color = color,
                parseError = parsed.message
            )
        }
    }

    fun updateProblemInput(text: String) {
        _problemInput.value = text
    }

    fun toggleKeypad() {
        _showKeypad.update { !it }
    }

    fun setAttachedBitmap(bitmap: Bitmap?) {
        _attachedBitmap.value = bitmap
    }

    fun solveCurrentProblem() {
        val input = _problemInput.value.trim()
        val image = _attachedBitmap.value
        if (input.isEmpty() && image == null) {
            _solverState.value = SolverUiState.Error("Enter a math problem or attach a photo to solve.")
            return
        }

        viewModelScope.launch {
            _solverState.value = SolverUiState.Loading(0)
            _followUpMessages.value = emptyList()
            _streamingFollowUp.value = null
            try {
                val solved = aiService.solveProblem(
                    problemText = input,
                    attachedImage = image,
                    onStreamProgress = { chars ->
                        _solverState.value = SolverUiState.Loading(chars)
                    }
                )
                val savedId = repository.saveSolution(solved)
                _solverState.value = SolverUiState.Success(solved.copy(id = savedId))
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Math solving timed out", e)
                _solverState.value = SolverUiState.Error(
                    "The derivation timed out. Please check your connection or simplify the prompt and try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to solve math problem", e)
                _solverState.value = SolverUiState.Error(
                    e.localizedMessage ?: "Unable to solve problem right now."
                )
            }
        }
    }

    fun askFollowUp(question: String) {
        val trimmed = question.trim()
        val currentResult = (_solverState.value as? SolverUiState.Success)?.result ?: return
        if (trimmed.isEmpty() || _streamingFollowUp.value != null) return

        val priorHistory = _followUpMessages.value
        _followUpMessages.value = priorHistory + ChatMessage(isUser = true, text = trimmed)
        _streamingFollowUp.value = ""

        viewModelScope.launch {
            try {
                val reply = aiService.askFollowUpStream(
                    solutionContext = currentResult,
                    priorMessages = priorHistory,
                    userQuestion = trimmed,
                    onToken = { partial ->
                        _streamingFollowUp.value = partial
                    }
                )
                _streamingFollowUp.value = null
                if (reply.isNotBlank()) {
                    _followUpMessages.value = _followUpMessages.value + ChatMessage(isUser = false, text = reply)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Follow-up chat failed", e)
                _streamingFollowUp.value = null
                _followUpMessages.value = _followUpMessages.value + ChatMessage(
                    isUser = false,
                    text = "Error: ${e.localizedMessage ?: "Could not answer follow-up question."}"
                )
            }
        }
    }

    fun openSavedSolution(result: SolvedMathResult) {
        _problemInput.value = result.problemInput
        _attachedBitmap.value = null
        _followUpMessages.value = emptyList()
        _streamingFollowUp.value = null
        _solverState.value = SolverUiState.Success(result)
    }

    fun toggleBookmark(result: SolvedMathResult) {
        if (result.id <= 0L) return
        val newBookmark = !result.isBookmarked
        viewModelScope.launch {
            repository.toggleBookmark(result.id, newBookmark)
            val current = _solverState.value
            if (current is SolverUiState.Success && current.result.id == result.id) {
                _solverState.value = SolverUiState.Success(current.result.copy(isBookmarked = newBookmark))
            }
        }
    }

    fun deleteSavedProblem(id: Long) {
        viewModelScope.launch {
            repository.deleteProblem(id)
        }
    }

    // --- Graph Studio Actions ---

    fun updateNewGraphExpression(expr: String) {
        _graphState.update { it.copy(newExpressionInput = expr, inputError = null) }
    }

    fun addGraphExpression(expressionOverride: String? = null) {
        val raw = (expressionOverride ?: _graphState.value.newExpressionInput).trim()
        if (raw.isEmpty()) {
            _graphState.update { it.copy(inputError = "Enter an expression in x, e.g. x^2 - 4") }
            return
        }
        val parsed = MathExpressionEngine.compile(raw)
        if (parsed is MathParseResult.Error) {
            _graphState.update { it.copy(inputError = parsed.message) }
            return
        }
        _graphState.update { state ->
            val nextIdx = state.curves.size
            val color = GraphCurvePalette[nextIdx % GraphCurvePalette.size]
            val curve = compileCurve(raw, "f${nextIdx + 1}(x)", color)
            state.copy(
                curves = state.curves + curve,
                activeCurveId = curve.id,
                newExpressionInput = if (expressionOverride == null) "" else state.newExpressionInput,
                inputError = null
            )
        }
    }

    fun loadFunctionsIntoGraph(functions: List<PlottableFunction>) {
        val compiledCurves = functions.mapIndexedNotNull { idx, fn ->
            val curve = compileCurve(
                expression = fn.expression,
                label = fn.label.ifBlank { "f${idx + 1}(x)" },
                color = GraphCurvePalette[idx % GraphCurvePalette.size]
            )
            if (curve.compiled != null) curve else null
        }
        if (compiledCurves.isNotEmpty()) {
            _graphState.update { state ->
                state.copy(
                    curves = compiledCurves,
                    activeCurveId = compiledCurves.first().id,
                    xMin = -8.0,
                    xMax = 8.0,
                    yMin = -6.0,
                    yMax = 6.0,
                    inspectX = null,
                    showDerivative = false
                )
            }
        }
    }

    fun selectActiveCurve(id: String) {
        _graphState.update { it.copy(activeCurveId = id, inspectX = null) }
    }

    fun toggleCurveVisibility(id: String) {
        _graphState.update { state ->
            state.copy(
                curves = state.curves.map {
                    if (it.id == id) it.copy(isVisible = !it.isVisible) else it
                }
            )
        }
    }

    fun removeCurve(id: String) {
        _graphState.update { state ->
            val remaining = state.curves.filterNot { it.id == id }
            val nextActive = if (state.activeCurveId == id) remaining.firstOrNull()?.id else state.activeCurveId
            state.copy(curves = remaining, activeCurveId = nextActive)
        }
    }

    fun setTraceMode(enabled: Boolean) {
        _graphState.update {
            it.copy(
                isTraceMode = enabled,
                inspectX = if (enabled) (it.xMin + it.xMax) / 2.0 else null
            )
        }
    }

    fun updateInspectX(x: Double?) {
        _graphState.update { it.copy(inspectX = x) }
    }

    fun toggleDerivativeOverlay() {
        _graphState.update { it.copy(showDerivative = !it.showDerivative) }
    }

    fun toggleCriticalPoints() {
        _graphState.update { it.copy(showCriticalPoints = !it.showCriticalPoints) }
    }

    fun toggleIntegralOverlay() {
        _graphState.update { it.copy(showIntegral = !it.showIntegral) }
    }

    fun updateIntegralBounds(a: Double, b: Double) {
        _graphState.update { it.copy(integralA = a, integralB = b) }
    }

    fun panAndZoomViewport(
        panDeltaXFraction: Double,
        panDeltaYFraction: Double,
        zoomFactor: Double
    ) {
        _graphState.update { state ->
            val width = state.xMax - state.xMin
            val height = state.yMax - state.yMin
            val centerX = (state.xMin + state.xMax) * 0.5 - panDeltaXFraction * width
            val centerY = (state.yMin + state.yMax) * 0.5 + panDeltaYFraction * height
            val clampedZoom = zoomFactor.coerceIn(0.5, 2.0)
            val newHalfW = (width * 0.5 / clampedZoom).coerceIn(0.25, 250.0)
            val newHalfH = (height * 0.5 / clampedZoom).coerceIn(0.25, 250.0)
            state.copy(
                xMin = centerX - newHalfW,
                xMax = centerX + newHalfW,
                yMin = centerY - newHalfH,
                yMax = centerY + newHalfH
            )
        }
    }

    fun zoomBy(factor: Double) {
        panAndZoomViewport(0.0, 0.0, factor)
    }

    fun resetViewport() {
        _graphState.update {
            it.copy(
                xMin = -8.0,
                xMax = 8.0,
                yMin = -5.0,
                yMax = 5.0,
                inspectX = null
            )
        }
    }

    class Factory(
        private val aiService: MathSolverAiService,
        private val repository: MathHistoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AxiomViewModel(aiService, repository) as T
        }
    }
}
