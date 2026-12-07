package com.example.engine

internal class PyError(val line: Int, message: String) : RuntimeException(message)

internal enum class PyTokType {
    IDENT, NUMBER, STRING, FSTRING,
    NEWLINE, INDENT, DEDENT, EOF,
    LPAREN, RPAREN, LBRACK, RBRACK, LBRACE, RBRACE,
    COMMA, COLON, DOT, SEMICOLON, AT, ARROW,
    PLUS, MINUS, STAR, SLASH, DSLASH, PERCENT, POW,
    AMP, PIPE, CARET, TILDE, LSHIFT, RSHIFT,
    ASSIGN, PLUSEQ, MINUSEQ, STAREQ, SLASHEQ, DSLASHEQ, PERCENTEQ, POWEQ,
    AMPEQ, PIPEEQ, CARETEQ, LSHIFTEQ, RSHIFTEQ,
    EQ, NEQ, LT, LTE, GT, GTE,
    KW_CLASS, KW_DEF, KW_RETURN, KW_IF, KW_ELIF, KW_ELSE, KW_WHILE, KW_FOR, KW_IN,
    KW_BREAK, KW_CONTINUE, KW_PASS, KW_AND, KW_OR, KW_NOT, KW_IS,
    KW_TRUE, KW_FALSE, KW_NONE, KW_IMPORT, KW_FROM, KW_AS,
    KW_TRY, KW_EXCEPT, KW_FINALLY, KW_RAISE, KW_WITH, KW_LAMBDA,
    KW_DEL, KW_ASSERT, KW_GLOBAL, KW_NONLOCAL, KW_YIELD
}

internal data class PyTok(val type: PyTokType, val text: String, val line: Int)

internal data class PyParam(
    val name: String,
    val defaultExpr: PyExpr? = null,
    val isVarArg: Boolean = false,
    val isKwArg: Boolean = false
)

internal data class PyCallArg(
    val name: String? = null, // non-null for keyword argument
    val value: PyExpr,
    val isStar: Boolean = false,
    val isDoubleStar: Boolean = false
)

internal sealed interface PyTarget {
    val line: Int
    data class Name(val name: String, override val line: Int) : PyTarget
    data class Attr(val obj: PyExpr, val name: String, override val line: Int) : PyTarget
    data class Index(val obj: PyExpr, val index: PyExpr, override val line: Int) : PyTarget
    data class TupleTarget(val elements: List<PyTarget>, override val line: Int) : PyTarget
}

internal data class PyCompClause(
    val target: PyTarget,
    val iterable: PyExpr,
    val filters: List<PyExpr>
)

internal sealed interface PyExpr {
    val line: Int
    data class Literal(val value: Any?, override val line: Int) : PyExpr
    data class FString(val raw: String, override val line: Int) : PyExpr
    data class Var(val name: String, override val line: Int) : PyExpr
    data class ListLit(val items: List<PyExpr>, override val line: Int) : PyExpr
    data class TupleLit(val items: List<PyExpr>, override val line: Int) : PyExpr
    data class SetLit(val items: List<PyExpr>, override val line: Int) : PyExpr
    data class DictLit(val entries: List<Pair<PyExpr, PyExpr>>, override val line: Int) : PyExpr
    data class ListComp(val expr: PyExpr, val clauses: List<PyCompClause>, override val line: Int) : PyExpr
    data class SetComp(val expr: PyExpr, val clauses: List<PyCompClause>, override val line: Int) : PyExpr
    data class DictComp(val keyExpr: PyExpr, val valExpr: PyExpr, val clauses: List<PyCompClause>, override val line: Int) : PyExpr
    data class Unary(val op: String, val right: PyExpr, override val line: Int) : PyExpr
    data class Binary(val left: PyExpr, val op: String, val right: PyExpr, override val line: Int) : PyExpr
    data class CompareChain(val first: PyExpr, val ops: List<Pair<String, PyExpr>>, override val line: Int) : PyExpr
    data class Ternary(val trueExpr: PyExpr, val cond: PyExpr, val falseExpr: PyExpr, override val line: Int) : PyExpr
    data class Lambda(val params: List<PyParam>, val body: PyExpr, override val line: Int) : PyExpr
    data class Call(val callee: PyExpr, val args: List<PyCallArg>, override val line: Int) : PyExpr
    data class Attr(val obj: PyExpr, val name: String, override val line: Int) : PyExpr
    data class Index(
        val obj: PyExpr,
        val start: PyExpr?,
        val end: PyExpr?,
        val step: PyExpr?,
        val isSlice: Boolean,
        override val line: Int
    ) : PyExpr
}

internal sealed interface PyStmt {
    val line: Int
    data class ExprStmt(val expr: PyExpr, override val line: Int) : PyStmt
    data class Assign(val targets: List<PyTarget>, val op: String, val value: PyExpr, override val line: Int) : PyStmt
    data class IfStmt(
        val branches: List<Pair<PyExpr, List<PyStmt>>>,
        val elseBody: List<PyStmt>,
        override val line: Int
    ) : PyStmt
    data class WhileStmt(val cond: PyExpr, val body: List<PyStmt>, val elseBody: List<PyStmt>, override val line: Int) : PyStmt
    data class ForStmt(val target: PyTarget, val iterable: PyExpr, val body: List<PyStmt>, val elseBody: List<PyStmt>, override val line: Int) : PyStmt
    data class FuncDef(
        val name: String,
        val params: List<PyParam>,
        val body: List<PyStmt>,
        val decorators: List<PyExpr> = emptyList(),
        override val line: Int
    ) : PyStmt
    data class ClassDef(
        val name: String,
        val bases: List<PyExpr>,
        val body: List<PyStmt>,
        val decorators: List<PyExpr> = emptyList(),
        override val line: Int
    ) : PyStmt
    data class ReturnStmt(val value: PyExpr?, override val line: Int) : PyStmt
    data class BreakStmt(override val line: Int) : PyStmt
    data class ContinueStmt(override val line: Int) : PyStmt
    data class PassStmt(override val line: Int) : PyStmt
    data class ImportStmt(val modules: List<Pair<String, String?>>, override val line: Int) : PyStmt
    data class FromImportStmt(val module: String, val names: List<Pair<String, String?>>, override val line: Int) : PyStmt
    data class ExceptClause(val excType: String?, val varName: String?, val body: List<PyStmt>)
    data class TryStmt(
        val tryBody: List<PyStmt>,
        val exceptClauses: List<ExceptClause>,
        val elseBody: List<PyStmt>,
        val finallyBody: List<PyStmt>,
        override val line: Int
    ) : PyStmt
    data class RaiseStmt(val expr: PyExpr?, override val line: Int) : PyStmt
    data class AssertStmt(val cond: PyExpr, val msg: PyExpr?, override val line: Int) : PyStmt
    data class DelStmt(val target: PyTarget, override val line: Int) : PyStmt
    data class WithStmt(val expr: PyExpr, val varName: String?, val body: List<PyStmt>, override val line: Int) : PyStmt
    data class GlobalStmt(val names: List<String>, override val line: Int) : PyStmt
}

