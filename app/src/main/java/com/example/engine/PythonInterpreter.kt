package com.example.engine

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object PythonInterpreter {

    private class PyError(val line: Int, message: String) : RuntimeException(message)
    private class ReturnSignal(val value: Any?) : RuntimeException()
    private class BreakSignal : RuntimeException()
    private class ContinueSignal : RuntimeException()

    private enum class TokType {
        IDENT, NUMBER, STRING, FSTRING,
        NEWLINE, INDENT, DEDENT, EOF,
        LPAREN, RPAREN, LBRACK, RBRACK, LBRACE, RBRACE,
        COMMA, COLON, DOT,
        PLUS, MINUS, STAR, SLASH, DSLASH, PERCENT, POW,
        ASSIGN, PLUSEQ, MINUSEQ, STAREQ, SLASHEQ,
        EQ, NEQ, LT, LTE, GT, GTE,
        KW_DEF, KW_RETURN, KW_IF, KW_ELIF, KW_ELSE, KW_WHILE, KW_FOR, KW_IN,
        KW_BREAK, KW_CONTINUE, KW_PASS, KW_AND, KW_OR, KW_NOT,
        KW_TRUE, KW_FALSE, KW_NONE, KW_IMPORT, KW_TRY, KW_EXCEPT
    }

    private data class Tok(val type: TokType, val text: String, val line: Int)

    private sealed interface Expr {
        val line: Int
        data class Literal(val value: Any?, override val line: Int) : Expr
        data class FString(val raw: String, override val line: Int) : Expr
        data class Var(val name: String, override val line: Int) : Expr
        data class ListLit(val items: List<Expr>, override val line: Int) : Expr
        data class DictLit(val entries: List<Pair<Expr, Expr>>, override val line: Int) : Expr
        data class Unary(val op: String, val right: Expr, override val line: Int) : Expr
        data class Binary(val left: Expr, val op: String, val right: Expr, override val line: Int) : Expr
        data class Call(val callee: Expr, val args: List<Expr>, override val line: Int) : Expr
        data class Attr(val obj: Expr, val name: String, override val line: Int) : Expr
        data class Index(val obj: Expr, val index: Expr?, val endIndex: Expr?, val isSlice: Boolean, override val line: Int) : Expr
    }

    private sealed interface Stmt {
        val line: Int
        data class ExprStmt(val expr: Expr, override val line: Int) : Stmt
        data class Assign(val name: String, val op: String, val value: Expr, override val line: Int) : Stmt
        data class IndexAssign(val target: Expr, val index: Expr, val value: Expr, override val line: Int) : Stmt
        data class IfStmt(
            val branches: List<Pair<Expr, List<Stmt>>>,
            val elseBody: List<Stmt>,
            override val line: Int
        ) : Stmt
        data class WhileStmt(val cond: Expr, val body: List<Stmt>, override val line: Int) : Stmt
        data class ForStmt(val varName: String, val iterable: Expr, val body: List<Stmt>, override val line: Int) : Stmt
        data class FuncDef(val name: String, val params: List<Pair<String, Expr?>>, val body: List<Stmt>, override val line: Int) : Stmt
        data class ReturnStmt(val value: Expr?, override val line: Int) : Stmt
        data class BreakStmt(override val line: Int) : Stmt
        data class ContinueStmt(override val line: Int) : Stmt
        data class PassStmt(override val line: Int) : Stmt
        data class ImportStmt(val module: String, override val line: Int) : Stmt
        data class TryExcept(val tryBody: List<Stmt>, val exceptBody: List<Stmt>, override val line: Int) : Stmt
    }

    private data class PyFunction(
        val name: String,
        val params: List<Pair<String, Expr?>>,
        val body: List<Stmt>,
        val closure: Env
    )

    private data class BoundMethod(val receiver: Any?, val name: String)
    private data class PyModule(val name: String, val members: Map<String, Any?>)

    private class Env(val parent: Env? = null) {
        val values = linkedMapOf<String, Any?>()
        fun get(name: String, line: Int): Any? {
            if (values.containsKey(name)) return values[name]
            if (parent != null) return parent.get(name, line)
            throw PyError(line, "NameError: name '$name' is not defined")
        }
        fun set(name: String, value: Any?) {
            values[name] = value
        }
    }

    fun validateSyntax(code: String): CodeDiagnostic? {
        return try {
            val tokens = tokenize(code)
            Parser(tokens).parseProgram()
            null
        } catch (e: PyError) {
            CodeDiagnostic(e.line, 1, e.message ?: "SyntaxError")
        } catch (e: Exception) {
            CodeDiagnostic(1, 1, e.message ?: "SyntaxError")
        }
    }

    fun execute(code: String, io: BufferedExecutionIO = BufferedExecutionIO()): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        try {
            val tokens = tokenize(code)
            val program = Parser(tokens).parseProgram()
            val runtime = Runtime(io)
            runtime.execBlock(program, runtime.globalEnv)
        } catch (e: PyError) {
            exitCode = 1
            io.onStderr("Traceback (most recent call last):")
            io.onStderr("  Line ${e.line}: ${e.message}")
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("RuntimeError: ${e.message ?: "Execution failed"}")
        }
        return ExecutionResult(
            exitCode = exitCode,
            stdout = io.stdout,
            stderr = io.stderr,
            durationMs = System.currentTimeMillis() - start,
            engineName = "Python 3.12 (Inbuilt)"
        )
    }

    private val keywords = mapOf(
        "def" to TokType.KW_DEF,
        "return" to TokType.KW_RETURN,
        "if" to TokType.KW_IF,
        "elif" to TokType.KW_ELIF,
        "else" to TokType.KW_ELSE,
        "while" to TokType.KW_WHILE,
        "for" to TokType.KW_FOR,
        "in" to TokType.KW_IN,
        "break" to TokType.KW_BREAK,
        "continue" to TokType.KW_CONTINUE,
        "pass" to TokType.KW_PASS,
        "and" to TokType.KW_AND,
        "or" to TokType.KW_OR,
        "not" to TokType.KW_NOT,
        "True" to TokType.KW_TRUE,
        "False" to TokType.KW_FALSE,
        "None" to TokType.KW_NONE,
        "import" to TokType.KW_IMPORT,
        "try" to TokType.KW_TRY,
        "except" to TokType.KW_EXCEPT
    )

    private fun tokenize(code: String): List<Tok> {
        val tokens = mutableListOf<Tok>()
        val indentStack = ArrayDeque<Int>().apply { addLast(0) }
        val lines = code.replace("\r\n", "\n").split('\n')

        for ((idx, rawLine) in lines.withIndex()) {
            val lineNum = idx + 1
            var pos = 0
            var indent = 0
            while (pos < rawLine.length && (rawLine[pos] == ' ' || rawLine[pos] == '\t')) {
                indent += if (rawLine[pos] == '\t') 4 else 1
                pos++
            }
            if (pos >= rawLine.length || rawLine[pos] == '#') continue

            if (indent > indentStack.last()) {
                indentStack.addLast(indent)
                tokens.add(Tok(TokType.INDENT, "", lineNum))
            } else {
                while (indent < indentStack.last()) {
                    indentStack.removeLast()
                    tokens.add(Tok(TokType.DEDENT, "", lineNum))
                }
                if (indent != indentStack.last()) {
                    throw PyError(lineNum, "IndentationError: unindent does not match any outer indentation level")
                }
            }

            while (pos < rawLine.length) {
                val c = rawLine[pos]
                if (c == ' ' || c == '\t') {
                    pos++
                    continue
                }
                if (c == '#') break

                // f-string
                if ((c == 'f' || c == 'F') && pos + 1 < rawLine.length && (rawLine[pos + 1] == '"' || rawLine[pos + 1] == '\'')) {
                    val quote = rawLine[pos + 1]
                    val (str, nextPos) = readString(rawLine, pos + 1, quote, lineNum)
                    tokens.add(Tok(TokType.FSTRING, str, lineNum))
                    pos = nextPos
                    continue
                }
                if (c == '"' || c == '\'') {
                    val (str, nextPos) = readString(rawLine, pos, c, lineNum)
                    tokens.add(Tok(TokType.STRING, str, lineNum))
                    pos = nextPos
                    continue
                }
                if (c.isDigit()) {
                    val start = pos
                    var hasDot = false
                    while (pos < rawLine.length && (rawLine[pos].isDigit() || (rawLine[pos] == '.' && !hasDot))) {
                        if (rawLine[pos] == '.') hasDot = true
                        pos++
                    }
                    tokens.add(Tok(TokType.NUMBER, rawLine.substring(start, pos), lineNum))
                    continue
                }
                if (c.isLetter() || c == '_') {
                    val start = pos
                    while (pos < rawLine.length && (rawLine[pos].isLetterOrDigit() || rawLine[pos] == '_')) pos++
                    val word = rawLine.substring(start, pos)
                    val type = keywords[word] ?: TokType.IDENT
                    tokens.add(Tok(type, word, lineNum))
                    continue
                }

                val two = if (pos + 1 < rawLine.length) rawLine.substring(pos, pos + 2) else ""
                val twoType = when (two) {
                    "==" -> TokType.EQ
                    "!=" -> TokType.NEQ
                    "<=" -> TokType.LTE
                    ">=" -> TokType.GTE
                    "**" -> TokType.POW
                    "//" -> TokType.DSLASH
                    "+=" -> TokType.PLUSEQ
                    "-=" -> TokType.MINUSEQ
                    "*=" -> TokType.STAREQ
                    "/=" -> TokType.SLASHEQ
                    else -> null
                }
                if (twoType != null) {
                    tokens.add(Tok(twoType, two, lineNum))
                    pos += 2
                    continue
                }

                val oneType = when (c) {
                    '(' -> TokType.LPAREN
                    ')' -> TokType.RPAREN
                    '[' -> TokType.LBRACK
                    ']' -> TokType.RBRACK
                    '{' -> TokType.LBRACE
                    '}' -> TokType.RBRACE
                    ',' -> TokType.COMMA
                    ':' -> TokType.COLON
                    '.' -> TokType.DOT
                    '+' -> TokType.PLUS
                    '-' -> TokType.MINUS
                    '*' -> TokType.STAR
                    '/' -> TokType.SLASH
                    '%' -> TokType.PERCENT
                    '=' -> TokType.ASSIGN
                    '<' -> TokType.LT
                    '>' -> TokType.GT
                    else -> throw PyError(lineNum, "SyntaxError: unexpected character '$c'")
                }
                tokens.add(Tok(oneType, c.toString(), lineNum))
                pos++
            }
            tokens.add(Tok(TokType.NEWLINE, "\n", lineNum))
        }

        while (indentStack.size > 1) {
            indentStack.removeLast()
            tokens.add(Tok(TokType.DEDENT, "", lines.size))
        }
        tokens.add(Tok(TokType.EOF, "", lines.size))
        return tokens
    }

    private fun readString(line: String, startQuotePos: Int, quote: Char, lineNum: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startQuotePos + 1
        while (i < line.length) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < line.length) {
                when (val next = line[i + 1]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    '\'' -> sb.append('\'')
                    else -> sb.append(next)
                }
                i += 2
                continue
            }
            if (ch == quote) return sb.toString() to (i + 1)
            sb.append(ch)
            i++
        }
        throw PyError(lineNum, "SyntaxError: unterminated string literal")
    }

    private class Parser(private val tokens: List<Tok>) {
        private var pos = 0

        private fun peek(offset: Int = 0): Tok = tokens.getOrElse(pos + offset) { tokens.last() }
        private fun advance(): Tok = tokens[pos++]
        private fun match(type: TokType): Boolean {
            if (peek().type == type) {
                pos++
                return true
            }
            return false
        }
        private fun expect(type: TokType, msg: String): Tok {
            if (peek().type == type) return advance()
            throw PyError(peek().line, "SyntaxError: $msg (got '${peek().text}')")
        }

        fun parseProgram(): List<Stmt> {
            val stmts = mutableListOf<Stmt>()
            while (peek().type != TokType.EOF) {
                while (match(TokType.NEWLINE)) Unit
                if (peek().type == TokType.EOF) break
                stmts.add(parseStmt())
            }
            return stmts
        }

        private fun parseBlock(): List<Stmt> {
            expect(TokType.COLON, "expected ':'")
            expect(TokType.NEWLINE, "expected newline after ':'")
            expect(TokType.INDENT, "expected indented block")
            val stmts = mutableListOf<Stmt>()
            while (peek().type != TokType.DEDENT && peek().type != TokType.EOF) {
                while (match(TokType.NEWLINE)) Unit
                if (peek().type == TokType.DEDENT || peek().type == TokType.EOF) break
                stmts.add(parseStmt())
            }
            match(TokType.DEDENT)
            return stmts
        }

        private fun parseStmt(): Stmt {
            val t = peek()
            return when (t.type) {
                TokType.KW_IF -> parseIf()
                TokType.KW_WHILE -> {
                    advance()
                    val cond = parseExpr()
                    Stmt.WhileStmt(cond, parseBlock(), t.line)
                }
                TokType.KW_FOR -> {
                    advance()
                    val varTok = expect(TokType.IDENT, "expected loop variable name")
                    expect(TokType.KW_IN, "expected 'in'")
                    val iter = parseExpr()
                    Stmt.ForStmt(varTok.text, iter, parseBlock(), t.line)
                }
                TokType.KW_DEF -> parseFuncDef()
                TokType.KW_RETURN -> {
                    advance()
                    val value = if (peek().type != TokType.NEWLINE && peek().type != TokType.EOF) parseExpr() else null
                    consumeLineEnd()
                    Stmt.ReturnStmt(value, t.line)
                }
                TokType.KW_BREAK -> {
                    advance()
                    consumeLineEnd()
                    Stmt.BreakStmt(t.line)
                }
                TokType.KW_CONTINUE -> {
                    advance()
                    consumeLineEnd()
                    Stmt.ContinueStmt(t.line)
                }
                TokType.KW_PASS -> {
                    advance()
                    consumeLineEnd()
                    Stmt.PassStmt(t.line)
                }
                TokType.KW_IMPORT -> {
                    advance()
                    val mod = expect(TokType.IDENT, "expected module name")
                    consumeLineEnd()
                    Stmt.ImportStmt(mod.text, t.line)
                }
                TokType.KW_TRY -> {
                    advance()
                    val tryBody = parseBlock()
                    expect(TokType.KW_EXCEPT, "expected 'except'")
                    if (peek().type == TokType.IDENT) advance() // optional exception type
                    val exceptBody = parseBlock()
                    Stmt.TryExcept(tryBody, exceptBody, t.line)
                }
                else -> parseSimpleStmt()
            }
        }

        private fun parseIf(): Stmt {
            val line = advance().line
            val branches = mutableListOf<Pair<Expr, List<Stmt>>>()
            val cond = parseExpr()
            branches.add(cond to parseBlock())
            while (peek().type == TokType.KW_ELIF) {
                advance()
                val c = parseExpr()
                branches.add(c to parseBlock())
            }
            val elseBody = if (peek().type == TokType.KW_ELSE) {
                advance()
                parseBlock()
            } else emptyList()
            return Stmt.IfStmt(branches, elseBody, line)
        }

        private fun parseFuncDef(): Stmt {
            val line = advance().line
            val name = expect(TokType.IDENT, "expected function name").text
            expect(TokType.LPAREN, "expected '('")
            val params = mutableListOf<Pair<String, Expr?>>()
            if (peek().type != TokType.RPAREN) {
                do {
                    val pName = expect(TokType.IDENT, "expected parameter name").text
                    val defVal = if (match(TokType.ASSIGN)) parseExpr() else null
                    params.add(pName to defVal)
                } while (match(TokType.COMMA))
            }
            expect(TokType.RPAREN, "expected ')'")
            return Stmt.FuncDef(name, params, parseBlock(), line)
        }

        private fun parseSimpleStmt(): Stmt {
            val expr = parseExpr()
            val next = peek()
            if (next.type in setOf(TokType.ASSIGN, TokType.PLUSEQ, TokType.MINUSEQ, TokType.STAREQ, TokType.SLASHEQ)) {
                val op = advance().text
                val rhs = parseExpr()
                consumeLineEnd()
                return when (expr) {
                    is Expr.Var -> Stmt.Assign(expr.name, op, rhs, expr.line)
                    is Expr.Index -> {
                        if (op != "=" || expr.isSlice || expr.index == null) {
                            throw PyError(expr.line, "SyntaxError: invalid index assignment")
                        }
                        Stmt.IndexAssign(expr.obj, expr.index, rhs, expr.line)
                    }
                    else -> throw PyError(expr.line, "SyntaxError: cannot assign to expression")
                }
            }
            consumeLineEnd()
            return Stmt.ExprStmt(expr, expr.line)
        }

        private fun consumeLineEnd() {
            if (peek().type == TokType.NEWLINE) advance()
        }

        private fun parseExpr(): Expr = parseOr()

        private fun parseOr(): Expr {
            var left = parseAnd()
            while (match(TokType.KW_OR)) {
                left = Expr.Binary(left, "or", parseAnd(), left.line)
            }
            return left
        }

        private fun parseAnd(): Expr {
            var left = parseNot()
            while (match(TokType.KW_AND)) {
                left = Expr.Binary(left, "and", parseNot(), left.line)
            }
            return left
        }

        private fun parseNot(): Expr {
            if (peek().type == TokType.KW_NOT) {
                val line = advance().line
                return Expr.Unary("not", parseNot(), line)
            }
            return parseComparison()
        }

        private fun parseComparison(): Expr {
            var left = parseAdd()
            while (peek().type in setOf(TokType.EQ, TokType.NEQ, TokType.LT, TokType.LTE, TokType.GT, TokType.GTE, TokType.KW_IN)) {
                val op = advance().text
                left = Expr.Binary(left, op, parseAdd(), left.line)
            }
            return left
        }

        private fun parseAdd(): Expr {
            var left = parseMul()
            while (peek().type == TokType.PLUS || peek().type == TokType.MINUS) {
                val op = advance().text
                left = Expr.Binary(left, op, parseMul(), left.line)
            }
            return left
        }

        private fun parseMul(): Expr {
            var left = parseUnary()
            while (peek().type in setOf(TokType.STAR, TokType.SLASH, TokType.DSLASH, TokType.PERCENT)) {
                val op = advance().text
                left = Expr.Binary(left, op, parseUnary(), left.line)
            }
            return left
        }

        private fun parseUnary(): Expr {
            if (peek().type == TokType.MINUS || peek().type == TokType.PLUS) {
                val tok = advance()
                return Expr.Unary(tok.text, parseUnary(), tok.line)
            }
            return parsePower()
        }

        private fun parsePower(): Expr {
            var left = parsePostfix()
            if (match(TokType.POW)) {
                left = Expr.Binary(left, "**", parseUnary(), left.line)
            }
            return left
        }

        private fun parsePostfix(): Expr {
            var expr = parsePrimary()
            while (true) {
                when (peek().type) {
                    TokType.LPAREN -> {
                        val line = advance().line
                        val args = mutableListOf<Expr>()
                        if (peek().type != TokType.RPAREN) {
                            do {
                                args.add(parseExpr())
                            } while (match(TokType.COMMA))
                        }
                        expect(TokType.RPAREN, "expected ')'")
                        expr = Expr.Call(expr, args, line)
                    }
                    TokType.DOT -> {
                        val line = advance().line
                        val name = expect(TokType.IDENT, "expected attribute name").text
                        expr = Expr.Attr(expr, name, line)
                    }
                    TokType.LBRACK -> {
                        val line = advance().line
                        val startIdx = if (peek().type == TokType.COLON) null else parseExpr()
                        if (match(TokType.COLON)) {
                            val endIdx = if (peek().type == TokType.RBRACK) null else parseExpr()
                            expect(TokType.RBRACK, "expected ']'")
                            expr = Expr.Index(expr, startIdx, endIdx, true, line)
                        } else {
                            expect(TokType.RBRACK, "expected ']'")
                            expr = Expr.Index(expr, startIdx, null, false, line)
                        }
                    }
                    else -> break
                }
            }
            return expr
        }

        private fun parsePrimary(): Expr {
            val t = peek()
            return when (t.type) {
                TokType.NUMBER -> {
                    advance()
                    val v: Any = if (t.text.contains('.')) t.text.toDouble() else t.text.toLong()
                    Expr.Literal(v, t.line)
                }
                TokType.STRING -> {
                    advance()
                    Expr.Literal(t.text, t.line)
                }
                TokType.FSTRING -> {
                    advance()
                    Expr.FString(t.text, t.line)
                }
                TokType.KW_TRUE -> { advance(); Expr.Literal(true, t.line) }
                TokType.KW_FALSE -> { advance(); Expr.Literal(false, t.line) }
                TokType.KW_NONE -> { advance(); Expr.Literal(null, t.line) }
                TokType.IDENT -> { advance(); Expr.Var(t.text, t.line) }
                TokType.LPAREN -> {
                    advance()
                    val inner = parseExpr()
                    expect(TokType.RPAREN, "expected ')'")
                    inner
                }
                TokType.LBRACK -> {
                    advance()
                    val items = mutableListOf<Expr>()
                    if (peek().type != TokType.RBRACK) {
                        do {
                            items.add(parseExpr())
                        } while (match(TokType.COMMA) && peek().type != TokType.RBRACK)
                    }
                    expect(TokType.RBRACK, "expected ']'")
                    Expr.ListLit(items, t.line)
                }
                TokType.LBRACE -> {
                    advance()
                    val entries = mutableListOf<Pair<Expr, Expr>>()
                    if (peek().type != TokType.RBRACE) {
                        do {
                            val k = parseExpr()
                            expect(TokType.COLON, "expected ':' in dict literal")
                            val v = parseExpr()
                            entries.add(k to v)
                        } while (match(TokType.COMMA) && peek().type != TokType.RBRACE)
                    }
                    expect(TokType.RBRACE, "expected '}'")
                    Expr.DictLit(entries, t.line)
                }
                else -> throw PyError(t.line, "SyntaxError: unexpected token '${t.text}'")
            }
        }
    }

    private class Runtime(
        private val io: BufferedExecutionIO
    ) {
        val globalEnv = Env()
        private var steps = 0
        private val maxSteps = 120_000

        private fun tick(line: Int) {
            if (++steps > maxSteps) {
                throw PyError(line, "RuntimeError: execution step limit exceeded (possible infinite loop)")
            }
        }

        fun execBlock(stmts: List<Stmt>, env: Env) {
            for (stmt in stmts) execStmt(stmt, env)
        }

        private fun execStmt(stmt: Stmt, env: Env) {
            tick(stmt.line)
            when (stmt) {
                is Stmt.ExprStmt -> eval(stmt.expr, env)
                is Stmt.PassStmt -> Unit
                is Stmt.BreakStmt -> throw BreakSignal()
                is Stmt.ContinueStmt -> throw ContinueSignal()
                is Stmt.ReturnStmt -> throw ReturnSignal(stmt.value?.let { eval(it, env) })
                is Stmt.Assign -> {
                    val rhs = eval(stmt.value, env)
                    if (stmt.op == "=") {
                        env.set(stmt.name, rhs)
                    } else {
                        val cur = env.get(stmt.name, stmt.line)
                        val op = stmt.op.dropLast(1)
                        env.set(stmt.name, applyBinary(cur, op, rhs, stmt.line))
                    }
                }
                is Stmt.IndexAssign -> {
                    val target = eval(stmt.target, env)
                    val idx = eval(stmt.index, env)
                    val value = eval(stmt.value, env)
                    @Suppress("UNCHECKED_CAST")
                    when (target) {
                        is MutableList<*> -> {
                            val list = target as MutableList<Any?>
                            val i = normalizeIndex(toLong(idx, stmt.line).toInt(), list.size, stmt.line)
                            list[i] = value
                        }
                        is MutableMap<*, *> -> {
                            (target as MutableMap<Any?, Any?>)[idx] = value
                        }
                        else -> throw PyError(stmt.line, "TypeError: object does not support item assignment")
                    }
                }
                is Stmt.IfStmt -> {
                    for ((cond, body) in stmt.branches) {
                        if (isTruthy(eval(cond, env))) {
                            execBlock(body, env)
                            return
                        }
                    }
                    execBlock(stmt.elseBody, env)
                }
                is Stmt.WhileStmt -> {
                    while (isTruthy(eval(stmt.cond, env))) {
                        tick(stmt.line)
                        try {
                            execBlock(stmt.body, env)
                        } catch (_: BreakSignal) {
                            break
                        } catch (_: ContinueSignal) {
                            continue
                        }
                    }
                }
                is Stmt.ForStmt -> {
                    val iterable = eval(stmt.iterable, env)
                    val items: List<Any?> = when (iterable) {
                        is List<*> -> iterable.toList()
                        is String -> iterable.map { it.toString() }
                        is Map<*, *> -> iterable.keys.toList()
                        else -> throw PyError(stmt.line, "TypeError: object is not iterable")
                    }
                    for (item in items) {
                        tick(stmt.line)
                        env.set(stmt.varName, item)
                        try {
                            execBlock(stmt.body, env)
                        } catch (_: BreakSignal) {
                            break
                        } catch (_: ContinueSignal) {
                            continue
                        }
                    }
                }
                is Stmt.FuncDef -> {
                    env.set(stmt.name, PyFunction(stmt.name, stmt.params, stmt.body, env))
                }
                is Stmt.ImportStmt -> {
                    when (stmt.module) {
                        "math" -> env.set(
                            "math",
                            PyModule(
                                "math",
                                mapOf("pi" to Math.PI, "e" to Math.E)
                            )
                        )
                        "random" -> env.set("random", PyModule("random", emptyMap()))
                        else -> throw PyError(stmt.line, "ModuleNotFoundError: No module named '${stmt.module}'")
                    }
                }
                is Stmt.TryExcept -> {
                    try {
                        execBlock(stmt.tryBody, env)
                    } catch (_: PyError) {
                        execBlock(stmt.exceptBody, env)
                    }
                }
            }
        }

        private fun eval(expr: Expr, env: Env): Any? {
            tick(expr.line)
            return when (expr) {
                is Expr.Literal -> expr.value
                is Expr.FString -> evalFString(expr.raw, env, expr.line)
                is Expr.Var -> resolveVar(expr.name, env, expr.line)
                is Expr.ListLit -> expr.items.map { eval(it, env) }.toMutableList()
                is Expr.DictLit -> linkedMapOf<Any?, Any?>().apply {
                    for ((k, v) in expr.entries) put(eval(k, env), eval(v, env))
                }
                is Expr.Unary -> {
                    val r = eval(expr.right, env)
                    when (expr.op) {
                        "-" -> if (r is Double) -r else -toLong(r, expr.line)
                        "+" -> r
                        "not" -> !isTruthy(r)
                        else -> throw PyError(expr.line, "Unsupported unary operator '${expr.op}'")
                    }
                }
                is Expr.Binary -> {
                    if (expr.op == "and") {
                        val l = eval(expr.left, env)
                        return if (!isTruthy(l)) l else eval(expr.right, env)
                    }
                    if (expr.op == "or") {
                        val l = eval(expr.left, env)
                        return if (isTruthy(l)) l else eval(expr.right, env)
                    }
                    applyBinary(eval(expr.left, env), expr.op, eval(expr.right, env), expr.line)
                }
                is Expr.Attr -> {
                    val obj = eval(expr.obj, env)
                    if (obj is PyModule && obj.members.containsKey(expr.name)) {
                        obj.members[expr.name]
                    } else {
                        BoundMethod(obj, expr.name)
                    }
                }
                is Expr.Index -> evalIndex(expr, env)
                is Expr.Call -> {
                    val args = expr.args.map { eval(it, env) }
                    if (expr.callee is Expr.Var && !env.has(expr.callee.name)) {
                        return callBuiltin(expr.callee.name, args, expr.line)
                    }
                    val callee = eval(expr.callee, env)
                    callValue(callee, args, expr.line)
                }
            }
        }

        private fun Env.has(name: String): Boolean {
            if (values.containsKey(name)) return true
            return parent?.has(name) ?: false
        }

        private fun resolveVar(name: String, env: Env, line: Int): Any? {
            if (env.has(name)) return env.get(name, line)
            throw PyError(line, "NameError: name '$name' is not defined")
        }

        private fun evalFString(raw: String, env: Env, line: Int): String {
            val sb = StringBuilder()
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '{') {
                    val close = raw.indexOf('}', i + 1)
                    if (close < 0) throw PyError(line, "SyntaxError: f-string expecting '}'")
                    val inner = raw.substring(i + 1, close).trim()
                    val innerToks = tokenize(inner)
                    val innerStmts = Parser(innerToks).parseProgram()
                    val expr = (innerStmts.firstOrNull() as? Stmt.ExprStmt)?.expr
                        ?: throw PyError(line, "SyntaxError: invalid f-string expression")
                    sb.append(formatValue(eval(expr, env)))
                    i = close + 1
                } else {
                    sb.append(raw[i])
                    i++
                }
            }
            return sb.toString()
        }

        private fun evalIndex(expr: Expr.Index, env: Env): Any? {
            val obj = eval(expr.obj, env)
            if (expr.isSlice) {
                val size = when (obj) {
                    is List<*> -> obj.size
                    is String -> obj.length
                    else -> throw PyError(expr.line, "TypeError: object is not sliceable")
                }
                val startRaw = expr.index?.let { toLong(eval(it, env), expr.line).toInt() } ?: 0
                val endRaw = expr.endIndex?.let { toLong(eval(it, env), expr.line).toInt() } ?: size
                val start = (if (startRaw < 0) size + startRaw else startRaw).coerceIn(0, size)
                val end = (if (endRaw < 0) size + endRaw else endRaw).coerceIn(start, size)
                return when (obj) {
                    is List<*> -> obj.subList(start, end).toMutableList()
                    is String -> obj.substring(start, end)
                    else -> null
                }
            }
            val key = eval(expr.index!!, env)
            return when (obj) {
                is List<*> -> obj[normalizeIndex(toLong(key, expr.line).toInt(), obj.size, expr.line)]
                is String -> obj[normalizeIndex(toLong(key, expr.line).toInt(), obj.length, expr.line)].toString()
                is Map<*, *> -> obj[key] ?: throw PyError(expr.line, "KeyError: $key")
                else -> throw PyError(expr.line, "TypeError: object is not subscriptable")
            }
        }

        private fun normalizeIndex(i: Int, size: Int, line: Int): Int {
            val actual = if (i < 0) size + i else i
            if (actual !in 0 until size) throw PyError(line, "IndexError: index out of range")
            return actual
        }

        private fun callValue(callee: Any?, args: List<Any?>, line: Int): Any? {
            return when (callee) {
                is PyFunction -> {
                    val fnEnv = Env(callee.closure)
                    for ((idx, param) in callee.params.withIndex()) {
                        val value = when {
                            idx < args.size -> args[idx]
                            param.second != null -> eval(param.second!!, callee.closure)
                            else -> throw PyError(line, "TypeError: ${callee.name}() missing required argument '${param.first}'")
                        }
                        fnEnv.set(param.first, value)
                    }
                    try {
                        execBlock(callee.body, fnEnv)
                        null
                    } catch (r: ReturnSignal) {
                        r.value
                    }
                }
                is BoundMethod -> callMethod(callee.receiver, callee.name, args, line)
                else -> throw PyError(line, "TypeError: object is not callable")
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun callMethod(receiver: Any?, name: String, args: List<Any?>, line: Int): Any? {
            return when (receiver) {
                is PyModule -> when (receiver.name) {
                    "math" -> when (name) {
                        "sqrt" -> sqrt(toDouble(args.first(), line))
                        "sin" -> sin(toDouble(args.first(), line))
                        "cos" -> cos(toDouble(args.first(), line))
                        "floor" -> floor(toDouble(args.first(), line)).toLong()
                        "ceil" -> ceil(toDouble(args.first(), line)).toLong()
                        "pow" -> toDouble(args[0], line).pow(toDouble(args[1], line))
                        "fabs" -> abs(toDouble(args.first(), line))
                        else -> throw PyError(line, "AttributeError: module 'math' has no attribute '$name'")
                    }
                    "random" -> when (name) {
                        "randint" -> Random.nextLong(toLong(args[0], line), toLong(args[1], line) + 1)
                        "random" -> Random.nextDouble()
                        "choice" -> {
                            val list = args.first() as? List<*> ?: throw PyError(line, "TypeError: choice expects list")
                            list[Random.nextInt(list.size)]
                        }
                        else -> throw PyError(line, "AttributeError: module 'random' has no attribute '$name'")
                    }
                    else -> throw PyError(line, "AttributeError: unknown module method '$name'")
                }
                is MutableList<*> -> {
                    val list = receiver as MutableList<Any?>
                    when (name) {
                        "append" -> { list.add(args.firstOrNull()); null }
                        "pop" -> if (list.isEmpty()) throw PyError(line, "IndexError: pop from empty list") else list.removeAt(list.lastIndex)
                        "clear" -> { list.clear(); null }
                        "reverse" -> { list.reverse(); null }
                        "sort" -> { list.sortBy { toDoubleOrNull(it) ?: 0.0 }; null }
                        "count" -> list.count { it == args.firstOrNull() }.toLong()
                        else -> throw PyError(line, "AttributeError: 'list' object has no attribute '$name'")
                    }
                }
                is String -> when (name) {
                    "upper" -> receiver.uppercase()
                    "lower" -> receiver.lowercase()
                    "strip" -> receiver.trim()
                    "split" -> {
                        val sep = args.firstOrNull()?.toString()
                        if (sep == null) receiver.trim().split(Regex("\\s+")).toMutableList()
                        else receiver.split(sep).toMutableList()
                    }
                    "join" -> {
                        val items = args.firstOrNull() as? List<*> ?: throw PyError(line, "TypeError: join expects iterable")
                        items.joinToString(receiver) { formatValue(it) }
                    }
                    "replace" -> receiver.replace(args[0].toString(), args[1].toString())
                    "startswith" -> receiver.startsWith(args[0].toString())
                    "endswith" -> receiver.endsWith(args[0].toString())
                    else -> throw PyError(line, "AttributeError: 'str' object has no attribute '$name'")
                }
                is MutableMap<*, *> -> when (name) {
                    "keys" -> receiver.keys.toMutableList()
                    "values" -> receiver.values.toMutableList()
                    "get" -> receiver[args[0]] ?: args.getOrNull(1)
                    else -> throw PyError(line, "AttributeError: 'dict' object has no attribute '$name'")
                }
                else -> throw PyError(line, "AttributeError: object has no attribute '$name'")
            }
        }

        private fun callBuiltin(name: String, args: List<Any?>, line: Int): Any? {
            return when (name) {
                "print" -> {
                    io.onStdout(args.joinToString(" ") { formatValue(it) })
                    null
                }
                "input" -> {
                    val prompt = args.firstOrNull()?.toString()
                    io.readLine(prompt)
                }
                "len" -> when (val x = args.firstOrNull()) {
                    is List<*> -> x.size.toLong()
                    is String -> x.length.toLong()
                    is Map<*, *> -> x.size.toLong()
                    else -> throw PyError(line, "TypeError: object has no len()")
                }
                "range" -> {
                    val (start, stop, step) = when (args.size) {
                        1 -> Triple(0L, toLong(args[0], line), 1L)
                        2 -> Triple(toLong(args[0], line), toLong(args[1], line), 1L)
                        3 -> Triple(toLong(args[0], line), toLong(args[1], line), toLong(args[2], line))
                        else -> throw PyError(line, "TypeError: range expected 1 to 3 arguments")
                    }
                    if (step == 0L) throw PyError(line, "ValueError: range() arg 3 must not be zero")
                    val out = mutableListOf<Any?>()
                    var cur = start
                    while ((step > 0 && cur < stop) || (step < 0 && cur > stop)) {
                        out.add(cur)
                        cur += step
                        if (out.size > 50_000) throw PyError(line, "MemoryError: range too large")
                    }
                    out
                }
                "int" -> when (val x = args.firstOrNull()) {
                    is Long -> x
                    is Double -> x.toLong()
                    is Boolean -> if (x) 1L else 0L
                    is String -> x.trim().toLongOrNull() ?: throw PyError(line, "ValueError: invalid literal for int(): '$x'")
                    else -> 0L
                }
                "float" -> toDouble(args.firstOrNull(), line)
                "str" -> formatValue(args.firstOrNull())
                "bool" -> isTruthy(args.firstOrNull())
                "abs" -> when (val x = args.firstOrNull()) {
                    is Long -> abs(x)
                    is Double -> abs(x)
                    else -> throw PyError(line, "TypeError: bad operand type for abs()")
                }
                "round" -> {
                    val v = toDouble(args[0], line)
                    val digits = args.getOrNull(1)?.let { toLong(it, line).toInt() }
                    if (digits == null) round(v).toLong()
                    else {
                        val factor = 10.0.pow(digits)
                        round(v * factor) / factor
                    }
                }
                "sum" -> {
                    val list = args.firstOrNull() as? List<*> ?: throw PyError(line, "TypeError: sum expects iterable")
                    var accD = 0.0
                    var allLong = true
                    var accL = 0L
                    for (item in list) {
                        when (item) {
                            is Long -> { accL += item; accD += item }
                            is Double -> { allLong = false; accD += item }
                            else -> throw PyError(line, "TypeError: unsupported operand type for sum()")
                        }
                    }
                    if (allLong) accL else accD
                }
                "min" -> {
                    val list = if (args.size == 1 && args[0] is List<*>) args[0] as List<*> else args
                    list.minByOrNull { toDouble(it, line) } ?: throw PyError(line, "ValueError: min() arg is empty")
                }
                "max" -> {
                    val list = if (args.size == 1 && args[0] is List<*>) args[0] as List<*> else args
                    list.maxByOrNull { toDouble(it, line) } ?: throw PyError(line, "ValueError: max() arg is empty")
                }
                "sorted" -> {
                    val list = args.firstOrNull() as? List<*> ?: throw PyError(line, "TypeError: sorted expects iterable")
                    list.sortedBy { toDoubleOrNull(it) ?: 0.0 }.toMutableList()
                }
                "list" -> when (val x = args.firstOrNull()) {
                    null -> mutableListOf<Any?>()
                    is List<*> -> x.toMutableList()
                    is String -> x.map { it.toString() }.toMutableList()
                    else -> mutableListOf(x)
                }
                "type" -> when (args.firstOrNull()) {
                    null -> "<class 'NoneType'>"
                    is Long -> "<class 'int'>"
                    is Double -> "<class 'float'>"
                    is String -> "<class 'str'>"
                    is Boolean -> "<class 'bool'>"
                    is List<*> -> "<class 'list'>"
                    is Map<*, *> -> "<class 'dict'>"
                    else -> "<class 'object'>"
                }
                else -> throw PyError(line, "NameError: name '$name' is not defined")
            }
        }

        private fun applyBinary(left: Any?, op: String, right: Any?, line: Int): Any? {
            if (op == "==") return valuesEqual(left, right)
            if (op == "!=") return !valuesEqual(left, right)
            if (op == "in") {
                return when (right) {
                    is List<*> -> right.any { valuesEqual(it, left) }
                    is String -> right.contains(left.toString())
                    is Map<*, *> -> right.containsKey(left)
                    else -> throw PyError(line, "TypeError: argument is not iterable")
                }
            }
            if (op == "+" && left is String && right is String) return left + right
            if (op == "+" && left is List<*> && right is List<*>) return (left + right).toMutableList()
            if (op == "*" && left is String && right is Long) return left.repeat(right.toInt().coerceAtLeast(0))
            if (op == "*" && left is Long && right is String) return right.repeat(left.toInt().coerceAtLeast(0))

            if (left is String && right is String) {
                return when (op) {
                    "<" -> left < right
                    "<=" -> left <= right
                    ">" -> left > right
                    ">=" -> left >= right
                    else -> throw PyError(line, "TypeError: unsupported operator '$op' for str")
                }
            }

            val isFloat = left is Double || right is Double || op == "/"
            val ld = toDouble(left, line)
            val rd = toDouble(right, line)
            return when (op) {
                "+" -> if (isFloat) ld + rd else toLong(left, line) + toLong(right, line)
                "-" -> if (isFloat) ld - rd else toLong(left, line) - toLong(right, line)
                "*" -> if (isFloat) ld * rd else toLong(left, line) * toLong(right, line)
                "/" -> {
                    if (rd == 0.0) throw PyError(line, "ZeroDivisionError: division by zero")
                    ld / rd
                }
                "//" -> {
                    if (rd == 0.0) throw PyError(line, "ZeroDivisionError: integer division by zero")
                    floor(ld / rd).toLong()
                }
                "%" -> {
                    if (rd == 0.0) throw PyError(line, "ZeroDivisionError: modulo by zero")
                    if (isFloat) ld % rd else toLong(left, line) % toLong(right, line)
                }
                "**" -> {
                    val res = ld.pow(rd)
                    if (!isFloat && rd >= 0) res.toLong() else res
                }
                "<" -> ld < rd
                "<=" -> ld <= rd
                ">" -> ld > rd
                ">=" -> ld >= rd
                else -> throw PyError(line, "Unsupported operator '$op'")
            }
        }

        private fun valuesEqual(a: Any?, b: Any?): Boolean {
            if (a == null && b == null) return true
            if (a == null || b == null) return false
            if (a is Number && b is Number) return a.toDouble() == b.toDouble()
            return a == b
        }

        private fun isTruthy(v: Any?): Boolean = when (v) {
            null -> false
            is Boolean -> v
            is Long -> v != 0L
            is Double -> v != 0.0
            is String -> v.isNotEmpty()
            is Collection<*> -> v.isNotEmpty()
            is Map<*, *> -> v.isNotEmpty()
            else -> true
        }

        private fun toLong(v: Any?, line: Int): Long = when (v) {
            is Long -> v
            is Double -> v.toLong()
            is Boolean -> if (v) 1L else 0L
            else -> throw PyError(line, "TypeError: expected int, got '${formatValue(v)}'")
        }

        private fun toDouble(v: Any?, line: Int): Double = when (v) {
            is Double -> v
            is Long -> v.toDouble()
            is Boolean -> if (v) 1.0 else 0.0
            is String -> v.trim().toDoubleOrNull() ?: throw PyError(line, "ValueError: could not convert string to float: '$v'")
            else -> throw PyError(line, "TypeError: expected number, got '${formatValue(v)}'")
        }

        private fun toDoubleOrNull(v: Any?): Double? = when (v) {
            is Double -> v
            is Long -> v.toDouble()
            else -> null
        }

        private fun formatValue(v: Any?): String = when (v) {
            null -> "None"
            true -> "True"
            false -> "False"
            is List<*> -> "[" + v.joinToString(", ") { formatRepr(it) } + "]"
            is Map<*, *> -> "{" + v.entries.joinToString(", ") { "${formatRepr(it.key)}: ${formatRepr(it.value)}" } + "}"
            else -> v.toString()
        }

        private fun formatRepr(v: Any?): String = when (v) {
            is String -> "'$v'"
            else -> formatValue(v)
        }
    }
}
