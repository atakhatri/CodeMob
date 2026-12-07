package com.example.engine

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object JavaScriptInterpreter {

    private class JsError(val line: Int, message: String) : RuntimeException(message)
    private class ReturnSig(val value: Any?) : RuntimeException()
    private class BreakSig : RuntimeException()
    private class ContinueSig : RuntimeException()
    private object JsUndefined { override fun toString() = "undefined" }

    private enum class TokType {
        IDENT, NUMBER, STRING, TEMPLATE, EOF,
        LPAREN, RPAREN, LBRACE, RBRACE, LBRACK, RBRACK,
        COMMA, SEMI, COLON, DOT, QUESTION, ARROW,
        PLUS, MINUS, STAR, SLASH, PERCENT, POW,
        PLUSPLUS, MINUSMINUS,
        ASSIGN, PLUSEQ, MINUSEQ, STAREQ, SLASHEQ,
        EQ, NEQ, SEQ, SNEQ, LT, LTE, GT, GTE,
        AND, OR, NOT,
        KW_LET, KW_CONST, KW_VAR, KW_FUNCTION, KW_RETURN,
        KW_IF, KW_ELSE, KW_WHILE, KW_FOR, KW_OF,
        KW_BREAK, KW_CONTINUE, KW_TRUE, KW_FALSE, KW_NULL, KW_UNDEFINED,
        KW_TRY, KW_CATCH, KW_TYPEOF
    }

    private data class Tok(val type: TokType, val text: String, val line: Int)

    private sealed interface Expr {
        val line: Int
        data class Lit(val value: Any?, override val line: Int) : Expr
        data class Template(val raw: String, override val line: Int) : Expr
        data class Var(val name: String, override val line: Int) : Expr
        data class ArrLit(val items: List<Expr>, override val line: Int) : Expr
        data class ObjLit(val props: List<Pair<String, Expr>>, override val line: Int) : Expr
        data class ArrowFn(val params: List<String>, val bodyStmts: List<Stmt>?, val bodyExpr: Expr?, override val line: Int) : Expr
        data class Unary(val op: String, val right: Expr, override val line: Int) : Expr
        data class Update(val target: String, val op: String, val prefix: Boolean, override val line: Int) : Expr
        data class Binary(val left: Expr, val op: String, val right: Expr, override val line: Int) : Expr
        data class Ternary(val cond: Expr, val thenExpr: Expr, val elseExpr: Expr, override val line: Int) : Expr
        data class Assign(val target: Expr, val op: String, val value: Expr, override val line: Int) : Expr
        data class Call(val callee: Expr, val args: List<Expr>, override val line: Int) : Expr
        data class Member(val obj: Expr, val prop: String, override val line: Int) : Expr
        data class Index(val obj: Expr, val idx: Expr, override val line: Int) : Expr
    }

    private sealed interface Stmt {
        val line: Int
        data class Block(val stmts: List<Stmt>, override val line: Int) : Stmt
        data class VarDecl(val name: String, val init: Expr?, override val line: Int) : Stmt
        data class ExprStmt(val expr: Expr, override val line: Int) : Stmt
        data class IfStmt(val cond: Expr, val thenBranch: Stmt, val elseBranch: Stmt?, override val line: Int) : Stmt
        data class WhileStmt(val cond: Expr, val body: Stmt, override val line: Int) : Stmt
        data class ForStmt(val init: Stmt?, val cond: Expr?, val update: Expr?, val body: Stmt, override val line: Int) : Stmt
        data class ForOfStmt(val varName: String, val iterable: Expr, val body: Stmt, override val line: Int) : Stmt
        data class FuncDecl(val name: String, val params: List<String>, val body: List<Stmt>, override val line: Int) : Stmt
        data class ReturnStmt(val value: Expr?, override val line: Int) : Stmt
        data class BreakStmt(override val line: Int) : Stmt
        data class ContinueStmt(override val line: Int) : Stmt
        data class TryCatch(val tryBlock: List<Stmt>, val errName: String?, val catchBlock: List<Stmt>, override val line: Int) : Stmt
    }

    private data class JsFn(
        val params: List<String>,
        val bodyStmts: List<Stmt>?,
        val bodyExpr: Expr?,
        val closure: Scope
    )

    private data class JsBound(val receiver: Any?, val prop: String)

    private class Scope(val parent: Scope? = null) {
        val vars = linkedMapOf<String, Any?>()
        fun declare(name: String, value: Any?) { vars[name] = value }
        fun get(name: String, line: Int): Any? {
            if (vars.containsKey(name)) return vars[name]
            if (parent != null) return parent.get(name, line)
            throw JsError(line, "ReferenceError: $name is not defined")
        }
        fun assign(name: String, value: Any?, line: Int) {
            if (vars.containsKey(name)) {
                vars[name] = value
                return
            }
            if (parent != null) {
                parent.assign(name, value, line)
                return
            }
            vars[name] = value
        }
    }

    fun validateSyntax(code: String): CodeDiagnostic? {
        return try {
            val toks = tokenize(code)
            Parser(toks).parseProgram()
            null
        } catch (e: JsError) {
            CodeDiagnostic(e.line, 1, e.message ?: "SyntaxError")
        } catch (e: Exception) {
            CodeDiagnostic(1, 1, e.message ?: "SyntaxError")
        }
    }

    fun execute(code: String, io: BufferedExecutionIO = BufferedExecutionIO()): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        try {
            val toks = tokenize(code)
            val stmts = Parser(toks).parseProgram()
            val vm = JsRuntime(io)
            vm.execList(stmts, vm.rootScope)
        } catch (e: JsError) {
            exitCode = 1
            io.onStderr("Line ${e.line}: ${e.message}")
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("Error: ${e.message ?: "Execution failed"}")
        }
        return ExecutionResult(
            exitCode = exitCode,
            stdout = io.stdout,
            stderr = io.stderr,
            durationMs = System.currentTimeMillis() - start,
            engineName = "Node/JS ES6+ (Inbuilt)"
        )
    }

    private val kwMap = mapOf(
        "let" to TokType.KW_LET,
        "const" to TokType.KW_CONST,
        "var" to TokType.KW_VAR,
        "function" to TokType.KW_FUNCTION,
        "return" to TokType.KW_RETURN,
        "if" to TokType.KW_IF,
        "else" to TokType.KW_ELSE,
        "while" to TokType.KW_WHILE,
        "for" to TokType.KW_FOR,
        "of" to TokType.KW_OF,
        "break" to TokType.KW_BREAK,
        "continue" to TokType.KW_CONTINUE,
        "true" to TokType.KW_TRUE,
        "false" to TokType.KW_FALSE,
        "null" to TokType.KW_NULL,
        "undefined" to TokType.KW_UNDEFINED,
        "try" to TokType.KW_TRY,
        "catch" to TokType.KW_CATCH,
        "typeof" to TokType.KW_TYPEOF
    )

    private fun tokenize(code: String): List<Tok> {
        val out = mutableListOf<Tok>()
        var i = 0
        var line = 1
        val n = code.length

        while (i < n) {
            val c = code[i]
            if (c == '\n') { line++; i++; continue }
            if (c.isWhitespace()) { i++; continue }
            if (c == '/' && i + 1 < n && code[i + 1] == '/') {
                while (i < n && code[i] != '\n') i++
                continue
            }
            if (c == '/' && i + 1 < n && code[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(code[i] == '*' && code[i + 1] == '/')) {
                    if (code[i] == '\n') line++
                    i++
                }
                i += 2
                continue
            }
            if (c == '"' || c == '\'' || c == '`') {
                val startLine = line
                val sb = StringBuilder()
                i++
                var closed = false
                while (i < n) {
                    val ch = code[i]
                    if (ch == '\\' && i + 1 < n) {
                        when (val nxt = code[i + 1]) {
                            'n' -> sb.append('\n')
                            't' -> sb.append('\t')
                            '\\' -> sb.append('\\')
                            else -> sb.append(nxt)
                        }
                        i += 2
                        continue
                    }
                    if (ch == c) { closed = true; i++; break }
                    if (ch == '\n') line++
                    sb.append(ch)
                    i++
                }
                if (!closed) throw JsError(startLine, "SyntaxError: Unterminated string literal")
                out.add(Tok(if (c == '`') TokType.TEMPLATE else TokType.STRING, sb.toString(), startLine))
                continue
            }
            if (c.isDigit()) {
                val start = i
                var dot = false
                while (i < n && (code[i].isDigit() || (code[i] == '.' && !dot))) {
                    if (code[i] == '.') dot = true
                    i++
                }
                out.add(Tok(TokType.NUMBER, code.substring(start, i), line))
                continue
            }
            if (c.isLetter() || c == '_' || c == '$') {
                val start = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '_' || code[i] == '$')) i++
                val w = code.substring(start, i)
                out.add(Tok(kwMap[w] ?: TokType.IDENT, w, line))
                continue
            }

            val three = if (i + 2 < n) code.substring(i, i + 3) else ""
            if (three == "===" || three == "!==") {
                out.add(Tok(if (three == "===") TokType.SEQ else TokType.SNEQ, three, line))
                i += 3
                continue
            }
            val two = if (i + 1 < n) code.substring(i, i + 2) else ""
            val twoType = when (two) {
                "=>" -> TokType.ARROW
                "++" -> TokType.PLUSPLUS
                "--" -> TokType.MINUSMINUS
                "==" -> TokType.EQ
                "!=" -> TokType.NEQ
                "<=" -> TokType.LTE
                ">=" -> TokType.GTE
                "&&" -> TokType.AND
                "||" -> TokType.OR
                "**" -> TokType.POW
                "+=" -> TokType.PLUSEQ
                "-=" -> TokType.MINUSEQ
                "*=" -> TokType.STAREQ
                "/=" -> TokType.SLASHEQ
                else -> null
            }
            if (twoType != null) {
                out.add(Tok(twoType, two, line))
                i += 2
                continue
            }

            val oneType = when (c) {
                '(' -> TokType.LPAREN
                ')' -> TokType.RPAREN
                '{' -> TokType.LBRACE
                '}' -> TokType.RBRACE
                '[' -> TokType.LBRACK
                ']' -> TokType.RBRACK
                ',' -> TokType.COMMA
                ';' -> TokType.SEMI
                ':' -> TokType.COLON
                '.' -> TokType.DOT
                '?' -> TokType.QUESTION
                '+' -> TokType.PLUS
                '-' -> TokType.MINUS
                '*' -> TokType.STAR
                '/' -> TokType.SLASH
                '%' -> TokType.PERCENT
                '=' -> TokType.ASSIGN
                '<' -> TokType.LT
                '>' -> TokType.GT
                '!' -> TokType.NOT
                else -> throw JsError(line, "SyntaxError: Unexpected token '$c'")
            }
            out.add(Tok(oneType, c.toString(), line))
            i++
        }
        out.add(Tok(TokType.EOF, "", line))
        return out
    }

    private class Parser(private val toks: List<Tok>) {
        private var pos = 0
        private fun peek(off: Int = 0) = toks.getOrElse(pos + off) { toks.last() }
        private fun advance() = toks[pos++]
        private fun match(type: TokType): Boolean {
            if (peek().type == type) { pos++; return true }
            return false
        }
        private fun expect(type: TokType, msg: String): Tok {
            if (peek().type == type) return advance()
            throw JsError(peek().line, "SyntaxError: $msg (got '${peek().text}')")
        }

        fun parseProgram(): List<Stmt> {
            val out = mutableListOf<Stmt>()
            while (peek().type != TokType.EOF) {
                if (match(TokType.SEMI)) continue
                out.add(parseStmt())
            }
            return out
        }

        private fun parseBlockStmts(): List<Stmt> {
            expect(TokType.LBRACE, "expected '{'")
            val out = mutableListOf<Stmt>()
            while (peek().type != TokType.RBRACE && peek().type != TokType.EOF) {
                if (match(TokType.SEMI)) continue
                out.add(parseStmt())
            }
            expect(TokType.RBRACE, "expected '}'")
            return out
        }

        private fun parseStmt(): Stmt {
            val t = peek()
            return when (t.type) {
                TokType.LBRACE -> Stmt.Block(parseBlockStmts(), t.line)
                TokType.KW_LET, TokType.KW_CONST, TokType.KW_VAR -> {
                    advance()
                    val name = expect(TokType.IDENT, "expected variable name").text
                    val init = if (match(TokType.ASSIGN)) parseExpr() else null
                    match(TokType.SEMI)
                    Stmt.VarDecl(name, init, t.line)
                }
                TokType.KW_FUNCTION -> {
                    advance()
                    val name = expect(TokType.IDENT, "expected function name").text
                    expect(TokType.LPAREN, "expected '('")
                    val params = mutableListOf<String>()
                    if (peek().type != TokType.RPAREN) {
                        do { params.add(expect(TokType.IDENT, "expected param").text) } while (match(TokType.COMMA))
                    }
                    expect(TokType.RPAREN, "expected ')'")
                    Stmt.FuncDecl(name, params, parseBlockStmts(), t.line)
                }
                TokType.KW_IF -> {
                    advance()
                    expect(TokType.LPAREN, "expected '('")
                    val cond = parseExpr()
                    expect(TokType.RPAREN, "expected ')'")
                    val thenB = parseStmt()
                    val elseB = if (match(TokType.KW_ELSE)) parseStmt() else null
                    Stmt.IfStmt(cond, thenB, elseB, t.line)
                }
                TokType.KW_WHILE -> {
                    advance()
                    expect(TokType.LPAREN, "expected '('")
                    val cond = parseExpr()
                    expect(TokType.RPAREN, "expected ')'")
                    Stmt.WhileStmt(cond, parseStmt(), t.line)
                }
                TokType.KW_FOR -> parseFor()
                TokType.KW_RETURN -> {
                    advance()
                    val v = if (peek().type != TokType.SEMI && peek().type != TokType.RBRACE && peek().type != TokType.EOF) parseExpr() else null
                    match(TokType.SEMI)
                    Stmt.ReturnStmt(v, t.line)
                }
                TokType.KW_BREAK -> { advance(); match(TokType.SEMI); Stmt.BreakStmt(t.line) }
                TokType.KW_CONTINUE -> { advance(); match(TokType.SEMI); Stmt.ContinueStmt(t.line) }
                TokType.KW_TRY -> {
                    advance()
                    val tryB = parseBlockStmts()
                    expect(TokType.KW_CATCH, "expected 'catch'")
                    var errName: String? = null
                    if (match(TokType.LPAREN)) {
                        errName = expect(TokType.IDENT, "expected catch variable").text
                        expect(TokType.RPAREN, "expected ')'")
                    }
                    Stmt.TryCatch(tryB, errName, parseBlockStmts(), t.line)
                }
                else -> {
                    val expr = parseExpr()
                    match(TokType.SEMI)
                    Stmt.ExprStmt(expr, expr.line)
                }
            }
        }

        private fun parseFor(): Stmt {
            val line = advance().line
            expect(TokType.LPAREN, "expected '('")
            // Check for-of: for (const x of arr)
            if (peek().type in setOf(TokType.KW_CONST, TokType.KW_LET, TokType.KW_VAR) &&
                peek(1).type == TokType.IDENT && peek(2).type == TokType.KW_OF
            ) {
                advance()
                val name = advance().text
                advance() // of
                val iter = parseExpr()
                expect(TokType.RPAREN, "expected ')'")
                return Stmt.ForOfStmt(name, iter, parseStmt(), line)
            }
            val init: Stmt? = when {
                match(TokType.SEMI) -> null
                peek().type in setOf(TokType.KW_LET, TokType.KW_CONST, TokType.KW_VAR) -> parseStmt()
                else -> {
                    val e = parseExpr()
                    expect(TokType.SEMI, "expected ';'")
                    Stmt.ExprStmt(e, e.line)
                }
            }
            val cond = if (peek().type == TokType.SEMI) null else parseExpr()
            expect(TokType.SEMI, "expected ';'")
            val update = if (peek().type == TokType.RPAREN) null else parseExpr()
            expect(TokType.RPAREN, "expected ')'")
            return Stmt.ForStmt(init, cond, update, parseStmt(), line)
        }

        private fun parseExpr(): Expr = parseAssign()

        private fun parseAssign(): Expr {
            // Arrow function check: (a, b) => ... or x => ...
            tryParseArrow()?.let { return it }

            val left = parseTernary()
            if (peek().type in setOf(TokType.ASSIGN, TokType.PLUSEQ, TokType.MINUSEQ, TokType.STAREQ, TokType.SLASHEQ)) {
                val op = advance().text
                return Expr.Assign(left, op, parseAssign(), left.line)
            }
            return left
        }

        private fun tryParseArrow(): Expr? {
            val saved = pos
            val line = peek().line
            // Single param: x => ...
            if (peek().type == TokType.IDENT && peek(1).type == TokType.ARROW) {
                val p = advance().text
                advance()
                return parseArrowBody(listOf(p), line)
            }
            // Parenthesized params: (a, b) => ...
            if (peek().type == TokType.LPAREN) {
                advance()
                val params = mutableListOf<String>()
                var valid = true
                if (peek().type != TokType.RPAREN) {
                    while (true) {
                        if (peek().type != TokType.IDENT) { valid = false; break }
                        params.add(advance().text)
                        if (!match(TokType.COMMA)) break
                    }
                }
                if (valid && match(TokType.RPAREN) && match(TokType.ARROW)) {
                    return parseArrowBody(params, line)
                }
            }
            pos = saved
            return null
        }

        private fun parseArrowBody(params: List<String>, line: Int): Expr.ArrowFn {
            return if (peek().type == TokType.LBRACE) {
                Expr.ArrowFn(params, parseBlockStmts(), null, line)
            } else {
                Expr.ArrowFn(params, null, parseExpr(), line)
            }
        }

        private fun parseTernary(): Expr {
            val cond = parseOr()
            if (match(TokType.QUESTION)) {
                val t = parseExpr()
                expect(TokType.COLON, "expected ':' in ternary")
                val f = parseExpr()
                return Expr.Ternary(cond, t, f, cond.line)
            }
            return cond
        }

        private fun parseOr(): Expr {
            var l = parseAnd()
            while (match(TokType.OR)) l = Expr.Binary(l, "||", parseAnd(), l.line)
            return l
        }

        private fun parseAnd(): Expr {
            var l = parseEq()
            while (match(TokType.AND)) l = Expr.Binary(l, "&&", parseEq(), l.line)
            return l
        }

        private fun parseEq(): Expr {
            var l = parseRel()
            while (peek().type in setOf(TokType.EQ, TokType.NEQ, TokType.SEQ, TokType.SNEQ)) {
                val op = advance().text
                l = Expr.Binary(l, op, parseRel(), l.line)
            }
            return l
        }

        private fun parseRel(): Expr {
            var l = parseAdd()
            while (peek().type in setOf(TokType.LT, TokType.LTE, TokType.GT, TokType.GTE)) {
                val op = advance().text
                l = Expr.Binary(l, op, parseAdd(), l.line)
            }
            return l
        }

        private fun parseAdd(): Expr {
            var l = parseMul()
            while (peek().type == TokType.PLUS || peek().type == TokType.MINUS) {
                val op = advance().text
                l = Expr.Binary(l, op, parseMul(), l.line)
            }
            return l
        }

        private fun parseMul(): Expr {
            var l = parseUnary()
            while (peek().type in setOf(TokType.STAR, TokType.SLASH, TokType.PERCENT, TokType.POW)) {
                val op = advance().text
                l = Expr.Binary(l, op, parseUnary(), l.line)
            }
            return l
        }

        private fun parseUnary(): Expr {
            val t = peek()
            if (t.type in setOf(TokType.MINUS, TokType.PLUS, TokType.NOT, TokType.KW_TYPEOF)) {
                advance()
                return Expr.Unary(t.text, parseUnary(), t.line)
            }
            if (t.type == TokType.PLUSPLUS || t.type == TokType.MINUSMINUS) {
                advance()
                val target = expect(TokType.IDENT, "expected variable").text
                return Expr.Update(target, t.text, true, t.line)
            }
            return parsePostfix()
        }

        private fun parsePostfix(): Expr {
            var expr = parsePrimary()
            while (true) {
                when (peek().type) {
                    TokType.LPAREN -> {
                        val line = advance().line
                        val args = mutableListOf<Expr>()
                        if (peek().type != TokType.RPAREN) {
                            do { args.add(parseExpr()) } while (match(TokType.COMMA))
                        }
                        expect(TokType.RPAREN, "expected ')'")
                        expr = Expr.Call(expr, args, line)
                    }
                    TokType.DOT -> {
                        val line = advance().line
                        val prop = advance().text
                        expr = Expr.Member(expr, prop, line)
                    }
                    TokType.LBRACK -> {
                        val line = advance().line
                        val idx = parseExpr()
                        expect(TokType.RBRACK, "expected ']'")
                        expr = Expr.Index(expr, idx, line)
                    }
                    TokType.PLUSPLUS, TokType.MINUSMINUS -> {
                        val op = advance()
                        if (expr !is Expr.Var) throw JsError(op.line, "Invalid update target")
                        expr = Expr.Update(expr.name, op.text, false, op.line)
                    }
                    else -> break
                }
            }
            return expr
        }

        private fun parsePrimary(): Expr {
            val t = peek()
            return when (t.type) {
                TokType.NUMBER -> { advance(); Expr.Lit(t.text.toDouble(), t.line) }
                TokType.STRING -> { advance(); Expr.Lit(t.text, t.line) }
                TokType.TEMPLATE -> { advance(); Expr.Template(t.text, t.line) }
                TokType.KW_TRUE -> { advance(); Expr.Lit(true, t.line) }
                TokType.KW_FALSE -> { advance(); Expr.Lit(false, t.line) }
                TokType.KW_NULL -> { advance(); Expr.Lit(null, t.line) }
                TokType.KW_UNDEFINED -> { advance(); Expr.Lit(JsUndefined, t.line) }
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
                        do { items.add(parseExpr()) } while (match(TokType.COMMA) && peek().type != TokType.RBRACK)
                    }
                    expect(TokType.RBRACK, "expected ']'")
                    Expr.ArrLit(items, t.line)
                }
                TokType.LBRACE -> {
                    advance()
                    val props = mutableListOf<Pair<String, Expr>>()
                    if (peek().type != TokType.RBRACE) {
                        do {
                            val keyTok = advance()
                            expect(TokType.COLON, "expected ':'")
                            val value = parseExpr()
                            props.add(keyTok.text to value)
                        } while (match(TokType.COMMA) && peek().type != TokType.RBRACE)
                    }
                    expect(TokType.RBRACE, "expected '}'")
                    Expr.ObjLit(props, t.line)
                }
                else -> throw JsError(t.line, "SyntaxError: Unexpected token '${t.text}'")
            }
        }
    }

    private class JsRuntime(
        private val io: BufferedExecutionIO
    ) {
        val rootScope = Scope()
        private var steps = 0

        init {
            rootScope.declare("console", "BUILTIN_CONSOLE")
            rootScope.declare("Math", "BUILTIN_MATH")
            rootScope.declare("JSON", "BUILTIN_JSON")
        }

        private fun tick(line: Int) {
            if (++steps > 120_000) throw JsError(line, "RangeError: execution step limit exceeded")
        }

        fun execList(stmts: List<Stmt>, scope: Scope) {
            for (s in stmts) exec(s, scope)
        }

        private fun exec(stmt: Stmt, scope: Scope) {
            tick(stmt.line)
            when (stmt) {
                is Stmt.Block -> execList(stmt.stmts, Scope(scope))
                is Stmt.VarDecl -> scope.declare(stmt.name, stmt.init?.let { eval(it, scope) } ?: JsUndefined)
                is Stmt.ExprStmt -> eval(stmt.expr, scope)
                is Stmt.IfStmt -> {
                    if (isTruthy(eval(stmt.cond, scope))) exec(stmt.thenBranch, scope)
                    else stmt.elseBranch?.let { exec(it, scope) }
                }
                is Stmt.WhileStmt -> {
                    while (isTruthy(eval(stmt.cond, scope))) {
                        tick(stmt.line)
                        try { exec(stmt.body, scope) } catch (_: BreakSig) { break } catch (_: ContinueSig) { continue }
                    }
                }
                is Stmt.ForStmt -> {
                    val loopScope = Scope(scope)
                    stmt.init?.let { exec(it, loopScope) }
                    while (stmt.cond == null || isTruthy(eval(stmt.cond, loopScope))) {
                        tick(stmt.line)
                        try { exec(stmt.body, Scope(loopScope)) } catch (_: BreakSig) { break } catch (_: ContinueSig) { /* proceed */ }
                        stmt.update?.let { eval(it, loopScope) }
                    }
                }
                is Stmt.ForOfStmt -> {
                    val iter = eval(stmt.iterable, scope)
                    val items: List<Any?> = when (iter) {
                        is List<*> -> iter.toList()
                        is String -> iter.map { it.toString() }
                        else -> throw JsError(stmt.line, "TypeError: value is not iterable")
                    }
                    for (item in items) {
                        tick(stmt.line)
                        val bodyScope = Scope(scope)
                        bodyScope.declare(stmt.varName, item)
                        try { exec(stmt.body, bodyScope) } catch (_: BreakSig) { break } catch (_: ContinueSig) { continue }
                    }
                }
                is Stmt.FuncDecl -> scope.declare(stmt.name, JsFn(stmt.params, stmt.body, null, scope))
                is Stmt.ReturnStmt -> throw ReturnSig(stmt.value?.let { eval(it, scope) } ?: JsUndefined)
                is Stmt.BreakStmt -> throw BreakSig()
                is Stmt.ContinueStmt -> throw ContinueSig()
                is Stmt.TryCatch -> {
                    try {
                        execList(stmt.tryBlock, Scope(scope))
                    } catch (e: JsError) {
                        val cScope = Scope(scope)
                        stmt.errName?.let { cScope.declare(it, e.message ?: "Error") }
                        execList(stmt.catchBlock, cScope)
                    }
                }
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun eval(expr: Expr, scope: Scope): Any? {
            tick(expr.line)
            return when (expr) {
                is Expr.Lit -> expr.value
                is Expr.Template -> evalTemplate(expr.raw, scope, expr.line)
                is Expr.Var -> scope.get(expr.name, expr.line)
                is Expr.ArrLit -> expr.items.map { eval(it, scope) }.toMutableList()
                is Expr.ObjLit -> linkedMapOf<String, Any?>().apply {
                    for ((k, v) in expr.props) put(k, eval(v, scope))
                }
                is Expr.ArrowFn -> JsFn(expr.params, expr.bodyStmts, expr.bodyExpr, scope)
                is Expr.Unary -> {
                    val v = eval(expr.right, scope)
                    when (expr.op) {
                        "-" -> -toNum(v)
                        "+" -> toNum(v)
                        "!" -> !isTruthy(v)
                        "typeof" -> when (v) {
                            JsUndefined -> "undefined"
                            null -> "object"
                            is Boolean -> "boolean"
                            is Double -> "number"
                            is String -> "string"
                            is JsFn -> "function"
                            else -> "object"
                        }
                        else -> v
                    }
                }
                is Expr.Update -> {
                    val oldVal = toNum(scope.get(expr.target, expr.line))
                    val newVal = if (expr.op == "++") oldVal + 1.0 else oldVal - 1.0
                    scope.assign(expr.target, newVal, expr.line)
                    if (expr.prefix) newVal else oldVal
                }
                is Expr.Binary -> {
                    if (expr.op == "&&") {
                        val l = eval(expr.left, scope)
                        return if (!isTruthy(l)) l else eval(expr.right, scope)
                    }
                    if (expr.op == "||") {
                        val l = eval(expr.left, scope)
                        return if (isTruthy(l)) l else eval(expr.right, scope)
                    }
                    applyBin(eval(expr.left, scope), expr.op, eval(expr.right, scope))
                }
                is Expr.Ternary -> if (isTruthy(eval(expr.cond, scope))) eval(expr.thenExpr, scope) else eval(expr.elseExpr, scope)
                is Expr.Assign -> {
                    val rhs = eval(expr.value, scope)
                    when (val t = expr.target) {
                        is Expr.Var -> {
                            val res = if (expr.op == "=") rhs else applyBin(scope.get(t.name, expr.line), expr.op.dropLast(1), rhs)
                            scope.assign(t.name, res, expr.line)
                            res
                        }
                        is Expr.Member -> {
                            val obj = eval(t.obj, scope) as? MutableMap<String, Any?>
                                ?: throw JsError(expr.line, "TypeError: cannot set property '${t.prop}'")
                            obj[t.prop] = rhs
                            rhs
                        }
                        is Expr.Index -> {
                            val obj = eval(t.obj, scope)
                            val key = eval(t.idx, scope)
                            when (obj) {
                                is MutableList<*> -> {
                                    val list = obj as MutableList<Any?>
                                    val idx = toNum(key).toInt()
                                    if (idx in list.indices) list[idx] = rhs
                                    rhs
                                }
                                is MutableMap<*, *> -> {
                                    (obj as MutableMap<String, Any?>)[formatJs(key)] = rhs
                                    rhs
                                }
                                else -> throw JsError(expr.line, "TypeError: invalid assignment target")
                            }
                        }
                        else -> throw JsError(expr.line, "SyntaxError: invalid assignment target")
                    }
                }
                is Expr.Member -> {
                    val obj = eval(expr.obj, scope)
                    when {
                        obj == "BUILTIN_MATH" && expr.prop == "PI" -> Math.PI
                        obj == "BUILTIN_MATH" && expr.prop == "E" -> Math.E
                        obj is List<*> && expr.prop == "length" -> obj.size.toDouble()
                        obj is String && expr.prop == "length" -> obj.length.toDouble()
                        obj is Map<*, *> && obj.containsKey(expr.prop) -> obj[expr.prop]
                        else -> JsBound(obj, expr.prop)
                    }
                }
                is Expr.Index -> {
                    val obj = eval(expr.obj, scope)
                    val idx = eval(expr.idx, scope)
                    when (obj) {
                        is List<*> -> obj.getOrNull(toNum(idx).toInt()) ?: JsUndefined
                        is String -> obj.getOrNull(toNum(idx).toInt())?.toString() ?: JsUndefined
                        is Map<*, *> -> obj[formatJs(idx)] ?: JsUndefined
                        else -> JsUndefined
                    }
                }
                is Expr.Call -> {
                    val args = expr.args.map { eval(it, scope) }
                    if (expr.callee is Expr.Var && !hasVar(scope, expr.callee.name)) {
                        return callGlobal(expr.callee.name, args)
                    }
                    val fn = eval(expr.callee, scope)
                    invoke(fn, args, expr.line)
                }
            }
        }

        private fun hasVar(scope: Scope?, name: String): Boolean {
            var cur = scope
            while (cur != null) {
                if (cur.vars.containsKey(name)) return true
                cur = cur.parent
            }
            return false
        }

        private fun evalTemplate(raw: String, scope: Scope, line: Int): String {
            val sb = StringBuilder()
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '$' && i + 1 < raw.length && raw[i + 1] == '{') {
                    val close = raw.indexOf('}', i + 2)
                    if (close < 0) throw JsError(line, "SyntaxError: unterminated template expression")
                    val inner = raw.substring(i + 2, close)
                    val expr = (Parser(tokenize(inner)).parseProgram().firstOrNull() as? Stmt.ExprStmt)?.expr
                        ?: throw JsError(line, "SyntaxError: invalid template expression")
                    sb.append(formatJs(eval(expr, scope)))
                    i = close + 1
                } else {
                    sb.append(raw[i])
                    i++
                }
            }
            return sb.toString()
        }

        @Suppress("UNCHECKED_CAST")
        private fun invoke(fn: Any?, args: List<Any?>, line: Int): Any? {
            return when (fn) {
                is JsFn -> {
                    val fnScope = Scope(fn.closure)
                    fn.params.forEachIndexed { idx, name ->
                        fnScope.declare(name, args.getOrElse(idx) { JsUndefined })
                    }
                    if (fn.bodyExpr != null) {
                        eval(fn.bodyExpr, fnScope)
                    } else {
                        try {
                            execList(fn.bodyStmts ?: emptyList(), fnScope)
                            JsUndefined
                        } catch (r: ReturnSig) {
                            r.value
                        }
                    }
                }
                is JsBound -> invokeBound(fn.receiver, fn.prop, args, line)
                else -> throw JsError(line, "TypeError: value is not a function")
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun invokeBound(receiver: Any?, prop: String, args: List<Any?>, line: Int): Any? {
            if (receiver == "BUILTIN_CONSOLE") {
                val msg = args.joinToString(" ") { formatJs(it) }
                when (prop) {
                    "log", "info" -> io.onStdout(msg)
                    "warn" -> io.onStdout("[WARN] $msg")
                    "error" -> io.onStderr(msg)
                }
                return JsUndefined
            }
            if (receiver == "BUILTIN_MATH") {
                return when (prop) {
                    "sqrt" -> sqrt(toNum(args.firstOrNull()))
                    "abs" -> abs(toNum(args.firstOrNull()))
                    "floor" -> floor(toNum(args.firstOrNull()))
                    "ceil" -> ceil(toNum(args.firstOrNull()))
                    "round" -> round(toNum(args.firstOrNull()))
                    "pow" -> toNum(args.getOrNull(0)).pow(toNum(args.getOrNull(1)))
                    "min" -> args.minOfOrNull { toNum(it) } ?: Double.POSITIVE_INFINITY
                    "max" -> args.maxOfOrNull { toNum(it) } ?: Double.NEGATIVE_INFINITY
                    "random" -> Random.nextDouble()
                    "sin" -> sin(toNum(args.firstOrNull()))
                    "cos" -> cos(toNum(args.firstOrNull()))
                    else -> JsUndefined
                }
            }
            if (receiver == "BUILTIN_JSON") {
                return when (prop) {
                    "stringify" -> toJson(args.firstOrNull())
                    else -> JsUndefined
                }
            }
            if (receiver is MutableList<*>) {
                val list = receiver as MutableList<Any?>
                return when (prop) {
                    "push" -> { list.addAll(args); list.size.toDouble() }
                    "pop" -> if (list.isEmpty()) JsUndefined else list.removeAt(list.lastIndex)
                    "join" -> list.joinToString(args.firstOrNull()?.let { formatJs(it) } ?: ",") { formatJs(it) }
                    "includes" -> list.any { it == args.firstOrNull() }
                    "map" -> {
                        val cb = args.firstOrNull()
                        list.mapIndexed { idx, item -> invoke(cb, listOf(item, idx.toDouble()), line) }.toMutableList()
                    }
                    "filter" -> {
                        val cb = args.firstOrNull()
                        list.filterIndexed { idx, item -> isTruthy(invoke(cb, listOf(item, idx.toDouble()), line)) }.toMutableList()
                    }
                    "forEach" -> {
                        val cb = args.firstOrNull()
                        list.forEachIndexed { idx, item -> invoke(cb, listOf(item, idx.toDouble()), line) }
                        JsUndefined
                    }
                    "reduce" -> {
                        val cb = args.firstOrNull()
                        var acc = if (args.size > 1) args[1] else list.firstOrNull()
                        val startIdx = if (args.size > 1) 0 else 1
                        for (i in startIdx until list.size) {
                            acc = invoke(cb, listOf(acc, list[i], i.toDouble()), line)
                        }
                        acc
                    }
                    else -> throw JsError(line, "TypeError: array.$prop is not a function")
                }
            }
            if (receiver is String) {
                return when (prop) {
                    "toUpperCase" -> receiver.uppercase()
                    "toLowerCase" -> receiver.lowercase()
                    "trim" -> receiver.trim()
                    "split" -> receiver.split(formatJs(args.firstOrNull() ?: "")).toMutableList()
                    "includes" -> receiver.contains(formatJs(args.firstOrNull() ?: ""))
                    "replace" -> receiver.replace(formatJs(args.getOrNull(0)), formatJs(args.getOrNull(1)))
                    "slice" -> {
                        val s = toNum(args.getOrNull(0)).toInt().coerceIn(0, receiver.length)
                        val e = args.getOrNull(1)?.let { toNum(it).toInt().coerceIn(s, receiver.length) } ?: receiver.length
                        receiver.substring(s, e)
                    }
                    else -> throw JsError(line, "TypeError: string.$prop is not a function")
                }
            }
            throw JsError(line, "TypeError: cannot invoke '$prop'")
        }

        private fun callGlobal(name: String, args: List<Any?>): Any? = when (name) {
            "parseInt" -> formatJs(args.firstOrNull()).trim().toDoubleOrNull()?.toLong()?.toDouble() ?: Double.NaN
            "parseFloat", "Number" -> toNum(args.firstOrNull())
            "String" -> formatJs(args.firstOrNull())
            "Boolean" -> isTruthy(args.firstOrNull())
            "prompt" -> {
                val p = args.firstOrNull()?.let { formatJs(it) }
                io.readLine(p)
            }
            else -> throw JsError(1, "ReferenceError: $name is not defined")
        }

        private fun applyBin(l: Any?, op: String, r: Any?): Any? {
            if (op == "+" && (l is String || r is String)) return formatJs(l) + formatJs(r)
            return when (op) {
                "+" -> toNum(l) + toNum(r)
                "-" -> toNum(l) - toNum(r)
                "*" -> toNum(l) * toNum(r)
                "/" -> toNum(l) / toNum(r)
                "%" -> toNum(l) % toNum(r)
                "**" -> toNum(l).pow(toNum(r))
                "===", "==" -> l == r || (l is Double && r is Double && l == r)
                "!==", "!=" -> !(l == r || (l is Double && r is Double && l == r))
                "<" -> toNum(l) < toNum(r)
                "<=" -> toNum(l) <= toNum(r)
                ">" -> toNum(l) > toNum(r)
                ">=" -> toNum(l) >= toNum(r)
                else -> JsUndefined
            }
        }

        private fun toNum(v: Any?): Double = when (v) {
            is Double -> v
            is Int -> v.toDouble()
            is Long -> v.toDouble()
            is Boolean -> if (v) 1.0 else 0.0
            is String -> v.trim().toDoubleOrNull() ?: Double.NaN
            null -> 0.0
            else -> Double.NaN
        }

        private fun isTruthy(v: Any?): Boolean = when (v) {
            null, JsUndefined -> false
            is Boolean -> v
            is Double -> v != 0.0 && !v.isNaN()
            is String -> v.isNotEmpty()
            else -> true
        }

        private fun formatJs(v: Any?): String = when (v) {
            null -> "null"
            JsUndefined -> "undefined"
            is Double -> if (v % 1.0 == 0.0 && !v.isInfinite() && !v.isNaN()) v.toLong().toString() else v.toString()
            is List<*> -> "[ " + v.joinToString(", ") { formatJs(it) } + " ]"
            is Map<*, *> -> "{ " + v.entries.joinToString(", ") { "${it.key}: ${formatJs(it.value)}" } + " }"
            else -> v.toString()
        }

        private fun toJson(v: Any?): String = when (v) {
            null, JsUndefined -> "null"
            is String -> "\"${v.replace("\"", "\\\"")}\""
            is Boolean -> v.toString()
            is Double -> formatJs(v)
            is List<*> -> "[" + v.joinToString(",") { toJson(it) } + "]"
            is Map<*, *> -> "{" + v.entries.joinToString(",") { "\"${it.key}\":${toJson(it.value)}" } + "}"
            else -> "\"$v\""
        }
    }
}