internal object PythonLexer {
    private val keywords = mapOf(
        "class" to PyTokType.KW_CLASS,
        "def" to PyTokType.KW_DEF,
        "return" to PyTokType.KW_RETURN,
        "if" to PyTokType.KW_IF,
        "elif" to PyTokType.KW_ELIF,
        "else" to PyTokType.KW_ELSE,
        "while" to PyTokType.KW_WHILE,
        "for" to PyTokType.KW_FOR,
        "in" to PyTokType.KW_IN,
        "break" to PyTokType.KW_BREAK,
        "continue" to PyTokType.KW_CONTINUE,
        "pass" to PyTokType.KW_PASS,
        "and" to PyTokType.KW_AND,
        "or" to PyTokType.KW_OR,
        "not" to PyTokType.KW_NOT,
        "is" to PyTokType.KW_IS,
        "True" to PyTokType.KW_TRUE,
        "False" to PyTokType.KW_FALSE,
        "None" to PyTokType.KW_NONE,
        "import" to PyTokType.KW_IMPORT,
        "from" to PyTokType.KW_FROM,
        "as" to PyTokType.KW_AS,
        "try" to PyTokType.KW_TRY,
        "except" to PyTokType.KW_EXCEPT,
        "finally" to PyTokType.KW_FINALLY,
        "raise" to PyTokType.KW_RAISE,
        "with" to PyTokType.KW_WITH,
        "lambda" to PyTokType.KW_LAMBDA,
        "del" to PyTokType.KW_DEL,
        "assert" to PyTokType.KW_ASSERT,
        "global" to PyTokType.KW_GLOBAL,
        "nonlocal" to PyTokType.KW_NONLOCAL,
        "yield" to PyTokType.KW_YIELD
    )

