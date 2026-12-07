package com.example.engine

enum class DiagnosticSeverity { ERROR, WARNING }

data class CodeDiagnostic(
    val line: Int,
    val column: Int = 1,
    val message: String,
    val severity: DiagnosticSeverity = DiagnosticSeverity.ERROR
)

object DiagnosticsEngine {

    fun analyze(code: String, profile: LanguageProfile): List<CodeDiagnostic> {
        if (code.isBlank()) return emptyList()
        val diagnostics = mutableListOf<CodeDiagnostic>()

        if (profile.runtimeEngineId != "markdown") {
            diagnostics.addAll(checkDelimitersAndStrings(code, profile))
        }

        when (profile.runtimeEngineId) {
            "python" -> diagnostics.addAll(checkPython(code))
            "javascript" -> diagnostics.addAll(checkJavaScript(code))
            "java" -> diagnostics.addAll(checkJava(code))
            "c_lang" -> diagnostics.addAll(checkCLike(code, requireMain = true, lang = "C"))
            "cpp_lang" -> diagnostics.addAll(checkCLike(code, requireMain = true, lang = "C++"))
            "csharp_lang" -> diagnostics.addAll(checkCLike(code, requireMain = false, lang = "C#"))
            "json" -> diagnostics.addAll(ExtraRuntimes.validateJson(code))
            "lua" -> diagnostics.addAll(checkLua(code))
            "sql" -> diagnostics.addAll(checkSql(code))
        }

        return diagnostics
            .distinctBy { "${it.line}:${it.message}" }
            .sortedWith(compareBy<CodeDiagnostic> { it.severity }.thenBy { it.line })
    }

    private fun checkDelimitersAndStrings(code: String, profile: LanguageProfile): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        data class BracketEntry(val ch: Char, val line: Int, val col: Int)
        val stack = ArrayDeque<BracketEntry>()
        val pairs = mapOf(')' to '(', '}' to '{', ']' to '[')
        val lineComment = profile.lineComment
        val blockStart = profile.blockCommentStart
        val blockEnd = profile.blockCommentEnd

        var i = 0
        var line = 1
        var col = 1
        val n = code.length

