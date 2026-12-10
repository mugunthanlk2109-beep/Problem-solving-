package com.example.model

import org.json.JSONArray
import org.json.JSONObject

data class SolutionStep(
    val stepNumber: Int,
    val ruleOrTheorem: String,
    val explanation: String,
    val mathExpression: String
)

data class PlottableFunction(
    val expression: String,
    val label: String,
    val note: String
)

data class SolvedMathResult(
    val id: Long = 0,
    val problemInput: String,
    val problemTitle: String,
    val topic: String,
    val problemRestatement: String,
    val finalAnswer: String,
    val steps: List<SolutionStep>,
    val plottableFunctions: List<PlottableFunction>,
    val keyInsight: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isBookmarked: Boolean = false
)

data class ChatMessage(
    val isUser: Boolean,
    val text: String
)

object MathJsonCodec {

    fun parseAiSolution(jsonString: String, originalInput: String): SolvedMathResult {
        val json = JSONObject(jsonString)
        val stepsList = parseSteps(json.optJSONArray("steps"))
        val plottableList = parsePlottables(json.optJSONArray("plottableFunctions"))
        return SolvedMathResult(
            problemInput = originalInput,
            problemTitle = json.optString("problemTitle", "Mathematical Solution"),
            topic = json.optString("topic", "Mathematics"),
            problemRestatement = json.optString("problemRestatement", originalInput),
            finalAnswer = json.optString("finalAnswer", ""),
            steps = stepsList,
            plottableFunctions = plottableList,
            keyInsight = json.optString("keyInsight", "")
        )
    }

    fun stepsToJson(steps: List<SolutionStep>): String {
        val arr = JSONArray()
        steps.forEach { step ->
            arr.put(
                JSONObject().apply {
                    put("stepNumber", step.stepNumber)
                    put("ruleOrTheorem", step.ruleOrTheorem)
                    put("explanation", step.explanation)
                    put("mathExpression", step.mathExpression)
                }
            )
        }
        return arr.toString()
    }

    fun plottablesToJson(functions: List<PlottableFunction>): String {
        val arr = JSONArray()
        functions.forEach { fn ->
            arr.put(
                JSONObject().apply {
                    put("expression", fn.expression)
                    put("label", fn.label)
                    put("note", fn.note)
                }
            )
        }
        return arr.toString()
    }

    fun parseStepsFromJson(raw: String): List<SolutionStep> {
        return runCatching { parseSteps(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    fun parsePlottablesFromJson(raw: String): List<PlottableFunction> {
        return runCatching { parsePlottables(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    private fun parseSteps(array: JSONArray?): List<SolutionStep> {
        if (array == null) return emptyList()
        val list = mutableListOf<SolutionStep>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            list.add(
                SolutionStep(
                    stepNumber = obj.optInt("stepNumber", i + 1),
                    ruleOrTheorem = obj.optString("ruleOrTheorem", "Step ${i + 1}"),
                    explanation = obj.optString("explanation", ""),
                    mathExpression = obj.optString("mathExpression", "")
                )
            )
        }
        return list
    }

    private fun parsePlottables(array: JSONArray?): List<PlottableFunction> {
        if (array == null) return emptyList()
        val list = mutableListOf<PlottableFunction>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val expr = obj.optString("expression", "").trim()
            if (expr.isNotEmpty()) {
                list.add(
                    PlottableFunction(
                        expression = expr,
                        label = obj.optString("label", "f(x)"),
                        note = obj.optString("note", "")
                    )
                )
            }
        }
        return list
    }
}