    fun tokenize(rawCode: String): List<PyTok> {
        val code = rawCode.replace("\r\n", "\n").replace("\r", "\n")
        val tokens = mutableListOf<PyTok>()
        val indentStack = ArrayDeque<Int>().apply { addLast(0) }
        var bracketDepth = 0
        var i = 0
        var line = 1
        var atLineStart = true
        val n = code.length

        while (i < n) {
            if (atLineStart) {
                var indent = 0
                var j = i
                while (j < n && (code[j] == ' ' || code[j] == '\t')) {
                    indent += if (code[j] == '\t') 4 else 1
                    j++
                }
                if (j >= n) break
                if (code[j] == '\n') {
                    i = j + 1
                    line++
                    continue
                }
                if (code[j] == '#') {
                    while (j < n && code[j] != '\n') j++
                    i = if (j < n) j + 1 else n
                    line++
                    continue
                }
                i = j
                atLineStart = false
                if (bracketDepth == 0) {
                    if (indent > indentStack.last()) {
                        indentStack.addLast(indent)
                        tokens.add(PyTok(PyTokType.INDENT, "", line))
                    } else {
                        while (indent < indentStack.last()) {
                            indentStack.removeLast()
                            tokens.add(PyTok(PyTokType.DEDENT, "", line))
                        }
                        if (indent != indentStack.last()) {
                            throw PyError(line, "IndentationError: unindent does not match any outer indentation level")
                        }
                    }
                }
            }

            if (i >= n) break
            val c = code[i]

            if (c == ' ' || c == '\t') { i++; continue }

            // Explicit line continuation with backslash
            if (c == '\\' && i + 1 < n && code[i + 1] == '\n') {
                i += 2
                line++
                continue
            }

            if (c == '#') {
                while (i < n && code[i] != '\n') i++
                continue
            }

            if (c == '\n') {
                if (bracketDepth == 0 && tokens.isNotEmpty() && tokens.last().type != PyTokType.NEWLINE && tokens.last().type != PyTokType.INDENT) {
                    tokens.add(PyTok(PyTokType.NEWLINE, "\n", line))
                }
                i++
                line++
                atLineStart = true
                continue
            }

            // String prefixes: f, r, b, u, fr, rf
            if (isStringPrefixStart(code, i)) {
                val prefixStart = i
                var p = i
                while (p < n && code[p].lowercaseChar() in setOf('f', 'r', 'b', 'u') && p - prefixStart < 2) p++
                val prefix = code.substring(prefixStart, p).lowercase()
                val quote = code[p]
                val isTriple = p + 2 < n && code[p + 1] == quote && code[p + 2] == quote
                val isRaw = 'r' in prefix
                val isF = 'f' in prefix
                val (strVal, nextPos, newLine) = readString(code, p, quote, isTriple, isRaw, line)
                tokens.add(PyTok(if (isF) PyTokType.FSTRING else PyTokType.STRING, strVal, line))
                i = nextPos
                line = newLine
                continue
            }

            if (c == '"' || c == '\'') {
                val isTriple = i + 2 < n && code[i + 1] == c && code[i + 2] == c
                val (strVal, nextPos, newLine) = readString(code, i, c, isTriple, isRaw = false, line)
                tokens.add(PyTok(PyTokType.STRING, strVal, line))
                i = nextPos
                line = newLine
                continue
            }

            if (c.isDigit() || (c == '.' && i + 1 < n && code[i + 1].isDigit())) {
                val start = i
                if (c == '0' && i + 1 < n && code[i + 1].lowercaseChar() in setOf('x', 'b', 'o')) {
                    i += 2
                    while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                } else {
                    var hasDot = c == '.'
                    if (hasDot) i++
                    while (i < n && (code[i].isDigit() || code[i] == '_' || (code[i] == '.' && !hasDot))) {
                        if (code[i] == '.') hasDot = true
                        i++
                    }
                    if (i < n && (code[i] == 'e' || code[i] == 'E')) {
                        i++
                        if (i < n && (code[i] == '+' || code[i] == '-')) i++
                        while (i < n && (code[i].isDigit() || code[i] == '_')) i++
                    }
                }
                tokens.add(PyTok(PyTokType.NUMBER, code.substring(start, i).replace("_", ""), line))
                continue
            }

            if (c.isLetter() || c == '_') {
                val start = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                val word = code.substring(start, i)
                tokens.add(PyTok(keywords[word] ?: PyTokType.IDENT, word, line))
                continue
            }

            val three = if (i + 2 < n) code.substring(i, i + 3) else ""
            val threeType = when (three) {
                "//=" -> PyTokType.DSLASHEQ
                "**=" -> PyTokType.POWEQ
                "<<=" -> PyTokType.LSHIFTEQ
                ">>=" -> PyTokType.RSHIFTEQ
                else -> null
            }
            if (threeType != null) {
                tokens.add(PyTok(threeType, three, line))
                i += 3
                continue
            }

            val two = if (i + 1 < n) code.substring(i, i + 2) else ""
            val twoType = when (two) {
                "==" -> PyTokType.EQ
                "!=" -> PyTokType.NEQ
                "<=" -> PyTokType.LTE
                ">=" -> PyTokType.GTE
                "**" -> PyTokType.POW
                "//" -> PyTokType.DSLASH
                "<<" -> PyTokType.LSHIFT
                ">>" -> PyTokType.RSHIFT
                "+=" -> PyTokType.PLUSEQ
                "-=" -> PyTokType.MINUSEQ
                "*=" -> PyTokType.STAREQ
                "/=" -> PyTokType.SLASHEQ
                "%=" -> PyTokType.PERCENTEQ
                "&=" -> PyTokType.AMPEQ
                "|=" -> PyTokType.PIPEEQ
                "^=" -> PyTokType.CARETEQ
                "->" -> PyTokType.ARROW
                else -> null
            }
            if (twoType != null) {
                tokens.add(PyTok(twoType, two, line))
                i += 2
                continue
            }

            val oneType = when (c) {
                '(' -> { bracketDepth++; PyTokType.LPAREN }
                ')' -> { bracketDepth = (bracketDepth - 1).coerceAtLeast(0); PyTokType.RPAREN }
                '[' -> { bracketDepth++; PyTokType.LBRACK }
                ']' -> { bracketDepth = (bracketDepth - 1).coerceAtLeast(0); PyTokType.RBRACK }
                '{' -> { bracketDepth++; PyTokType.LBRACE }
                '}' -> { bracketDepth = (bracketDepth - 1).coerceAtLeast(0); PyTokType.RBRACE }
                ',' -> PyTokType.COMMA
                ':' -> PyTokType.COLON
                '.' -> PyTokType.DOT
                ';' -> PyTokType.SEMICOLON
                '@' -> PyTokType.AT
                '+' -> PyTokType.PLUS
                '-' -> PyTokType.MINUS
                '*' -> PyTokType.STAR
                '/' -> PyTokType.SLASH
                '%' -> PyTokType.PERCENT
                '&' -> PyTokType.AMP
                '|' -> PyTokType.PIPE
                '^' -> PyTokType.CARET
                '~' -> PyTokType.TILDE
                '=' -> PyTokType.ASSIGN
                '<' -> PyTokType.LT
                '>' -> PyTokType.GT
                else -> throw PyError(line, "SyntaxError: unexpected character '$c'")
            }
            tokens.add(PyTok(oneType, c.toString(), line))
            i++
        }

        if (tokens.isNotEmpty() && tokens.last().type != PyTokType.NEWLINE) {
            tokens.add(PyTok(PyTokType.NEWLINE, "\n", line))
        }
        while (indentStack.size > 1) {
            indentStack.removeLast()
            tokens.add(PyTok(PyTokType.DEDENT, "", line))
        }
        tokens.add(PyTok(PyTokType.EOF, "", line))
        return tokens
    }

    private fun isStringPrefixStart(code: String, pos: Int): Boolean {
        val n = code.length
        val c1 = code[pos].lowercaseChar()
        if (c1 !in setOf('f', 'r', 'b', 'u')) return false
        if (pos + 1 < n && (code[pos + 1] == '"' || code[pos + 1] == '\'')) return true
        if (pos + 2 < n) {
            val c2 = code[pos + 1].lowercaseChar()
            if (c2 in setOf('f', 'r', 'b', 'u') && c2 != c1 && (code[pos + 2] == '"' || code[pos + 2] == '\'')) {
                return true
            }
        }
        return false
    }

