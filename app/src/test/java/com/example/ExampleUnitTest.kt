package com.example

import androidx.compose.ui.graphics.Color
import com.example.ui.components.cleanMathSymbols
import com.example.ui.components.parseMarkdown
import com.example.ui.components.parseMathFormula
import com.example.ui.components.MarkdownElement
import org.junit.Assert.*
import org.junit.Test

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun testMathFormulaFractionParsing() {
    val formula = parseMathFormula("F = k q1 q2 / r square")
    assertTrue("Should be parsed as fraction", formula.isFraction)
    assertEquals("F =", formula.prefix)
    assertEquals("k q₁ q₂", formula.numerator)
    assertEquals("r²", formula.denominator)
  }

  @Test
  fun testLatexMathFormulaFractionParsing() {
    val formula = parseMathFormula("F = \\frac{k(q_1 q_2)}{r^2}")
    assertTrue("Should be parsed as fraction", formula.isFraction)
    assertTrue("Numerator contains charges", formula.numerator.contains("q₁") && formula.numerator.contains("q₂"))
    assertEquals("r²", formula.denominator)
  }

  @Test
  fun testCleanMathSymbols() {
    val result = cleanMathSymbols("r square + x^2 + q_1 + \\alpha")
    assertEquals("r² + x² + q₁ + α", result)
  }

  @Test
  fun testMarkdownMathDetection() {
    val md = """
      Here is the Coulomb force formula:
      F = k q1 q2 / r square
      Where r is distance.
    """.trimIndent()
    val elements = parseMarkdown(md, Color.Black)
    val hasMathBlock = elements.any { it is MarkdownElement.MathBlock }
    assertTrue("Should detect standalone math formula", hasMathBlock)
  }

  @Test
  fun testMathProblemStepAndResultDetection() {
    val md = """
      Step 1: Write down the formula
      Formula: F = k(q1 q2) / r^2
      Step 2: Substitute given values
      Final Answer: F = 0.8 N
    """.trimIndent()
    val elements = parseMarkdown(md, Color.Black)
    val hasStepBlock = elements.any { it is MarkdownElement.MathStepBlock }
    val hasResultBlock = elements.any { it is MarkdownElement.MathResultBlock }
    assertTrue("Should detect math step block", hasStepBlock)
    assertTrue("Should detect math result block", hasResultBlock)
  }
}

