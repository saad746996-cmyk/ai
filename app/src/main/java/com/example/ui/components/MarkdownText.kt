package com.example.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AppIcons
import com.example.ui.theme.CodeBackgroundDark
import com.example.ui.theme.CodeText
import com.example.ui.theme.LatoFontFamily

// ---------------- DATA STRUCTURES ---------------- //

data class FormattedMathFormula(
    val rawText: String,
    val prefix: String = "",
    val numerator: String = "",
    val denominator: String = "",
    val suffix: String = "",
    val fullCleanText: String = "",
    val isFraction: Boolean = false
)

sealed class MarkdownElement {
    data class Paragraph(val text: AnnotatedString) : MarkdownElement()
    data class Header(val level: Int, val text: AnnotatedString) : MarkdownElement()
    data class BulletItem(val text: AnnotatedString) : MarkdownElement()
    data class NumberedItem(val number: String, val text: AnnotatedString) : MarkdownElement()
    data class CodeBlock(val language: String, val code: String) : MarkdownElement()
    data class MathBlock(val formula: FormattedMathFormula) : MarkdownElement()
    data class MathStepBlock(val stepBadge: String, val title: String, val formula: FormattedMathFormula?, val description: AnnotatedString?) : MarkdownElement()
    data class MathResultBlock(val label: String, val resultText: String, val formula: FormattedMathFormula?) : MarkdownElement()
    data class Table(val headers: List<AnnotatedString>, val rows: List<List<AnnotatedString>>) : MarkdownElement()
    data class Blockquote(val text: AnnotatedString) : MarkdownElement()
    object Divider : MarkdownElement()
}

// ---------------- MAIN RENDERER ---------------- //

@Composable
fun MarkdownRenderer(
    content: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val elements = remember(content, textColor) {
        try {
            parseMarkdown(content, textColor)
        } catch (_: Throwable) {
            listOf(MarkdownElement.Paragraph(AnnotatedString(content)))
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (element in elements) {
            when (element) {
                is MarkdownElement.Header -> {
                    val (fontSize, fontWeight) = when (element.level) {
                        1 -> 22.sp to FontWeight.Bold
                        2 -> 19.sp to FontWeight.SemiBold
                        else -> 17.sp to FontWeight.Medium
                    }
                    Text(
                        text = element.text,
                        fontSize = fontSize,
                        fontFamily = LatoFontFamily,
                        fontWeight = fontWeight,
                        color = textColor,
                        lineHeight = (fontSize.value * 1.35).sp,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }

                is MarkdownElement.Paragraph -> {
                    Text(
                        text = element.text,
                        fontSize = 16.sp,
                        fontFamily = LatoFontFamily,
                        lineHeight = 25.sp,
                        color = textColor,
                        letterSpacing = 0.15.sp
                    )
                }

                is MarkdownElement.MathBlock -> {
                    MathFormulaCard(
                        formula = element.formula,
                        textColor = textColor
                    )
                }

                is MarkdownElement.MathStepBlock -> {
                    MathStepCard(
                        step = element,
                        textColor = textColor
                    )
                }

                is MarkdownElement.MathResultBlock -> {
                    MathResultCard(
                        result = element,
                        textColor = textColor
                    )
                }

                is MarkdownElement.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            fontSize = 18.sp,
                            fontFamily = LatoFontFamily,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = element.text,
                            fontSize = 16.sp,
                            fontFamily = LatoFontFamily,
                            lineHeight = 25.sp,
                            color = textColor
                        )
                    }
                }

                is MarkdownElement.NumberedItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = element.number,
                            fontSize = 15.sp,
                            fontFamily = LatoFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(28.dp)
                        )
                        Text(
                            text = element.text,
                            fontSize = 16.sp,
                            fontFamily = LatoFontFamily,
                            lineHeight = 25.sp,
                            color = textColor
                        )
                    }
                }

                is MarkdownElement.Blockquote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.5.dp)
                                .height(26.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                                    RoundedCornerShape(2.dp)
                                )
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = element.text,
                            fontSize = 15.5.sp,
                            fontFamily = LatoFontFamily,
                            fontStyle = FontStyle.Italic,
                            lineHeight = 24.sp,
                            color = textColor.copy(alpha = 0.85f)
                        )
                    }
                }

                is MarkdownElement.CodeBlock -> {
                    CodeBlockCard(
                        language = element.language,
                        code = element.code
                    )
                }

                is MarkdownElement.Table -> {
                    TableCard(table = element, textColor = textColor)
                }

                MarkdownElement.Divider -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    )
                }
            }
        }
    }
}