        while (i < n) {
            val ch = code[i]
            if (ch == '\n') { line++; col = 1; i++; continue }
            if (blockStart.isNotEmpty() && code.startsWith(blockStart, i)) {
                val endIdx = code.indexOf(blockEnd, i + blockStart.length)
                if (endIdx < 0) {
                    issues.add(CodeDiagnostic(line, col, "Unterminated block comment '$blockStart'"))
                    break
                }
                for (k in i until endIdx + blockEnd.length) {
                    if (code[k] == '\n') { line++; col = 1 } else col++
                }
                i = endIdx + blockEnd.length
                continue
            }
            if (lineComment.isNotEmpty() && code.startsWith(lineComment, i)) {
                val nl = code.indexOf('\n', i)
                if (nl < 0) break
                i = nl
                continue
            }
            if (ch == '"' || ch == '\'' || (ch == '`' && profile.runtimeEngineId == "javascript")) {
                val startLine = line
                val startCol = col
                if ((ch == '"' || ch == '\'') && i + 2 < n && code[i + 1] == ch && code[i + 2] == ch) {
                    val close = code.indexOf("$ch$ch$ch", i + 3)
                    if (close < 0) {
                        issues.add(CodeDiagnostic(startLine, startCol, "Unterminated triple-quoted string"))
                        break
                    }
                    for (k in i until close + 3) {
                        if (code[k] == '\n') { line++; col = 1 } else col++
                    }
                    i = close + 3
                    continue
                }
                var j = i + 1
                var closed = false
                while (j < n) {
                    val c2 = code[j]
                    if (c2 == '\\' && j + 1 < n) { j += 2; col += 2; continue }
                    if (c2 == ch) { closed = true; j++; col++; break }
                    if (c2 == '\n') {
                        if (ch != '`') break
                        line++; col = 1; j++; continue
                    }
                    j++; col++
                }
                if (!closed) issues.add(CodeDiagnostic(startLine, startCol, "Unterminated string literal"))
                i = j
                continue
            }
            when (ch) {
                '(', '{', '[' -> stack.addLast(BracketEntry(ch, line, col))
                ')', '}', ']' -> {
                    val expected = pairs[ch]
                    if (stack.isEmpty()) {
                        issues.add(CodeDiagnostic(line, col, "Unexpected closing '$ch'"))
                    } else if (stack.last().ch != expected) {
                        val open = stack.removeLast()
                        issues.add(CodeDiagnostic(line, col, "Mismatched '$ch' (matches '${open.ch}' at line ${open.line})"))
                    } else {
                        stack.removeLast()
                    }
                }
            }
            i++
            col++
        }
        while (stack.isNotEmpty()) {
            val open = stack.removeLast()
            issues.add(CodeDiagnostic(open.line, open.col, "Unclosed '${open.ch}'"))
        }
        return issues
    }

    private fun checkPython(code: String): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        val blockStarters = Regex("""^(def|class|if|elif|else|for|while|try|except|finally|with)\b""")
        val lines = code.lines()

        lines.forEachIndexed { idx, raw ->
            val lineNum = idx + 1
            val stripped = stripInlineComment(raw, "#").trim()
            if (stripped.isEmpty()) return@forEachIndexed
            if (blockStarters.containsMatchIn(stripped) && !stripped.endsWith(":")) {
                issues.add(CodeDiagnostic(lineNum, stripped.length, "SyntaxError: expected ':' at end of block statement"))
            }
            if (raw.startsWith("\t") && lines.any { it.startsWith("    ") }) {
                issues.add(CodeDiagnostic(lineNum, 1, "TabError: inconsistent use of tabs and spaces", DiagnosticSeverity.WARNING))
            }
            if (stripped.endsWith(";")) {
                issues.add(CodeDiagnostic(lineNum, stripped.length, "Unnecessary semicolon in Python", DiagnosticSeverity.WARNING))
            }
        }
        if (issues.none { it.severity == DiagnosticSeverity.ERROR }) {
            PythonInterpreter.validateSyntax(code)?.let { issues.add(it) }
        }
        return issues
    }

    private fun checkJavaScript(code: String): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        code.lines().forEachIndexed { idx, raw ->
            val trimmed = stripInlineComment(raw, "//").trim()
            if (trimmed.contains(" == ") && !trimmed.contains("===")) {
                issues.add(CodeDiagnostic(idx + 1, trimmed.indexOf("==") + 1, "Prefer strict equality '===' over '=='", DiagnosticSeverity.WARNING))
            }
        }
        if (issues.none { it.severity == DiagnosticSeverity.ERROR }) {
            JavaScriptInterpreter.validateSyntax(code)?.let { issues.add(it) }
        }
        return issues
    }

    private fun checkJava(code: String): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        if (!Regex("""\bclass\s+[A-Za-z_]\w*""").containsMatchIn(code)) {
            issues.add(CodeDiagnostic(1, 1, "Java source must declare a class (e.g. 'public class Main')"))
        }
        issues.addAll(checkSemicolons(code))
        if (issues.none { it.severity == DiagnosticSeverity.ERROR }) {
            JavaInterpreter.validateSyntax(code)?.let { issues.add(it) }
        }
        return issues
    }

    private fun checkCLike(code: String, requireMain: Boolean, lang: String): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        if (requireMain && !Regex("""\bmain\s*\(""").containsMatchIn(code)) {
            issues.add(CodeDiagnostic(1, 1, "$lang program missing entry point 'int main()'", DiagnosticSeverity.WARNING))
        }
        issues.addAll(checkSemicolons(code))
        return issues
    }

    private fun checkSemicolons(code: String): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        code.lines().forEachIndexed { idx, raw ->
            val trimmed = stripInlineComment(raw, "//").trim()
            if (trimmed.isEmpty() || trimmed.startsWith("/*") || trimmed.startsWith("*") || trimmed.startsWith("#") || trimmed.startsWith("@") || trimmed.startsWith("[")) {
                return@forEachIndexed
            }
            val needsSemi = !trimmed.endsWith(";") &&
                !trimmed.endsWith("{") &&
                !trimmed.endsWith("}") &&
                !trimmed.endsWith(",") &&
                !trimmed.endsWith(":") &&
                !trimmed.startsWith("if") &&
                !trimmed.startsWith("else") &&
                !trimmed.startsWith("for") &&
                !trimmed.startsWith("foreach") &&
                !trimmed.startsWith("while") &&
                !trimmed.startsWith("public class") &&
                !trimmed.startsWith("class ") &&
                !trimmed.startsWith("namespace ") &&
                !trimmed.startsWith("struct ") &&
                !trimmed.startsWith("try") &&
                !trimmed.startsWith("catch") &&
                !trimmed.endsWith(")")
            if (needsSemi) {
                issues.add(CodeDiagnostic(idx + 1, trimmed.length, "error: ';' expected"))
            }
        }
        return issues
    }

    private fun checkLua(code: String): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        var openBlocks = 0
        val opener = Regex("""\b(function|if|for|while)\b""")
        val closer = Regex("""\bend\b""")
        code.lines().forEachIndexed { idx, raw ->
            val clean = stripInlineComment(raw, "--")
            openBlocks += opener.findAll(clean).count()
            openBlocks -= closer.findAll(clean).count()
            if (openBlocks < 0) {
                issues.add(CodeDiagnostic(idx + 1, 1, "Unexpected 'end' without matching block opener"))
                openBlocks = 0
            }
        }
        if (openBlocks > 0) {
            issues.add(CodeDiagnostic(code.lines().size, 1, "Missing $openBlocks 'end' keyword(s)"))
        }
        return issues
    }

    private fun checkSql(code: String): List<CodeDiagnostic> {
        val issues = mutableListOf<CodeDiagnostic>()
        val trimmed = code.trim()
        if (trimmed.isNotEmpty() && !trimmed.endsWith(";")) {
            issues.add(CodeDiagnostic(code.lines().size, 1, "SQL statement should end with ';'", DiagnosticSeverity.WARNING))
        }
        return issues
    }

    private fun stripInlineComment(line: String, marker: String): String {
        var inSingle = false
        var inDouble = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) { i += 2; continue }
            if (ch == '\'' && !inDouble) inSingle = !inSingle
            if (ch == '"' && !inSingle) inDouble = !inDouble
            if (!inSingle && !inDouble && line.startsWith(marker, i)) return line.substring(0, i)
            i++
        }
        return line
    }
}