    private fun readString(
        code: String,
        quotePos: Int,
        quote: Char,
        isTriple: Boolean,
        isRaw: Boolean,
        startLine: Int
    ): Triple<String, Int, Int> {
        val sb = StringBuilder()
        var i = quotePos + if (isTriple) 3 else 1
        var line = startLine
        val n = code.length
        while (i < n) {
            val ch = code[i]
            if (!isRaw && ch == '\\' && i + 1 < n) {
                val next = code[i + 1]
                when (next) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    'r' -> sb.append('\r')
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    '\'' -> sb.append('\'')
                    '0' -> sb.append('\u0000')
                    '\n' -> line++
                    else -> { sb.append('\\'); sb.append(next) }
                }
                i += 2
                continue
            }
            if (isTriple) {
                if (ch == quote && i + 2 < n && code[i + 1] == quote && code[i + 2] == quote) {
                    return Triple(sb.toString(), i + 3, line)
                }
                if (ch == '\n') line++
                sb.append(ch)
                i++
            } else {
                if (ch == quote) return Triple(sb.toString(), i + 1, line)
                if (ch == '\n') throw PyError(startLine, "SyntaxError: unterminated string literal")
                sb.append(ch)
                i++
            }
        }
        throw PyError(startLine, "SyntaxError: unterminated string literal")
    }
}

internal class PythonParser(private val tokens: List<PyTok>) {
    private var pos = 0

    private fun peek(offset: Int = 0): PyTok = tokens.getOrElse(pos + offset) { tokens.last() }
    private fun advance(): PyTok = tokens[pos++]
    private fun match(type: PyTokType): Boolean {
        if (peek().type == type) { pos++; return true }
        return false
    }
    private fun expect(type: PyTokType, msg: String): PyTok {
        if (peek().type == type) return advance()
        val got = when (peek().type) {
            PyTokType.NEWLINE -> "end of line"
            PyTokType.EOF -> "end of file"
            PyTokType.INDENT -> "indent"
            PyTokType.DEDENT -> "dedent"
            else -> "'${peek().text}'"
        }
        throw PyError(peek().line, "SyntaxError: $msg (got $got)")
    }

    fun parseProgram(): List<PyStmt> {
        val stmts = mutableListOf<PyStmt>()
        while (peek().type != PyTokType.EOF) {
            while (match(PyTokType.NEWLINE) || match(PyTokType.SEMICOLON)) Unit
            if (peek().type == PyTokType.EOF) break
            stmts.addAll(parseStmtList())
        }
        return stmts
    }

    private fun parseSuite(): List<PyStmt> {
        expect(PyTokType.COLON, "expected ':'")
        // Support single-line suites like `if x: return 1` or `class A: pass`
        if (peek().type != PyTokType.NEWLINE) {
            return parseSimpleStmtLine()
        }
        expect(PyTokType.NEWLINE, "expected newline after ':'")
        while (match(PyTokType.NEWLINE)) Unit
        expect(PyTokType.INDENT, "expected an indented block")
        val stmts = mutableListOf<PyStmt>()
        while (peek().type != PyTokType.DEDENT && peek().type != PyTokType.EOF) {
            while (match(PyTokType.NEWLINE) || match(PyTokType.SEMICOLON)) Unit
            if (peek().type == PyTokType.DEDENT || peek().type == PyTokType.EOF) break
            stmts.addAll(parseStmtList())
        }
        match(PyTokType.DEDENT)
        return stmts
    }

    private fun parseStmtList(): List<PyStmt> {
        val t = peek()
        if (t.type == PyTokType.AT) {
            val decorators = mutableListOf<PyExpr>()
            while (match(PyTokType.AT)) {
                decorators.add(parseExpr())
                expect(PyTokType.NEWLINE, "expected newline after decorator")
                while (match(PyTokType.NEWLINE)) Unit
            }
            return when (peek().type) {
                PyTokType.KW_DEF -> listOf(parseFuncDef(decorators))
                PyTokType.KW_CLASS -> listOf(parseClassDef(decorators))
                else -> throw PyError(peek().line, "SyntaxError: decorator must precede 'def' or 'class'")
            }
        }
        return when (t.type) {
            PyTokType.KW_CLASS -> listOf(parseClassDef(emptyList()))
            PyTokType.KW_DEF -> listOf(parseFuncDef(emptyList()))
            PyTokType.KW_IF -> listOf(parseIf())
            PyTokType.KW_WHILE -> listOf(parseWhile())
            PyTokType.KW_FOR -> listOf(parseFor())
            PyTokType.KW_TRY -> listOf(parseTry())
            PyTokType.KW_WITH -> listOf(parseWith())
            else -> parseSimpleStmtLine()
        }
    }

    private fun parseSimpleStmtLine(): List<PyStmt> {
        val stmts = mutableListOf<PyStmt>()
        stmts.add(parseSmallStmt())
        while (match(PyTokType.SEMICOLON)) {
            if (peek().type == PyTokType.NEWLINE || peek().type == PyTokType.EOF || peek().type == PyTokType.DEDENT) break
            stmts.add(parseSmallStmt())
        }
        if (peek().type == PyTokType.NEWLINE) advance()
        return stmts
    }

    private fun parseSmallStmt(): PyStmt {
        val t = peek()
        return when (t.type) {
            PyTokType.KW_RETURN -> {
                advance()
                val value = if (isStmtEnd()) null else parseTupleOrExpr()
                PyStmt.ReturnStmt(value, t.line)
            }
            PyTokType.KW_BREAK -> { advance(); PyStmt.BreakStmt(t.line) }
            PyTokType.KW_CONTINUE -> { advance(); PyStmt.ContinueStmt(t.line) }
            PyTokType.KW_PASS -> { advance(); PyStmt.PassStmt(t.line) }
            PyTokType.KW_IMPORT -> parseImport()
            PyTokType.KW_FROM -> parseFromImport()
            PyTokType.KW_RAISE -> {
                advance()
                val expr = if (isStmtEnd()) null else parseExpr()
                PyStmt.RaiseStmt(expr, t.line)
            }
            PyTokType.KW_ASSERT -> {
                advance()
                val cond = parseExpr()
                val msg = if (match(PyTokType.COMMA)) parseExpr() else null
                PyStmt.AssertStmt(cond, msg, t.line)
            }
            PyTokType.KW_DEL -> {
                advance()
                val targetExpr = parseExpr()
                PyStmt.DelStmt(exprToTarget(targetExpr), t.line)
            }
            PyTokType.KW_GLOBAL, PyTokType.KW_NONLOCAL -> {
                advance()
                val names = mutableListOf(expect(PyTokType.IDENT, "expected variable name").text)
                while (match(PyTokType.COMMA)) names.add(expect(PyTokType.IDENT, "expected variable name").text)
                PyStmt.GlobalStmt(names, t.line)
            }
            else -> parseAssignOrExprStmt()
        }
    }