// ---------------- MATH STEP CARD COMPONENT ---------------- //

@Composable
fun MathStepCard(
    step: MarkdownElement.MathStepBlock,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Step Badge and Title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = step.stepBadge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = LatoFontFamily,
                        letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                if (step.title.isNotBlank()) {
                    Text(
                        text = step.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = LatoFontFamily,
                        color = textColor
                    )
                }
            }

            // Description / text if any
            if (step.description != null && step.description.text.isNotBlank()) {
                Text(
                    text = step.description,
                    fontSize = 15.sp,
                    fontFamily = LatoFontFamily,
                    lineHeight = 22.sp,
                    color = textColor.copy(alpha = 0.9f)
                )
            }

            // Embedded Formula if any
            if (step.formula != null) {
                SingleMathFormulaDisplay(
                    formula = step.formula,
                    textColor = textColor
                )
            }
        }
    }
}

// ---------------- MATH RESULT CARD COMPONENT ---------------- //

@Composable
fun MathResultCard(
    result: MarkdownElement.MathResultBlock,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = AppIcons.CheckCircle,
                        contentDescription = "Result",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = result.label.uppercase(),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = LatoFontFamily,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = {
                        val textToCopy = result.formula?.fullCleanText?.ifBlank { null } ?: result.resultText
                        clipboardManager.setText(AnnotatedString(textToCopy))
                        Toast.makeText(context, "Result copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.ContentCopy,
                        contentDescription = "Copy Result",
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (result.formula != null) {
                SingleMathFormulaDisplay(
                    formula = result.formula,
                    textColor = textColor
                )
            } else {
                Text(
                    text = cleanMathSymbols(result.resultText),
                    fontSize = 17.5.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold,
                    fontStyle = FontStyle.Italic,
                    color = textColor,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        }
    }
}

// ---------------- MATH FORMULA COMPONENT ---------------- //

@Composable
fun SingleMathFormulaDisplay(
    formula: FormattedMathFormula,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center
        ) {
            if (formula.isFraction && formula.numerator.isNotBlank() && formula.denominator.isNotBlank()) {
                // Vertical Stacked Fraction Formula (e.g. F = k(q1q2) / r^2)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (formula.prefix.isNotBlank()) {
                        Text(
                            text = formula.prefix,
                            fontSize = 18.5.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontStyle = FontStyle.Italic,
                            color = textColor
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    // Stacked Fraction (clean top and bottom)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = formula.numerator,
                            fontSize = 17.5.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontStyle = FontStyle.Italic,
                            color = textColor,
                            textAlign = TextAlign.Center
                        )
                        Box(
                            modifier = Modifier
                                .padding(vertical = 3.dp)
                                .widthIn(min = 50.dp)
                                .height(1.8.dp)
                                .background(textColor.copy(alpha = 0.75f))
                        )
                        Text(
                            text = formula.denominator,
                            fontSize = 17.5.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontStyle = FontStyle.Italic,
                            color = textColor,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (formula.suffix.isNotBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = formula.suffix,
                            fontSize = 18.5.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Normal,
                            fontStyle = FontStyle.Italic,
                            color = textColor
                        )
                    }
                }
            } else {
                // Clean Non-Fraction Formula
                Text(
                    text = if (formula.fullCleanText.isNotBlank()) formula.fullCleanText else formula.rawText,
                    fontSize = 18.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Normal,
                    fontStyle = FontStyle.Italic,
                    color = textColor,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun MathFormulaCard(
    formula: FormattedMathFormula,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Header with badge and copy action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "FORMULA",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = LatoFontFamily,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = {
                        val textToCopy = if (formula.fullCleanText.isNotBlank()) formula.fullCleanText else formula.rawText
                        clipboardManager.setText(AnnotatedString(textToCopy))
                        Toast.makeText(context, "Formula copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.ContentCopy,
                        contentDescription = "Copy Formula",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            SingleMathFormulaDisplay(
                formula = formula,
                textColor = textColor
            )
        }
    }
}

// ---------------- CODE BLOCK COMPONENT ---------------- //

@Composable
fun CodeBlockCard(
    language: String,
    code: String,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CodeBackgroundDark)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF1E1C1A))
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = language.ifBlank { "code" },
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFA8A29A)
            )

            IconButton(
                onClick = {
                    clipboardManager.setText(AnnotatedString(code))
                    Toast.makeText(context, "Code copied to clipboard", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = AppIcons.ContentCopy,
                    contentDescription = "Copy Code",
                    tint = Color(0xFFA8A29A),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Code content
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Text(
                    text = code,
                    color = CodeText,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.5.sp,
                    lineHeight = 19.5.sp
                )
            }
        }
    }
}

