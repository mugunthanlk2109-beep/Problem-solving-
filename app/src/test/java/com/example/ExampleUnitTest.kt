package com.example

import com.example.math.CriticalPointType
import com.example.math.MathExpressionEngine
import com.example.math.MathParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class ExampleUnitTest {

    @Test
    fun parsesAndEvaluatesCollegeExpressions() {
        val result = MathExpressionEngine.compile("2x^2 + 3sin(x) - exp(-x)")
        assertTrue(result is MathParseResult.Success)
        val expr = (result as MathParseResult.Success).expression

        val x = 1.5
        val expected = 2.0 * x * x + 3.0 * sin(x) - exp(-x)
        assertEquals(expected, expr.evaluate(x), 1e-6)
    }

    @Test
    fun computesNumericalDerivativeAndIntegral() {
        val expr = (MathExpressionEngine.compile("x^3 - 3x") as MathParseResult.Success).expression

        // f'(2) = 3(2^2) - 3 = 9
        assertEquals(9.0, expr.derivative(2.0), 1e-4)

        // Integral of x^3 - 3x from 0 to 2 is [x^4/4 - 3x^2/2]_0^2 = 4 - 6 = -2
        assertEquals(-2.0, expr.integrateSimpson(0.0, 2.0), 1e-4)
    }

    @Test
    fun detectsRootsAndExtrema() {
        val expr = (MathExpressionEngine.compile("x^2 - 4") as MathParseResult.Success).expression
        val points = expr.findCriticalPoints(-5.0, 5.0)
        val roots = points.filter { it.type == CriticalPointType.ROOT }.map { it.x }
        val mins = points.filter { it.type == CriticalPointType.LOCAL_MIN }

        assertEquals(2, roots.size)
        assertTrue(roots.any { kotlin.math.abs(it + 2.0) < 1e-2 })
        assertTrue(roots.any { kotlin.math.abs(it - 2.0) < 1e-2 })
        assertEquals(1, mins.size)
        assertEquals(0.0, mins.first().x, 1e-2)
    }

    @Test
    fun handlesPiAndImplicitMultiplication() {
        val expr = (MathExpressionEngine.compile("f(x) = 2cos(pi*x)") as MathParseResult.Success).expression
        assertEquals(-2.0, expr.evaluate(1.0), 1e-6)
        assertEquals(2.0, expr.evaluate(0.0), 1e-6)
    }
}