    private fun isStmtEnd(): Boolean = peek().type in setOf(
        PyTokType.NEWLINE, PyTokType.SEMICOLON, PyTokType.EOF, PyTokType.DEDENT
    )

    private fun parseClassDef(decorators: List<PyExpr>): PyStmt {
        val line = advance().line
        val name = expect(PyTokType.IDENT, "expected class name").text
        val bases = mutableListOf<PyExpr>()
        if (match(PyTokType.LPAREN)) {
            if (peek().type != PyTokType.RPAREN) {
                do {
                    if (peek().type == PyTokType.RPAREN) break
                    bases.add(parseExpr())
                } while (match(PyTokType.COMMA))
            }
            expect(PyTokType.RPAREN, "expected ')' after class bases")
        }
        val body = parseSuite()
        return PyStmt.ClassDef(name, bases, body, decorators, line)
    }

    private fun parseFuncDef(decorators: List<PyExpr>): PyStmt {
        val line = advance().line
        val name = expect(PyTokType.IDENT, "expected function name").text
        expect(PyTokType.LPAREN, "expected '('")
        val params = parseParamList(PyTokType.RPAREN)
        expect(PyTokType.RPAREN, "expected ')'")
        // Optional return type annotation: -> List[int]
        if (match(PyTokType.ARROW)) {
            parseExpr()
        }
        val body = parseSuite()
        return PyStmt.FuncDef(name, params, body, decorators, line)
    }

    private fun parseParamList(closing: PyTokType): List<PyParam> {
        val params = mutableListOf<PyParam>()
        while (peek().type != closing && peek().type != PyTokType.EOF) {
            val isDoubleStar = match(PyTokType.POW)
            val isStar = !isDoubleStar && match(PyTokType.STAR)
            if (isStar && (peek().type == PyTokType.COMMA || peek().type == closing)) {
                match(PyTokType.COMMA)
                continue
            }
            if (peek().type == PyTokType.SLASH) {
                advance()
                match(PyTokType.COMMA)
                continue
            }
            val pName = expect(PyTokType.IDENT, "expected parameter name").text
            // Optional parameter type annotation: nums: List[int]
            if (closing == PyTokType.RPAREN && match(PyTokType.COLON)) {
                parseExpr()
            }
            val defVal = if (match(PyTokType.ASSIGN)) parseExpr() else null
            params.add(PyParam(pName, defVal, isVarArg = isStar, isKwArg = isDoubleStar))
            if (!match(PyTokType.COMMA)) break
        }
        return params
    }

    private fun parseIf(): PyStmt {
        val line = advance().line
        val branches = mutableListOf<Pair<PyExpr, List<PyStmt>>>()
        branches.add(parseExpr() to parseSuite())
        while (peek().type == PyTokType.KW_ELIF) {
            advance()
            branches.add(parseExpr() to parseSuite())
        }
        val elseBody = if (peek().type == PyTokType.KW_ELSE) {
            advance()
            parseSuite()
        } else emptyList()
        return PyStmt.IfStmt(branches, elseBody, line)
    }

    private fun parseWhile(): PyStmt {
        val line = advance().line
        val cond = parseExpr()
        val body = parseSuite()
        val elseBody = if (peek().type == PyTokType.KW_ELSE) { advance(); parseSuite() } else emptyList()
        return PyStmt.WhileStmt(cond, body, elseBody, line)
    }

    private fun parseFor(): PyStmt {
        val line = advance().line
        val target = parseTargetList()
        expect(PyTokType.KW_IN, "expected 'in'")
        val iterable = parseTupleOrExpr()
        val body = parseSuite()
        val elseBody = if (peek().type == PyTokType.KW_ELSE) { advance(); parseSuite() } else emptyList()
        return PyStmt.ForStmt(target, iterable, body, elseBody, line)
    }

    private fun parseTargetList(): PyTarget {
        val first = parsePrimaryTarget()
        if (peek().type != PyTokType.COMMA) return first
        val elems = mutableListOf(first)
        while (match(PyTokType.COMMA)) {
            if (peek().type == PyTokType.KW_IN || peek().type == PyTokType.ASSIGN || isStmtEnd()) break
            elems.add(parsePrimaryTarget())
        }
        return PyTarget.TupleTarget(elems, first.line)
    }

    private fun parsePrimaryTarget(): PyTarget {
        if (match(PyTokType.LPAREN)) {
            val inner = parseTargetList()
            expect(PyTokType.RPAREN, "expected ')'")
            return inner
        }
        if (match(PyTokType.LBRACK)) {
            val inner = parseTargetList()
            expect(PyTokType.RBRACK, "expected ']'")
            return inner
        }
        val expr = parsePostfix()
        return exprToTarget(expr)
    }

    private fun exprToTarget(expr: PyExpr): PyTarget {
        return when (expr) {
            is PyExpr.Var -> PyTarget.Name(expr.name, expr.line)
            is PyExpr.Attr -> PyTarget.Attr(expr.obj, expr.name, expr.line)
            is PyExpr.Index -> {
                if (expr.isSlice || expr.start == null) {
                    throw PyError(expr.line, "SyntaxError: invalid slice assignment target")
                }
                PyTarget.Index(expr.obj, expr.start, expr.line)
            }
            is PyExpr.TupleLit -> PyTarget.TupleTarget(expr.items.map { exprToTarget(it) }, expr.line)
            is PyExpr.ListLit -> PyTarget.TupleTarget(expr.items.map { exprToTarget(it) }, expr.line)
            else -> throw PyError(expr.line, "SyntaxError: cannot assign to expression")
        }
    }