// ---------------- TABLE COMPONENT ---------------- //

@Composable
fun TableCard(
    table: MarkdownElement.Table,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Table Header
                    Row(
                        modifier = Modifier.padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        table.headers.forEach { header ->
                            Text(
                                text = header,
                                fontWeight = FontWeight.Bold,
                                fontFamily = LatoFontFamily,
                                fontSize = 14.5.sp,
                                color = textColor,
                                modifier = Modifier.widthIn(min = 90.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                    // Table Rows
                    table.rows.forEach { row ->
                        Row(
                            modifier = Modifier.padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            row.forEach { cell ->
                                Text(
                                    text = cell,
                                    fontFamily = LatoFontFamily,
                                    fontSize = 14.sp,
                                    color = textColor,
                                    modifier = Modifier.widthIn(min = 90.dp)
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f))
                    }
                }
            }
        }
    }
}

// ---------------- PARSER & FORMATTER ---------------- //

fun parseMarkdown(text: String, defaultColor: Color): List<MarkdownElement> {
    return try {
        val elements = mutableListOf<MarkdownElement>()
        val lines = text.lines()
        var i = 0

        while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        // 1. Math Block ```math ... ``` or ```latex ... ```
        if (line.trimStart().startsWith("```math") || line.trimStart().startsWith("```latex") || line.trimStart().startsWith("```equation")) {
            val mathLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                mathLines.add(lines[i])
                i++
            }
            if (i < lines.size && lines[i].trimStart().startsWith("```")) {
                i++ // Consume closing ```
            }
            val mathRaw = mathLines.joinToString("\n").trim()
            if (mathRaw.isNotBlank()) {
                elements.add(MarkdownElement.MathBlock(parseMathFormula(mathRaw)))
            }
            continue
        }

        // 2. Regular Code Block ```language ... ```
        if (line.trimStart().startsWith("```")) {
            val language = line.trimStart().removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                codeLines.add(lines[i])
                i++
            }
            if (i < lines.size && lines[i].trimStart().startsWith("```")) {
                i++ // Consume closing ```
            }
            elements.add(MarkdownElement.CodeBlock(language, codeLines.joinToString("\n")))
            continue
        }

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // 3. LaTeX Block $$ ... $$ or \[ ... \]
        if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
            val isDoubleDollar = trimmed.startsWith("$$")
            val endDelimiter = if (isDoubleDollar) "$$" else "\\]"
            val startDelimiter = if (isDoubleDollar) "$$" else "\\["

            if (trimmed.length > 4 && trimmed.endsWith(endDelimiter) && trimmed.indexOf(endDelimiter, 2) != -1) {
                // Single line math block
                val mathContent = trimmed.removePrefix(startDelimiter).removeSuffix(endDelimiter).trim()
                elements.add(MarkdownElement.MathBlock(parseMathFormula(mathContent)))
                i++
                continue
            } else {
                // Multi-line math block
                val mathLines = mutableListOf<String>()
                val firstLineClean = trimmed.removePrefix(startDelimiter).trim()
                if (firstLineClean.isNotEmpty()) mathLines.add(firstLineClean)
                i++
                while (i < lines.size && !lines[i].trim().contains(endDelimiter)) {
                    mathLines.add(lines[i])
                    i++
                }
                if (i < lines.size) {
                    val lastLineClean = lines[i].trim().removeSuffix(endDelimiter).trim()
                    if (lastLineClean.isNotEmpty()) mathLines.add(lastLineClean)
                    i++ // Consume closing
                }
                val mathRaw = mathLines.joinToString(" ").trim()
                if (mathRaw.isNotBlank()) {
                    elements.add(MarkdownElement.MathBlock(parseMathFormula(mathRaw)))
                }
                continue
            }
        }

        // 4. Final Answer / Result Block Detection (e.g. "Final Answer: F = 0.8 N", "**Answer:** x = 3", "\boxed{...}")
        val resultMatch = matchResultBlock(trimmed)
        if (resultMatch != null) {
            elements.add(resultMatch)
            i++
            continue
        }

        // 5. Math Step / Given / Problem Block Detection (e.g. "Step 1: Write down formula", "Given: q1 = 2 uC...")
        val stepMatch = matchStepBlock(trimmed, defaultColor)
        if (stepMatch != null) {
            elements.add(stepMatch)
            i++
            continue
        }

        // 6. Standalone Math Formula Detection (e.g. F=k q1 q2 / r square, E = mc^2, \frac{a}{b})
        if (isStandaloneMathFormula(trimmed)) {
            val mathContent = trimmed
                .removePrefix("Formula:")
                .removePrefix("Equation:")
                .removePrefix("formula:")
                .removePrefix("equation:")
                .trim()
            elements.add(MarkdownElement.MathBlock(parseMathFormula(mathContent)))
            i++
            continue
        }

        // 7. Horizontal Rule
        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            elements.add(MarkdownElement.Divider)
            i++
            continue
        }

        // 8. Headers (# Header)
        if (trimmed.startsWith("#")) {
            val level = trimmed.takeWhile { it == '#' }.length
            if (level in 1..6) {
                val headerText = trimmed.substring(level).trim()
                elements.add(MarkdownElement.Header(level, parseInlineFormatting(headerText, defaultColor)))
                i++
                continue
            }
        }

        // 9. Blockquote (> Quote)
        if (trimmed.startsWith(">")) {
            val quoteText = trimmed.removePrefix(">").trim()
            elements.add(MarkdownElement.Blockquote(parseInlineFormatting(quoteText, defaultColor)))
            i++
            continue
        }

        // 10. Markdown Tables (| Col 1 | Col 2 |)
        if (trimmed.startsWith("|") && trimmed.endsWith("|") && i + 1 < lines.size && lines[i + 1].trim().matches(Regex("^\\|[\\s\\-:\\|]+\\|$"))) {
            val headerCells = trimmed.split("|").map { it.trim() }.filter { it.isNotEmpty() }
            i += 2 // skip header and divider line
            val rows = mutableListOf<List<AnnotatedString>>()
            while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().endsWith("|")) {
                val rowCells = lines[i].trim().split("|").map { it.trim() }.filter { it.isNotEmpty() }
                rows.add(rowCells.map { parseInlineFormatting(it, defaultColor) })
                i++
            }
            elements.add(
                MarkdownElement.Table(
                    headers = headerCells.map { parseInlineFormatting(it, defaultColor) },
                    rows = rows
                )
            )
            continue
        }

        // 11. Unordered List (*, -, +)
        if (trimmed.startsWith("* ") || trimmed.startsWith("- ") || trimmed.startsWith("+ ")) {
            val itemText = trimmed.substring(2).trim()
            elements.add(MarkdownElement.BulletItem(parseInlineFormatting(itemText, defaultColor)))
            i++
            continue
        }

        // 12. Ordered List (1. Item)
        val orderedListMatch = Regex("^(\\d+)\\.\\s+(.*)").find(trimmed)
        if (orderedListMatch != null) {
            val number = "${orderedListMatch.groupValues[1]}."
            val itemText = orderedListMatch.groupValues[2]
            elements.add(MarkdownElement.NumberedItem(number, parseInlineFormatting(itemText, defaultColor)))
            i++
            continue
        }

        // 13. Regular Paragraph
        elements.add(MarkdownElement.Paragraph(parseInlineFormatting(line, defaultColor)))
        i++
    }

        elements
    } catch (_: Throwable) {
        listOf(MarkdownElement.Paragraph(AnnotatedString(text)))
    }
}

