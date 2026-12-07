package com.example.engine

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import com.example.ui.theme.SyntaxColors

class SyntaxHighlightTransformation(
    private val profile: LanguageProfile,
    private val colors: SyntaxColors,
    private val diagnostics: List<CodeDiagnostic>
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val highlighted = SyntaxHighlighter.highlight(
            code = text.text,
            profile = profile,
            colors = colors,
            diagnostics = diagnostics
        )
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

object SyntaxHighlighter {

    fun highlight(
        code: String,
        profile: LanguageProfile,
        colors: SyntaxColors,
        diagnostics: List<CodeDiagnostic> = emptyList()
    ): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")

        val isSql = profile.runtimeEngineId == "sql"
        val isMarkdown = profile.runtimeEngineId == "markdown"
        val keywordSet = if (isSql) profile.keywords.map { it.uppercase() }.toSet() else profile.keywords

        return buildAnnotatedString {
            append(code)
            addStyle(SpanStyle(color = colors.plainText), 0, code.length)

            if (isMarkdown) {
                highlightMarkdown(code, colors)
                applyDiagnosticUnderlines(code, diagnostics, colors)
                return@buildAnnotatedString
            }

            val n = code.length
            var i = 0
            val lineComment = profile.lineComment
            val blockStart = profile.blockCommentStart
            val blockEnd = profile.blockCommentEnd

            while (i < n) {
                val c = code[i]

                // Block comment
                if (blockStart.isNotEmpty() && code.startsWith(blockStart, i)) {
                    val endIdx = code.indexOf(blockEnd, i + blockStart.length)
                    val stop = if (endIdx >= 0) endIdx + blockEnd.length else n
                    addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), i, stop)
                    i = stop
                    continue
                }

                // Line comment
                if (lineComment.isNotEmpty() && code.startsWith(lineComment, i)) {
                    val nl = code.indexOf('\n', i)
                    val stop = if (nl >= 0) nl else n
                    addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), i, stop)
                    i = stop
                    continue
                }

                // Preprocessor / decorator (@Override, #include)
                if ((c == '@' && i + 1 < n && code[i + 1].isLetter()) ||
                    (c == '#' && lineComment != "#" && i + 1 < n && code[i + 1].isLetter())
                ) {
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_')) j++
                    addStyle(SpanStyle(color = colors.annotation, fontWeight = FontWeight.Medium), i, j)
                    i = j
                    continue
                }

                // String literals ('...', "...", `...`, f"...")
                val isFString = (c == 'f' || c == 'r') && i + 1 < n && (code[i + 1] == '"' || code[i + 1] == '\'') &&
                    (i == 0 || !code[i - 1].isLetterOrDigit() && code[i - 1] != '_')
                if (isFString || c == '"' || c == '\'' || c == '`') {
                    val start = i
                    val quote = if (isFString) {
                        i++
                        code[i]
                    } else {
                        c
                    }
                    // Triple quotes check
                    if ((quote == '"' || quote == '\'') && i + 2 < n && code[i + 1] == quote && code[i + 2] == quote) {
                        val close = code.indexOf("$quote$quote$quote", i + 3)
                        val stop = if (close >= 0) close + 3 else n
                        addStyle(SpanStyle(color = colors.string), start, stop)
                        i = stop
                        continue
                    }
                    var j = i + 1
                    while (j < n) {
                        val ch = code[j]
                        if (ch == '\\' && j + 1 < n) {
                            j += 2
                            continue
                        }
                        if (ch == quote) {
                            j++
                            break
                        }
                        if (ch == '\n' && quote != '`') break
                        j++
                    }
                    addStyle(SpanStyle(color = colors.string), start, j)
                    i = j
                    continue
                }

                // Numbers
                if (c.isDigit() || (c == '.' && i + 1 < n && code[i + 1].isDigit())) {
                    val start = i
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                    addStyle(SpanStyle(color = colors.number), start, j)
                    i = j
                    continue
                }

                // Identifiers / Keywords / Types / Functions
                if (c.isLetter() || c == '_' || c == '$') {
                    val start = i
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '$')) j++
                    val word = code.substring(start, j)
                    val lookup = if (isSql) word.uppercase() else word
                    var k = j
                    while (k < n && code[k] == ' ') k++
                    val followedByParen = k < n && code[k] == '('

                    when {
                        lookup in keywordSet -> {
                            addStyle(SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium), start, j)
                        }
                        followedByParen -> {
                            addStyle(SpanStyle(color = colors.function), start, j)
                        }
                        word[0].isUpperCase() && word.any { it.isLowerCase() } -> {
                            addStyle(SpanStyle(color = colors.type), start, j)
                        }
                    }
                    i = j
                    continue
                }

                // Operators & punctuation
                if (c in "+-*/%=<>!&|^~?:;{}()[].,") {
                    addStyle(SpanStyle(color = colors.operator), i, i + 1)
                }
                i++
            }

            applyDiagnosticUnderlines(code, diagnostics, colors)
        }
    }

    private fun AnnotatedString.Builder.highlightMarkdown(code: String, colors: SyntaxColors) {
        var lineStart = 0
        val lines = code.split('\n')
        for (line in lines) {
            val lineEnd = lineStart + line.length
            val trimmed = line.trimStart()
            when {
                trimmed.startsWith("#") -> {
                    addStyle(SpanStyle(color = colors.function, fontWeight = FontWeight.Bold), lineStart, lineEnd)
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    val bulletIdx = lineStart + line.indexOfFirst { it == '-' || it == '*' }
                    addStyle(SpanStyle(color = colors.keyword, fontWeight = FontWeight.Bold), bulletIdx, bulletIdx + 1)
                }
                trimmed.startsWith("```") -> {
                    addStyle(SpanStyle(color = colors.comment), lineStart, lineEnd)
                }
            }
            // Inline backticks
            var idx = line.indexOf('`')
            while (idx >= 0) {
                val close = line.indexOf('`', idx + 1)
                if (close > idx) {
                    addStyle(SpanStyle(color = colors.string), lineStart + idx, lineStart + close + 1)
                    idx = line.indexOf('`', close + 1)
                } else {
                    break
                }
            }
            lineStart = lineEnd + 1
        }
    }

    private fun AnnotatedString.Builder.applyDiagnosticUnderlines(
        code: String,
        diagnostics: List<CodeDiagnostic>,
        colors: SyntaxColors
    ) {
        if (diagnostics.isEmpty()) return
        val lineStarts = mutableListOf(0)
        code.forEachIndexed { idx, ch ->
            if (ch == '\n') lineStarts.add(idx + 1)
        }
        for (diag in diagnostics) {
            val lineIdx = (diag.line - 1).coerceIn(0, lineStarts.lastIndex)
            val start = lineStarts[lineIdx]
            val rawEnd = if (lineIdx + 1 < lineStarts.size) lineStarts[lineIdx + 1] - 1 else code.length
            val trimmedStart = (start until rawEnd).firstOrNull { !code[it].isWhitespace() } ?: start
            val end = rawEnd.coerceAtLeast(trimmedStart)
            if (trimmedStart < end && end <= code.length) {
                val underlineColor = if (diag.severity == DiagnosticSeverity.ERROR) {
                    colors.errorUnderline
                } else {
                    colors.warningUnderline
                }
                addStyle(
                    SpanStyle(
                        textDecoration = TextDecoration.Underline,
                        background = underlineColor.copy(alpha = 0.14f)
                    ),
                    trimmedStart,
                    end
                )
            }
        }
    }
}