    private fun parseTry(): PyStmt {
        val line = advance().line
        val tryBody = parseSuite()
        val exceptClauses = mutableListOf<PyStmt.ExceptClause>()
        while (peek().type == PyTokType.KW_EXCEPT) {
            advance()
            var excType: String? = null
            var varName: String? = null
            if (peek().type != PyTokType.COLON) {
                if (match(PyTokType.LPAREN)) {
                    excType = expect(PyTokType.IDENT, "expected exception type").text
                    while (match(PyTokType.COMMA)) expect(PyTokType.IDENT, "expected exception type")
                    expect(PyTokType.RPAREN, "expected ')'")
                } else if (peek().type == PyTokType.IDENT) {
                    excType = advance().text
                }
                if (match(PyTokType.KW_AS)) {
                    varName = expect(PyTokType.IDENT, "expected exception variable name").text
                }
            }
            val body = parseSuite()
            exceptClauses.add(PyStmt.ExceptClause(excType, varName, body))
        }
        val elseBody = if (peek().type == PyTokType.KW_ELSE) { advance(); parseSuite() } else emptyList()
        val finallyBody = if (peek().type == PyTokType.KW_FINALLY) { advance(); parseSuite() } else emptyList()
        return PyStmt.TryStmt(tryBody, exceptClauses, elseBody, finallyBody, line)
    }

    private fun parseWith(): PyStmt {
        val line = advance().line
        val expr = parseExpr()
        val varName = if (match(PyTokType.KW_AS)) expect(PyTokType.IDENT, "expected target name").text else null
        val body = parseSuite()
        return PyStmt.WithStmt(expr, varName, body, line)
    }

    private fun parseImport(): PyStmt {
        val line = advance().line
        val mods = mutableListOf<Pair<String, String?>>()
        do {
            val sb = StringBuilder(expect(PyTokType.IDENT, "expected module name").text)
            while (match(PyTokType.DOT)) sb.append('.').append(expect(PyTokType.IDENT, "expected submodule name").text)
            val alias = if (match(PyTokType.KW_AS)) expect(PyTokType.IDENT, "expected alias name").text else null
            mods.add(sb.toString() to alias)
        } while (match(PyTokType.COMMA))
        return PyStmt.ImportStmt(mods, line)
    }

    private fun parseFromImport(): PyStmt {
        val line = advance().line
        val sb = StringBuilder(expect(PyTokType.IDENT, "expected module name").text)
        while (match(PyTokType.DOT)) sb.append('.').append(expect(PyTokType.IDENT, "expected submodule name").text)
        expect(PyTokType.KW_IMPORT, "expected 'import'")
        val names = mutableListOf<Pair<String, String?>>()
        if (match(PyTokType.STAR)) {
            names.add("*" to null)
        } else {
            val hasParen = match(PyTokType.LPAREN)
            do {
                if (hasParen && peek().type == PyTokType.RPAREN) break
                val name = expect(PyTokType.IDENT, "expected imported symbol name").text
                val alias = if (match(PyTokType.KW_AS)) expect(PyTokType.IDENT, "expected alias name").text else null
                names.add(name to alias)
            } while (match(PyTokType.COMMA))
            if (hasParen) expect(PyTokType.RPAREN, "expected ')'")
        }
        return PyStmt.FromImportStmt(sb.toString(), names, line)
    }

    private fun parseAssignOrExprStmt(): PyStmt {
        val first = parseTupleOrExpr()

        // Optional variable type annotation: `x: int = 5` or `x: int`
        if (peek().type == PyTokType.COLON) {
            advance()
            parseExpr() // ignore type annotation at runtime
            if (match(PyTokType.ASSIGN)) {
                val rhs = parseTupleOrExpr()
                return PyStmt.Assign(listOf(exprToTarget(first)), "=", rhs, first.line)
            }
            return PyStmt.PassStmt(first.line)
        }

        val augOps = setOf(
            PyTokType.PLUSEQ, PyTokType.MINUSEQ, PyTokType.STAREQ, PyTokType.SLASHEQ,
            PyTokType.DSLASHEQ, PyTokType.PERCENTEQ, PyTokType.POWEQ,
            PyTokType.AMPEQ, PyTokType.PIPEEQ, PyTokType.CARETEQ, PyTokType.LSHIFTEQ, PyTokType.RSHIFTEQ
        )
        if (peek().type in augOps) {
            val op = advance().text
            val rhs = parseTupleOrExpr()
            return PyStmt.Assign(listOf(exprToTarget(first)), op, rhs, first.line)
        }

        if (peek().type == PyTokType.ASSIGN) {
            val exprs = mutableListOf(first)
            while (match(PyTokType.ASSIGN)) {
                exprs.add(parseTupleOrExpr())
            }
            val value = exprs.removeAt(exprs.lastIndex)
            val targets = exprs.map { exprToTarget(it) }
            return PyStmt.Assign(targets, "=", value, first.line)
        }

        return PyStmt.ExprStmt(first, first.line)
    }

    private fun parseTupleOrExpr(): PyExpr {
        val first = parseExpr()
        if (peek().type != PyTokType.COMMA) return first
        val items = mutableListOf(first)
        while (match(PyTokType.COMMA)) {
            if (isStmtEnd() || peek().type in setOf(PyTokType.ASSIGN, PyTokType.COLON, PyTokType.RPAREN, PyTokType.RBRACK)) break
            items.add(parseExpr())
        }
        return PyExpr.TupleLit(items, first.line)
    }