/**
 * Matches Final Answer / Result statements
 */
fun matchResultBlock(line: String): MarkdownElement.MathResultBlock? {
    val clean = line.replace("*", "").trim()
    val pattern = Regex("^(Final Answer|Answer|Result|Conclusion|Therefore|Thus):?\\s*(.*)", RegexOption.IGNORE_CASE)
    val match = pattern.find(clean)
    if (match != null) {
        val label = match.groupValues[1].trim()
        val rest = match.groupValues[2].trim()
        val formula = if (rest.isNotBlank() && (rest.contains("=") || rest.contains("/") || rest.contains("^"))) {
            parseMathFormula(rest)
        } else null

        return MarkdownElement.MathResultBlock(
            label = label,
            resultText = rest,
            formula = formula
        )
    }

    if (clean.startsWith("\\boxed{") && clean.endsWith("}")) {
        val inner = clean.removePrefix("\\boxed{").removeSuffix("}").trim()
        val formula = parseMathFormula(inner)
        return MarkdownElement.MathResultBlock(
            label = "Final Result",
            resultText = inner,
            formula = formula
        )
    }

    return null
}

/**
 * Matches Step / Given / Problem statements for math solutions
 */
fun matchStepBlock(line: String, defaultColor: Color): MarkdownElement.MathStepBlock? {
    val clean = line.replace("**", "").replace("*", "").trim()

    // e.g. "Step 1: Calculate force", "Step 2: Substitute", "Given Data: q1 = 2, q2 = 4", "Formula: F = ...", "Substitution: ..."
    val stepPattern = Regex("^(Step\\s*\\d+|Given\\s*Data|Given|Formula|Equation|Substitution|Calculation|Solution|Method|Analysis):?\\s*(.*)", RegexOption.IGNORE_CASE)
    val match = stepPattern.find(clean)
    if (match != null) {
        val badge = match.groupValues[1].trim().uppercase()
        val rest = match.groupValues[2].trim()

        var formula: FormattedMathFormula? = null
        var description: AnnotatedString? = null

        if (rest.isNotBlank()) {
            if (isStandaloneMathFormula(rest) || (rest.contains("=") && (rest.contains("/") || rest.contains("^") || rest.contains("·")))) {
                formula = parseMathFormula(rest)
            } else {
                description = parseInlineFormatting(rest, defaultColor)
            }
        }

        return MarkdownElement.MathStepBlock(
            stepBadge = badge,
            title = if (formula != null) "" else "",
            formula = formula,
            description = description
        )
    }

    return null
}

