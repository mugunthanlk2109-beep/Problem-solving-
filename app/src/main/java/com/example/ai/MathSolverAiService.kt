package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ChatMessage
import com.example.model.MathJsonCodec
import com.example.model.SolvedMathResult
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "MathSolverAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class MathSolverAiService {

    private val solutionSchema = Schema.obj(
        properties = mapOf(
            "problemTitle" to Schema.string(description = "Concise title of the mathematical problem"),
            "topic" to Schema.string(description = "Primary college math subject such as Differential Calculus, Integral Calculus, Differential Equations, Linear Algebra, Series, or Multivariable Calculus"),
            "problemRestatement" to Schema.string(description = "Clear restatement of the given problem using crisp Unicode math symbols"),
            "finalAnswer" to Schema.string(description = "Exact final simplified answer using crisp Unicode math notation"),
            "steps" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "stepNumber" to Schema.integer(description = "1-indexed step number"),
                        "ruleOrTheorem" to Schema.string(description = "Name of the theorem, identity, or algebraic rule applied"),
                        "explanation" to Schema.string(description = "Clear pedagogical explanation of why and how this step works"),
                        "mathExpression" to Schema.string(description = "Resulting mathematical equation or expression for this step in clean Unicode math notation")
                    )
                ),
                description = "Ordered step-by-step mathematical derivation"
            ),
            "plottableFunctions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "expression" to Schema.string(description = "Valid single-variable ASCII math expression in x only, e.g. 'x^3 - 3*x + 1' or 'exp(-x^2)*sin(2*x)'. Supported: +,-,*,/,^,pi,e,sin,cos,tan,csc,sec,cot,asin,acos,atan,sinh,cosh,tanh,ln,log,sqrt,abs,exp"),
                        "label" to Schema.string(description = "Short label such as f(x), f'(x), Antiderivative F(x), or Tangent Line"),
                        "note" to Schema.string(description = "Brief note on what this curve represents")
                    )
                ),
                description = "Up to 3 single-variable y=f(x) functions relevant to visualizing the problem or solution; empty array if purely matrix/scalar with no 2D curve"
            ),
            "keyInsight" to Schema.string(description = "Important conceptual takeaway, domain restriction, or verification check")
        )
    )

    private val solverSystemInstruction: Content = content {
        text(
            """
            You are a rigorous college-level mathematics professor and tutor.
            Solve problems across Calculus, Differential Equations, Linear Algebra, Real/Complex Analysis, and Probability with complete mathematical precision.
            Formatting rules:
            1. In problemRestatement, finalAnswer, and steps.mathExpression, use crisp Unicode mathematical notation (∫, ∂, ∑, ∏, √, π, λ, θ, ∞, →, ≤, ≥, ≠, ±, ·, ², ³, ⁻¹) and clean parentheses/fractions instead of raw LaTeX backslash commands.
            2. Verify your final answer by differentiation, substitution, or boundary checks.
            3. Whenever the problem involves a 1D function, derivative, integral, limit, or ODE solution y(x) (setting arbitrary constant C=0 for a particular curve), populate plottableFunctions with clean ASCII expressions in variable x only (e.g., 'x*exp(-x^2)', '0.5*exp(2*x) - exp(x)').
            """.trimIndent()
        )
    }

    private fun solverConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = solutionSchema
        maxOutputTokens = 6144
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primarySolverModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = solverConfig(ThinkingLevel.LOW),
            systemInstruction = solverSystemInstruction
        )
    }

    private val fallbackSolverModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = solverConfig(ThinkingLevel.MINIMAL),
            systemInstruction = solverSystemInstruction
        )
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val chatSystemInstruction: Content = content {
        text(
            "You are a concise, rigorous college mathematics tutor. Answer follow-up questions about the current derivation clearly using crisp Unicode math symbols rather than raw LaTeX backslashes."
        )
    }

    private val primaryChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = chatSystemInstruction
        )
    }

    private val fallbackChatModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = chatSystemInstruction
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun solveProblem(
        problemText: String,
        attachedImage: Bitmap? = null,
        onStreamProgress: (Int) -> Unit = {}
    ): SolvedMathResult {
        val promptContent = content {
            if (attachedImage != null) {
                image(attachedImage)
            }
            val instruction = if (problemText.isNotBlank()) {
                "Solve this college-level mathematics problem completely with clear, rigorous step-by-step derivations:\n$problemText"
            } else {
                "Read the mathematical problem in the attached image and solve it completely with clear, rigorous step-by-step derivations."
            }
            text(instruction)
        }

        val jsonString = runWithFallback(primarySolverModel, fallbackSolverModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onStreamProgress(buffer.length)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Model returned an empty response.")
        }

        val displayInput = problemText.ifBlank { "Image Math Problem" }
        return MathJsonCodec.parseAiSolution(jsonString, displayInput)
    }

    suspend fun askFollowUpStream(
        solutionContext: SolvedMathResult,
        priorMessages: List<ChatMessage>,
        userQuestion: String,
        onToken: (String) -> Unit
    ): String {
        val contextSummary = buildString {
            appendLine("Problem: ${solutionContext.problemRestatement}")
            appendLine("Topic: ${solutionContext.topic}")
            appendLine("Final Answer: ${solutionContext.finalAnswer}")
            solutionContext.steps.forEach { step ->
                appendLine("Step ${step.stepNumber} (${step.ruleOrTheorem}): ${step.mathExpression} — ${step.explanation}")
            }
        }

        val history = mutableListOf<Content>(
            content("user") { text("Here is the problem and derivation we are discussing:\n$contextSummary") },
            content("model") { text("Understood. I am ready to clarify any step, theorem, or edge case in this derivation.") }
        )
        priorMessages.forEach { msg ->
            history.add(
                content(if (msg.isUser) "user" else "model") { text(msg.text) }
            )
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = history)
            val accumulated = StringBuilder()
            chat.sendMessageStream(userQuestion).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onToken(accumulated.toString())
                }
            }
            accumulated.toString()
        }
    }
}