    private fun parseExpr(): PyExpr {
        if (peek().type == PyTokType.KW_LAMBDA) {
            val line = advance().line
            val params = if (peek().type != PyTokType.COLON) parseParamList(PyTokType.COLON) else emptyList()
            expect(PyTokType.COLON, "expected ':' in lambda")
            val body = parseExpr()
            return PyExpr.Lambda(params, body, line)
        }
        val base = parseOr()
        if (peek().type == PyTokType.KW_IF) {
            advance()
            val cond = parseOr()
            expect(PyTokType.KW_ELSE, "expected 'else' in conditional expression")
            val falseExpr = parseExpr()
            return PyExpr.Ternary(base, cond, falseExpr, base.line)
        }
        return base
    }

    private fun parseOr(): PyExpr {
        var left = parseAnd()
        while (match(PyTokType.KW_OR)) {
            left = PyExpr.Binary(left, "or", parseAnd(), left.line)
        }
        return left
    }

    private fun parseAnd(): PyExpr {
        var left = parseNot()
        while (match(PyTokType.KW_AND)) {
            left = PyExpr.Binary(left, "and", parseNot(), left.line)
        }
        return left
    }

    private fun parseNot(): PyExpr {
        if (peek().type == PyTokType.KW_NOT) {
            val line = advance().line
            return PyExpr.Unary("not", parseNot(), line)
        }
        return parseComparison()
    }

    private fun parseComparison(): PyExpr {
        val first = parseBitOr()
        val ops = mutableListOf<Pair<String, PyExpr>>()
        while (true) {
            val t = peek()
            val op: String? = when (t.type) {
                PyTokType.EQ, PyTokType.NEQ, PyTokType.LT, PyTokType.LTE, PyTokType.GT, PyTokType.GTE, PyTokType.KW_IN -> {
                    advance().text
                }
                PyTokType.KW_NOT -> {
                    if (peek(1).type == PyTokType.KW_IN) { advance(); advance(); "not in" } else null
                }
                PyTokType.KW_IS -> {
                    advance()
                    if (match(PyTokType.KW_NOT)) "is not" else "is"
                }
                else -> null
            }
            if (op == null) break
            ops.add(op to parseBitOr())
        }
        return if (ops.isEmpty()) first
        else if (ops.size == 1) PyExpr.Binary(first, ops[0].first, ops[0].second, first.line)
        else PyExpr.CompareChain(first, ops, first.line)
    }

    private fun parseBitOr(): PyExpr {
        var left = parseBitXor()
        while (match(PyTokType.PIPE)) left = PyExpr.Binary(left, "|", parseBitXor(), left.line)
        return left
    }

    private fun parseBitXor(): PyExpr {
        var left = parseBitAnd()
        while (match(PyTokType.CARET)) left = PyExpr.Binary(left, "^", parseBitAnd(), left.line)
        return left
    }

    private fun parseBitAnd(): PyExpr {
        var left = parseShift()
        while (match(PyTokType.AMP)) left = PyExpr.Binary(left, "&", parseShift(), left.line)
        return left
    }

    private fun parseShift(): PyExpr {
        var left = parseAdd()
        while (peek().type == PyTokType.LSHIFT || peek().type == PyTokType.RSHIFT) {
            val op = advance().text
            left = PyExpr.Binary(left, op, parseAdd(), left.line)
        }
        return left
    }

    private fun parseAdd(): PyExpr {
        var left = parseMul()
        while (peek().type == PyTokType.PLUS || peek().type == PyTokType.MINUS) {
            val op = advance().text
            left = PyExpr.Binary(left, op, parseMul(), left.line)
        }
        return left
    }

    private fun parseMul(): PyExpr {
        var left = parseUnary()
        while (peek().type in setOf(PyTokType.STAR, PyTokType.SLASH, PyTokType.DSLASH, PyTokType.PERCENT)) {
            val op = advance().text
            left = PyExpr.Binary(left, op, parseUnary(), left.line)
        }
        return left
    }

    private fun parseUnary(): PyExpr {
        if (peek().type in setOf(PyTokType.MINUS, PyTokType.PLUS, PyTokType.TILDE)) {
            val tok = advance()
            return PyExpr.Unary(tok.text, parseUnary(), tok.line)
        }
        return parsePower()
    }

    private fun parsePower(): PyExpr {
        var left = parsePostfix()
        if (match(PyTokType.POW)) {
            left = PyExpr.Binary(left, "**", parseUnary(), left.line)
        }
        return left
    }

    private fun parsePostfix(): PyExpr {
        var expr = parsePrimary()
        while (true) {
            when (peek().type) {
                PyTokType.LPAREN -> {
                    val line = advance().line
                    val args = mutableListOf<PyCallArg>()
                    while (peek().type != PyTokType.RPAREN && peek().type != PyTokType.EOF) {
                        val isDStar = match(PyTokType.POW)
                        val isStar = !isDStar && match(PyTokType.STAR)
                        if (!isStar && !isDStar && peek().type == PyTokType.IDENT && peek(1).type == PyTokType.ASSIGN) {
                            val kwName = advance().text
                            advance() // '='
                            args.add(PyCallArg(name = kwName, value = parseExpr()))
                        } else {
                            val argExpr = parseExpr()
                            // Generator expression directly inside call: sum(x*2 for x in nums)
                            if (!isStar && !isDStar && peek().type == PyTokType.KW_FOR) {
                                val clauses = parseCompClauses()
                                args.add(PyCallArg(value = PyExpr.ListComp(argExpr, clauses, line)))
                            } else {
                                args.add(PyCallArg(value = argExpr, isStar = isStar, isDoubleStar = isDStar))
                            }
                        }
                        if (!match(PyTokType.COMMA)) break
                    }
                    expect(PyTokType.RPAREN, "expected ')'")
                    expr = PyExpr.Call(expr, args, line)
                }
                PyTokType.DOT -> {
                    val line = advance().line
                    val name = expect(PyTokType.IDENT, "expected attribute name").text
                    expr = PyExpr.Attr(expr, name, line)
                }
                PyTokType.LBRACK -> {
                    val line = advance().line
                    val startIdx = if (peek().type == PyTokType.COLON) null else parseTupleOrExpr()
                    if (match(PyTokType.COLON)) {
                        val endIdx = if (peek().type == PyTokType.COLON || peek().type == PyTokType.RBRACK) null else parseExpr()
                        val stepIdx = if (match(PyTokType.COLON)) {
                            if (peek().type == PyTokType.RBRACK) null else parseExpr()
                        } else null
                        expect(PyTokType.RBRACK, "expected ']'")
                        expr = PyExpr.Index(expr, startIdx, endIdx, stepIdx, isSlice = true, line)
                    } else {
                        expect(PyTokType.RBRACK, "expected ']'")
                        expr = PyExpr.Index(expr, startIdx, null, null, isSlice = false, line)
                    }
                }
                else -> break
            }
        }
        return expr
    }