/**
 * Checks if a standalone text line represents a mathematical equation or formula
 */
fun isStandaloneMathFormula(line: String): Boolean {
    val t = line.trim()
    if (t.length < 3 || t.length > 250) return false

    // Explicit formula markers
    if (t.startsWith("Formula:", ignoreCase = true) || t.startsWith("Equation:", ignoreCase = true)) {
        return true
    }

    // Contains LaTeX constructs
    if (t.contains("\\frac") || t.contains("\\sqrt") || t.contains("\\int") || t.contains("\\sum") || t.contains("\\pm")) {
        return true
    }

    // Common formula patterns:
    // e.g. "F = k q1 q2 / r square", "F = k(q1q2)/r^2", "E = mc^2", "a^2 + b^2 = c^2", "v = u + at"
    val isEquation = (t.contains("=") || t.contains("≈") || t.contains("≤") || t.contains("≥")) &&
            !t.contains("http") && !t.contains("package ") && !t.contains("val ") && !t.contains("var ")
    if (isEquation) {
        val parts = t.split(Regex("[=≈≤≥]"))
        if (parts.size >= 2) {
            val left = parts[0].trim()
            val right = parts[1].trim()
            if (left.matches(Regex("^[A-Za-z_\u0370-\u03FF\u1F00-\u1FFF][A-Za-z0-9_\u0370-\u03FF\u1F00-\u1FFF\\(\\)\\s]{0,12}$")) || left.isEmpty()) {
                if (right.contains("/") || right.contains("^") || right.contains("²") || right.contains("³") ||
                    right.contains("+") || right.contains("·") || right.contains("*") || right.contains("√") ||
                    right.contains("square", ignoreCase = true) || right.contains("sqrt", ignoreCase = true) ||
                    right.contains("×") || right.contains("10^") || right.contains("10⁻")
                ) {
                    return true
                }
            }
        }
    }

    return false
}

/**
 * Converts raw math text into clean mathematical Unicode (Greek letters, superscripts, subscripts, operators)
 */
fun cleanMathSymbols(input: String): String {
    return try {
        var s = input

        // 1. Greek letters & LaTeX commands
        val greekMap = mapOf(
            "\\alpha" to "α", "\\beta" to "β", "\\gamma" to "γ", "\\delta" to "δ", "\\Delta" to "Δ",
            "\\epsilon" to "ε", "\\varepsilon" to "ε", "\\zeta" to "ζ", "\\eta" to "η",
            "\\theta" to "θ", "\\Theta" to "Θ", "\\iota" to "ι", "\\kappa" to "κ",
            "\\lambda" to "λ", "\\Lambda" to "Λ", "\\mu" to "μ", "\\nu" to "ν",
            "\\xi" to "ξ", "\\pi" to "π", "\\Pi" to "Π", "\\rho" to "ρ",
            "\\sigma" to "σ", "\\Sigma" to "Σ", "\\tau" to "τ", "\\upsilon" to "υ",
            "\\phi" to "φ", "\\Phi" to "Φ", "\\chi" to "χ", "\\psi" to "ψ", "\\omega" to "ω", "\\Omega" to "Ω",
            "\\mu C" to "μC", "\\mu F" to "μF", "uC" to "μC", "uF" to "μF", "ohm" to "Ω", "\\Omega" to "Ω"
        )
        greekMap.forEach { (tex, sym) -> s = s.replace(tex, sym) }

        // 2. Math operators
        s = s.replace("\\times", "×")
            .replace("\\cdot", "·")
            .replace("\\pm", "±")
            .replace("\\mp", "∓")
            .replace("\\div", "÷")
            .replace("\\neq", "≠")
            .replace("\\leq", "≤")
            .replace("\\geq", "≥")
            .replace("\\approx", "≈")
            .replace("\\equiv", "≡")
            .replace("\\propto", "∝")
            .replace("\\infty", "∞")
            .replace("\\partial", "∂")
            .replace("\\nabla", "∇")
            .replace("\\int", "∫")
            .replace("\\sum", "∑")
            .replace("\\prod", "∏")
            .replace("\\circ", "°")
            .replace("\\left", "")
            .replace("\\right", "")

        // Remove \text{...}, \mathbf{...}, \mathrm{...}
        s = s.replace(Regex("\\\\(text|mathbf|mathrm|mathit)\\{([^}]+)\\}")) { it.groupValues[2] }

        // Square root: \sqrt{...} -> √(...)
        s = s.replace(Regex("\\\\sqrt\\{([^}]+)\\}")) { "√(${it.groupValues[1]})" }
        s = s.replace("\\sqrt", "√")

        // 3. Spoken / textual powers: "r square" / "r squared" -> "r²"
        s = s.replace(Regex("(?i)\\b([a-zA-Z0-9_\\(\\)]+)\\s+squared?\\b")) { "${it.groupValues[1]}²" }
        s = s.replace(Regex("(?i)\\b([a-zA-Z0-9_\\(\\)]+)\\s+cubed?\\b")) { "${it.groupValues[1]}³" }

        // 4. Superscripts (^2, ^{n+1}, 10^-6, 10^9)
        val supMap = mapOf(
            '0' to '⁰', '1' to '¹', '2' to '²', '3' to '³', '4' to '⁴',
            '5' to '⁵', '6' to '⁶', '7' to '⁷', '8' to '⁸', '9' to '⁹',
            '+' to '⁺', '-' to '⁻', '=' to '⁼', '(' to '⁽', ')' to '⁾',
            'n' to 'ⁿ', 'i' to 'ⁱ', 'x' to 'ˣ', 'y' to 'ʸ', 'a' to 'ᵃ', 'b' to 'ᵇ', 'c' to 'ᶜ'
        )
        s = s.replace(Regex("\\^\\{([^}]+)\\}|\\^([0-9nxyabc+\\-\\(\\)])")) { m ->
            val exponent = m.groupValues[1].ifEmpty { m.groupValues[2] }
            exponent.map { supMap[it] ?: it }.joinToString("")
        }

        // 5. Subscripts (_1, _{12})
        val subMap = mapOf(
            '0' to '₀', '1' to '₁', '2' to '₂', '3' to '₃', '4' to '₄',
            '5' to '₅', '6' to '₆', '7' to '₇', '8' to '₈', '9' to '₉',
            '+' to '₊', '-' to '₋', '=' to '₌', '(' to '₍', ')' to '₎',
            'a' to 'ₐ', 'e' to 'ₑ', 'i' to 'ᵢ', 'o' to 'ₒ', 'r' to 'ᵣ', 'u' to 'ᵤ', 'v' to 'ᵥ', 'x' to 'ₓ'
        )
        s = s.replace(Regex("_\\{([^}]+)\\}|_([0-9a-zA-Z+\\-\\(\\)])")) { m ->
            val sub = m.groupValues[1].ifEmpty { m.groupValues[2] }
            sub.map { subMap[it] ?: it }.joinToString("")
        }

        // 6. Natural variable indexing: q1 -> q₁, q2 -> q₂, m1 -> m₁, m2 -> m₂, r1 -> r₁, r2 -> r₂, v0 -> v₀
        s = s.replace(Regex("\\b([qmrFvItxp]\\d)\\b")) { m ->
            val v = m.groupValues[1]
            val letter = v.first()
            val num = v.drop(1)
            "$letter${num.map { subMap[it] ?: it }.joinToString("")}"
        }

        // 7. Scientific notation & multiplication cleanup
        s = s.replace(Regex("(\\d)\\s*\\*\\s*10\\^([\\-\\+]?\\d+)")) { m ->
            val mantissa = m.groupValues[1]
            val exp = m.groupValues[2].map { supMap[it] ?: it }.joinToString("")
            "$mantissa × 10$exp"
        }
        s = s.replace(Regex("(\\d)\\s*\\*\\s*10([⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻]+)")) { m ->
            "${m.groupValues[1]} × 10${m.groupValues[2]}"
        }

        // Multiplication: "*" between variables/numbers -> " · " or " × "
        s = s.replace(Regex("([a-zA-Z0-9_\u0370-\u03FF\u1F00-\u1FFF²³₀-₉\\)])\\s*\\*\\s*([a-zA-Z0-9_\u0370-\u03FF\u1F00-\u1FFF²³₀-₉\\(])")) {
            "${it.groupValues[1]} · ${it.groupValues[2]}"
        }

        s.trim()
    } catch (_: Throwable) {
        input
    }
}