    private fun parseCompClauses(): List<PyCompClause> {
        val clauses = mutableListOf<PyCompClause>()
        while (match(PyTokType.KW_FOR)) {
            val target = parseTargetList()
            expect(PyTokType.KW_IN, "expected 'in' in comprehension")
            val iter = parseOr()
            val filters = mutableListOf<PyExpr>()
            while (match(PyTokType.KW_IF)) {
                filters.add(parseOr())
            }
            clauses.add(PyCompClause(target, iter, filters))
        }
        return clauses
    }

    private fun parsePrimary(): PyExpr {
        val t = peek()
        return when (t.type) {
            PyTokType.NUMBER -> {
                advance()
                val v: Any = when {
                    t.text.startsWith("0x", true) -> t.text.substring(2).toLong(16)
                    t.text.startsWith("0b", true) -> t.text.substring(2).toLong(2)
                    t.text.startsWith("0o", true) -> t.text.substring(2).toLong(8)
                    t.text.contains('.') || t.text.contains('e', true) -> t.text.toDouble()
                    else -> t.text.toLong()
                }
                PyExpr.Literal(v, t.line)
            }
            PyTokType.STRING -> {
                advance()
                // Adjacent string literal concatenation ("a" "b")
                val sb = StringBuilder(t.text)
                while (peek().type == PyTokType.STRING) sb.append(advance().text)
                PyExpr.Literal(sb.toString(), t.line)
            }
            PyTokType.FSTRING -> { advance(); PyExpr.FString(t.text, t.line) }
            PyTokType.KW_TRUE -> { advance(); PyExpr.Literal(true, t.line) }
            PyTokType.KW_FALSE -> { advance(); PyExpr.Literal(false, t.line) }
            PyTokType.KW_NONE -> { advance(); PyExpr.Literal(null, t.line) }
            PyTokType.IDENT -> { advance(); PyExpr.Var(t.text, t.line) }
            PyTokType.LPAREN -> {
                advance()
                if (match(PyTokType.RPAREN)) return PyExpr.TupleLit(emptyList(), t.line)
                val first = parseExpr()
                if (peek().type == PyTokType.KW_FOR) {
                    val clauses = parseCompClauses()
                    expect(PyTokType.RPAREN, "expected ')'")
                    return PyExpr.ListComp(first, clauses, t.line)
                }
                if (match(PyTokType.COMMA)) {
                    val items = mutableListOf(first)
                    while (peek().type != PyTokType.RPAREN && peek().type != PyTokType.EOF) {
                        items.add(parseExpr())
                        if (!match(PyTokType.COMMA)) break
                    }
                    expect(PyTokType.RPAREN, "expected ')'")
                    return PyExpr.TupleLit(items, t.line)
                }
                expect(PyTokType.RPAREN, "expected ')'")
                first
            }
            PyTokType.LBRACK -> {
                advance()
                if (match(PyTokType.RBRACK)) return PyExpr.ListLit(emptyList(), t.line)
                val first = parseExpr()
                if (peek().type == PyTokType.KW_FOR) {
                    val clauses = parseCompClauses()
                    expect(PyTokType.RBRACK, "expected ']'")
                    return PyExpr.ListComp(first, clauses, t.line)
                }
                val items = mutableListOf(first)
                while (match(PyTokType.COMMA)) {
                    if (peek().type == PyTokType.RBRACK) break
                    items.add(parseExpr())
                }
                expect(PyTokType.RBRACK, "expected ']'")
                PyExpr.ListLit(items, t.line)
            }
            PyTokType.LBRACE -> {
                advance()
                if (match(PyTokType.RBRACE)) return PyExpr.DictLit(emptyList(), t.line)
                val first = parseExpr()
                if (match(PyTokType.COLON)) {
                    val firstVal = parseExpr()
                    if (peek().type == PyTokType.KW_FOR) {
                        val clauses = parseCompClauses()
                        expect(PyTokType.RBRACE, "expected '}'")
                        return PyExpr.DictComp(first, firstVal, clauses, t.line)
                    }
                    val entries = mutableListOf(first to firstVal)
                    while (match(PyTokType.COMMA)) {
                        if (peek().type == PyTokType.RBRACE) break
                        val k = parseExpr()
                        expect(PyTokType.COLON, "expected ':' in dict literal")
                        val v = parseExpr()
                        entries.add(k to v)
                    }
                    expect(PyTokType.RBRACE, "expected '}'")
                    PyExpr.DictLit(entries, t.line)
                } else if (peek().type == PyTokType.KW_FOR) {
                    val clauses = parseCompClauses()
                    expect(PyTokType.RBRACE, "expected '}'")
                    PyExpr.SetComp(first, clauses, t.line)
                } else {
                    val items = mutableListOf(first)
                    while (match(PyTokType.COMMA)) {
                        if (peek().type == PyTokType.RBRACE) break
                        items.add(parseExpr())
                    }
                    expect(PyTokType.RBRACE, "expected '}'")
                    PyExpr.SetLit(items, t.line)
                }
            }
            else -> throw PyError(t.line, "SyntaxError: unexpected token '${t.text}'")
        }
    }
}