/**
 * Parses and formats math into structured numerator, denominator, prefix, and suffix
 */
fun parseMathFormula(raw: String): FormattedMathFormula {
    return try {
        val clean = raw.trim()

        // Case 1: LaTeX \frac{numerator}{denominator}
        val fracRegex = Regex("(.*?)\\\\frac\\{([^}]+)\\}\\{([^}]+)\\}(.*)", RegexOption.DOT_MATCHES_ALL)
        val fracMatch = fracRegex.find(clean)
        if (fracMatch != null) {
            val prefix = cleanMathSymbols(fracMatch.groupValues[1])
            val numerator = cleanMathSymbols(fracMatch.groupValues[2])
            val denominator = cleanMathSymbols(fracMatch.groupValues[3])
            val suffix = cleanMathSymbols(fracMatch.groupValues[4])
            return FormattedMathFormula(
                rawText = raw,
                prefix = prefix,
                numerator = numerator,
                denominator = denominator,
                suffix = suffix,
                fullCleanText = "$prefix ($numerator) / ($denominator) $suffix".trim(),
                isFraction = true
            )
        }

        // Case 2: Division "/" in equation (e.g. F = k(q1 q2) / r square or F = k q1 q2 / r^2)
        val cleanedText = cleanMathSymbols(clean)
        if (cleanedText.contains("/") && !cleanedText.contains("http")) {
            val slashIndex = cleanedText.indexOf('/')
            val beforeSlash = cleanedText.substring(0, slashIndex).trim()
            val afterSlash = cleanedText.substring(slashIndex + 1).trim()

            // Check if there's an equal sign on the left (e.g. "F = k(q₁q₂)")
            if (beforeSlash.contains("=")) {
                val eqIndex = beforeSlash.indexOf('=')
                val leftSide = beforeSlash.substring(0, eqIndex + 1).trim() // e.g. "F ="
                val numPart = beforeSlash.substring(eqIndex + 1).trim()     // e.g. "k(q₁q₂)" or "k q₁ q₂"

                return FormattedMathFormula(
                    rawText = raw,
                    prefix = leftSide,
                    numerator = numPart,
                    denominator = afterSlash,
                    suffix = "",
                    fullCleanText = "$leftSide $numPart / $afterSlash",
                    isFraction = true
                )
            } else {
                return FormattedMathFormula(
                    rawText = raw,
                    prefix = "",
                    numerator = beforeSlash,
                    denominator = afterSlash,
                    suffix = "",
                    fullCleanText = "$beforeSlash / $afterSlash",
                    isFraction = true
                )
            }
        }

        // Case 3: Standard formula without fraction (e.g. E = mc², v = u + at, a² + b² = c²)
        FormattedMathFormula(
            rawText = raw,
            prefix = "",
            numerator = "",
            denominator = "",
            suffix = "",
            fullCleanText = cleanedText,
            isFraction = false
        )
    } catch (_: Throwable) {
        FormattedMathFormula(
            rawText = raw,
            prefix = "",
            numerator = "",
            denominator = "",
            suffix = "",
            fullCleanText = raw,
            isFraction = false
        )
    }
}

/**
 * Parses inline formatting like bold, italic, inline code, inline math, superscripts, subscripts
 */
fun parseInlineFormatting(text: String, defaultColor: Color): AnnotatedString {
    return try {
        val processed = cleanMathSymbols(text)

        buildAnnotatedString {
            var cursor = 0

            while (cursor < processed.length) {
                // Check for inline math $...$
                if (processed[cursor] == '$') {
                    val nextDollar = processed.indexOf('$', cursor + 1)
                    if (nextDollar != -1) {
                        val mathContent = cleanMathSymbols(processed.substring(cursor + 1, nextDollar))
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontWeight = FontWeight.Medium,
                                color = defaultColor
                            )
                        ) {
                            append(" $mathContent ")
                        }
                        cursor = nextDollar + 1
                        continue
                    }
                }

                // Check for inline code `...`
                if (processed[cursor] == '`') {
                    val nextBacktick = processed.indexOf('`', cursor + 1)
                    if (nextBacktick != -1) {
                        val codeContent = processed.substring(cursor + 1, nextBacktick)
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = Color(0x22888888),
                                color = Color(0xFFC96442),
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp
                            )
                        ) {
                            append(" $codeContent ")
                        }
                        cursor = nextBacktick + 1
                        continue
                    }
                }

                // Check for bold **...**
                if (cursor + 1 < processed.length && processed.substring(cursor, cursor + 2) == "**") {
                    val nextBold = processed.indexOf("**", cursor + 2)
                    if (nextBold != -1) {
                        val boldContent = processed.substring(cursor + 2, nextBold)
                        withStyle(SpanStyle(fontFamily = LatoFontFamily, fontWeight = FontWeight.Bold, color = defaultColor)) {
                            append(boldContent)
                        }
                        cursor = nextBold + 2
                        continue
                    }
                }

                // Check for italic *...*
                if (processed[cursor] == '*' && cursor + 1 < processed.length && processed[cursor + 1] != ' ') {
                    val nextItalic = processed.indexOf('*', cursor + 1)
                    if (nextItalic != -1) {
                        val italicContent = processed.substring(cursor + 1, nextItalic)
                        withStyle(SpanStyle(fontFamily = LatoFontFamily, fontStyle = FontStyle.Italic, color = defaultColor)) {
                            append(italicContent)
                        }
                        cursor = nextItalic + 1
                        continue
                    }
                }

                // Normal character
                append(processed[cursor])
                cursor++
            }
        }
    } catch (_: Throwable) {
        AnnotatedString(text)
    }
}
