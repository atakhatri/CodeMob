package com.example.engine

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

object JavaInterpreter {

    private class JavaCompileError(val line: Int, message: String) : RuntimeException(message)
    private class ReturnVal(val value: Any?) : RuntimeException()
    private class BreakSig : RuntimeException()
    private class ContinueSig : RuntimeException()

    private enum class TokType {
        IDENT, INT, DOUBLE, STRING, CHAR, EOF,
        LPAREN, RPAREN, LBRACE, RBRACE, LBRACK, RBRACK,
        COMMA, SEMI, DOT,
        PLUS, MINUS, STAR, SLASH, PERCENT,
        PLUSPLUS, MINUSMINUS,
        ASSIGN, PLUSEQ, MINUSEQ, STAREQ, SLASHEQ,
        EQ, NEQ, LT, LTE, GT, GTE, AND, OR, NOT,
        KW_CLASS, KW_PUBLIC, KW_PRIVATE, KW_PROTECTED, KW_STATIC, KW_FINAL,
        KW_VOID, KW_INT, KW_LONG, KW_DOUBLE, KW_FLOAT, KW_BOOLEAN, KW_STRING, KW_CHAR, KW_VAR,
        KW_IF, KW_ELSE, KW_FOR, KW_WHILE, KW_RETURN, KW_BREAK, KW_CONTINUE,
        KW_NEW, KW_TRUE, KW_FALSE, KW_NULL, KW_IMPORT, KW_PACKAGE
    }

    private data class Tok(val type: TokType, val text: String, val line: Int)

    private data class MethodDecl(
        val name: String,
        val returnType: String,
        val params: List<Pair<String, String>>,
        val body: List<Stmt>,
        val line: Int
    )

    private sealed interface Expr {
        val line: Int
        data class Lit(val value: Any?, override val line: Int) : Expr
        data class Var(val name: String, override val line: Int) : Expr
        data class ArrInit(val items: List<Expr>, override val line: Int) : Expr
        data class NewArr(val elemType: String, val size: Expr, override val line: Int) : Expr
        data class NewObj(val className: String, val args: List<Expr>, override val line: Int) : Expr
        data class Unary(val op: String, val right: Expr, override val line: Int) : Expr
        data class Update(val target: String, val op: String, val prefix: Boolean, override val line: Int) : Expr
        data class Binary(val left: Expr, val op: String, val right: Expr, override val line: Int) : Expr
        data class Assign(val target: Expr, val op: String, val value: Expr, override val line: Int) : Expr
        data class Call(val callee: Expr, val args: List<Expr>, override val line: Int) : Expr
        data class Member(val obj: Expr, val prop: String, override val line: Int) : Expr
        data class Index(val obj: Expr, val idx: Expr, override val line: Int) : Expr
    }

    private sealed interface Stmt {
        val line: Int
        data class Block(val stmts: List<Stmt>, override val line: Int) : Stmt
        data class VarDecl(val typeName: String, val name: String, val init: Expr?, override val line: Int) : Stmt
        data class ExprStmt(val expr: Expr, override val line: Int) : Stmt
        data class IfStmt(val cond: Expr, val thenBranch: Stmt, val elseBranch: Stmt?, override val line: Int) : Stmt
        data class WhileStmt(val cond: Expr, val body: Stmt, override val line: Int) : Stmt
        data class ForStmt(val init: Stmt?, val cond: Expr?, val update: Expr?, val body: Stmt, override val line: Int) : Stmt
        data class ForEachStmt(val varName: String, val iterable: Expr, val body: Stmt, override val line: Int) : Stmt
        data class ReturnStmt(val value: Expr?, override val line: Int) : Stmt
        data class BreakStmt(override val line: Int) : Stmt
        data class ContinueStmt(override val line: Int) : Stmt
    }

    private data class BoundTarget(val receiver: Any?, val prop: String)

    private class Scope(val parent: Scope? = null) {
        val vars = linkedMapOf<String, Any?>()
        fun declare(name: String, v: Any?) { vars[name] = v }
        fun get(name: String, line: Int): Any? {
            if (vars.containsKey(name)) return vars[name]
            if (parent != null) return parent.get(name, line)
            throw JavaCompileError(line, "error: cannot find symbol '$name'")
        }
        fun set(name: String, v: Any?, line: Int) {
            if (vars.containsKey(name)) { vars[name] = v; return }
            if (parent != null) { parent.set(name, v, line); return }
            throw JavaCompileError(line, "error: cannot find symbol '$name'")
        }
    }

    fun validateSyntax(code: String): CodeDiagnostic? {
        return try {
            val toks = tokenize(code)
            Parser(toks).parseClass()
            null
        } catch (e: JavaCompileError) {
            CodeDiagnostic(e.line, 1, e.message ?: "compile error")
        } catch (e: Exception) {
            CodeDiagnostic(1, 1, e.message ?: "compile error")
        }
    }

    fun execute(code: String, filePath: String, io: BufferedExecutionIO = BufferedExecutionIO()): ExecutionResult {
        val start = System.currentTimeMillis()
        val fileName = filePath.substringAfterLast('/')
        var exitCode = 0
        try {
            val toks = tokenize(code)
            val methods = Parser(toks).parseClass()
            val main = methods["main"]
                ?: throw JavaCompileError(1, "error: main method not found in class, please define: public static void main(String[] args)")
            val vm = JavaRuntime(methods, io)
            vm.invokeMethod(main, listOf(mutableListOf<Any?>()), main.line)
        } catch (e: JavaCompileError) {
            exitCode = 1
            io.onStderr("$fileName:${e.line}: ${e.message}")
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("Exception in thread \"main\": ${e.message}")
        }
        return ExecutionResult(
            exitCode = exitCode,
            stdout = io.stdout,
            stderr = io.stderr,
            durationMs = System.currentTimeMillis() - start,
            engineName = "Java 21 (Inbuilt)"
        )
    }

    private val kwMap = mapOf(
        "class" to TokType.KW_CLASS,
        "public" to TokType.KW_PUBLIC,
        "private" to TokType.KW_PRIVATE,
        "protected" to TokType.KW_PROTECTED,
        "static" to TokType.KW_STATIC,
        "final" to TokType.KW_FINAL,
        "void" to TokType.KW_VOID,
        "int" to TokType.KW_INT,
        "long" to TokType.KW_LONG,
        "double" to TokType.KW_DOUBLE,
        "float" to TokType.KW_FLOAT,
        "boolean" to TokType.KW_BOOLEAN,
        "String" to TokType.KW_STRING,
        "char" to TokType.KW_CHAR,
        "var" to TokType.KW_VAR,
        "if" to TokType.KW_IF,
        "else" to TokType.KW_ELSE,
        "for" to TokType.KW_FOR,
        "while" to TokType.KW_WHILE,
        "return" to TokType.KW_RETURN,
        "break" to TokType.KW_BREAK,
        "continue" to TokType.KW_CONTINUE,
        "new" to TokType.KW_NEW,
        "true" to TokType.KW_TRUE,
        "false" to TokType.KW_FALSE,
        "null" to TokType.KW_NULL,
        "import" to TokType.KW_IMPORT,
        "package" to TokType.KW_PACKAGE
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
            if (c == '"' || c == '\'') {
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
                    sb.append(ch)
                    i++
                }
                if (!closed) throw JavaCompileError(startLine, "error: unclosed string literal")
                out.add(Tok(if (c == '"') TokType.STRING else TokType.CHAR, sb.toString(), startLine))
                continue
            }
            if (c.isDigit()) {
                val start = i
                var dot = false
                while (i < n && (code[i].isDigit() || (code[i] == '.' && !dot))) {
                    if (code[i] == '.') dot = true
                    i++
                }
                if (i < n && (code[i] == 'L' || code[i] == 'f' || code[i] == 'd')) i++
                out.add(Tok(if (dot) TokType.DOUBLE else TokType.INT, code.substring(start, i).trimEnd('L', 'f', 'd'), line))
                continue
            }
            if (c.isLetter() || c == '_') {
                val start = i
                while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                val w = code.substring(start, i)
                out.add(Tok(kwMap[w] ?: TokType.IDENT, w, line))
                continue
            }

            val two = if (i + 1 < n) code.substring(i, i + 2) else ""
            val twoType = when (two) {
                "++" -> TokType.PLUSPLUS
                "--" -> TokType.MINUSMINUS
                "==" -> TokType.EQ
                "!=" -> TokType.NEQ
                "<=" -> TokType.LTE
                ">=" -> TokType.GTE
                "&&" -> TokType.AND
                "||" -> TokType.OR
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
                '.' -> TokType.DOT
                '+' -> TokType.PLUS
                '-' -> TokType.MINUS
                '*' -> TokType.STAR
                '/' -> TokType.SLASH
                '%' -> TokType.PERCENT
                '=' -> TokType.ASSIGN
                '<' -> TokType.LT
                '>' -> TokType.GT
                '!' -> TokType.NOT
                ':' -> TokType.SEMI // handled in enhanced for
                else -> throw JavaCompileError(line, "error: illegal character '$c'")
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
            throw JavaCompileError(peek().line, "error: $msg (found '${peek().text}')")
        }

        private fun isTypeStart(t: Tok): Boolean = t.type in setOf(
            TokType.KW_VOID, TokType.KW_INT, TokType.KW_LONG, TokType.KW_DOUBLE,
            TokType.KW_FLOAT, TokType.KW_BOOLEAN, TokType.KW_STRING, TokType.KW_CHAR, TokType.KW_VAR
        ) || (t.type == TokType.IDENT && t.text.firstOrNull()?.isUpperCase() == true)

        fun parseClass(): Map<String, MethodDecl> {
            while (peek().type == TokType.KW_PACKAGE || peek().type == TokType.KW_IMPORT) {
                while (peek().type != TokType.SEMI && peek().type != TokType.EOF) advance()
                match(TokType.SEMI)
            }
            while (peek().type in setOf(TokType.KW_PUBLIC, TokType.KW_PRIVATE, TokType.KW_FINAL)) advance()
            expect(TokType.KW_CLASS, "'class' expected")
            expect(TokType.IDENT, "class identifier expected")
            expect(TokType.LBRACE, "'{' expected")

            val methods = linkedMapOf<String, MethodDecl>()
            while (peek().type != TokType.RBRACE && peek().type != TokType.EOF) {
                while (peek().type in setOf(TokType.KW_PUBLIC, TokType.KW_PRIVATE, TokType.KW_PROTECTED, TokType.KW_STATIC, TokType.KW_FINAL)) {
                    advance()
                }
                val retType = parseTypeName()
                val nameTok = expect(TokType.IDENT, "method name expected")
                if (match(TokType.LPAREN)) {
                    val params = mutableListOf<Pair<String, String>>()
                    if (peek().type != TokType.RPAREN) {
                        do {
                            val pType = parseTypeName()
                            val pName = expect(TokType.IDENT, "parameter name expected").text
                            params.add(pType to pName)
                        } while (match(TokType.COMMA))
                    }
                    expect(TokType.RPAREN, "')' expected")
                    val body = parseBlockStmts()
                    methods[nameTok.text] = MethodDecl(nameTok.text, retType, params, body, nameTok.line)
                } else {
                    // Static field - skip until semicolon
                    while (peek().type != TokType.SEMI && peek().type != TokType.EOF) advance()
                    match(TokType.SEMI)
                }
            }
            expect(TokType.RBRACE, "'}' expected")
            return methods
        }

        private fun parseTypeName(): String {
            val base = advance().text
            return if (peek().type == TokType.LBRACK && peek(1).type == TokType.RBRACK) {
                advance(); advance()
                "$base[]"
            } else base
        }

        private fun parseBlockStmts(): List<Stmt> {
            expect(TokType.LBRACE, "'{' expected")
            val out = mutableListOf<Stmt>()
            while (peek().type != TokType.RBRACE && peek().type != TokType.EOF) {
                if (match(TokType.SEMI)) continue
                out.add(parseStmt())
            }
            expect(TokType.RBRACE, "'}' expected")
            return out
        }

        private fun parseStmt(): Stmt {
            val t = peek()
            return when (t.type) {
                TokType.LBRACE -> Stmt.Block(parseBlockStmts(), t.line)
                TokType.KW_IF -> {
                    advance()
                    expect(TokType.LPAREN, "'(' expected")
                    val cond = parseExpr()
                    expect(TokType.RPAREN, "')' expected")
                    val thenB = parseStmt()
                    val elseB = if (match(TokType.KW_ELSE)) parseStmt() else null
                    Stmt.IfStmt(cond, thenB, elseB, t.line)
                }
                TokType.KW_WHILE -> {
                    advance()
                    expect(TokType.LPAREN, "'(' expected")
                    val cond = parseExpr()
                    expect(TokType.RPAREN, "')' expected")
                    Stmt.WhileStmt(cond, parseStmt(), t.line)
                }
                TokType.KW_FOR -> parseFor()
                TokType.KW_RETURN -> {
                    advance()
                    val v = if (peek().type != TokType.SEMI) parseExpr() else null
                    expect(TokType.SEMI, "';' expected")
                    Stmt.ReturnStmt(v, t.line)
                }
                TokType.KW_BREAK -> { advance(); expect(TokType.SEMI, "';' expected"); Stmt.BreakStmt(t.line) }
                TokType.KW_CONTINUE -> { advance(); expect(TokType.SEMI, "';' expected"); Stmt.ContinueStmt(t.line) }
                else -> {
                    if (isVarDeclAhead()) {
                        if (peek().type == TokType.KW_FINAL) advance()
                        val typeName = parseTypeName()
                        val name = expect(TokType.IDENT, "variable name expected").text
                        val init = if (match(TokType.ASSIGN)) parseExpr() else null
                        expect(TokType.SEMI, "';' expected")
                        Stmt.VarDecl(typeName, name, init, t.line)
                    } else {
                        val e = parseExpr()
                        expect(TokType.SEMI, "';' expected")
                        Stmt.ExprStmt(e, e.line)
                    }
                }
            }
        }

        private fun isVarDeclAhead(): Boolean {
            var idx = 0
            if (peek(idx).type == TokType.KW_FINAL) idx++
            if (!isTypeStart(peek(idx))) return false
            idx++
            if (peek(idx).type == TokType.LBRACK && peek(idx + 1).type == TokType.RBRACK) idx += 2
            return peek(idx).type == TokType.IDENT
        }

        private fun parseFor(): Stmt {
            val line = advance().line
            expect(TokType.LPAREN, "'(' expected")
            // Check enhanced for: for (int x : arr) -> ':' tokenized as SEMI with text ":"
            if (isVarDeclAhead()) {
                val saved = pos
                val typeName = parseTypeName()
                val varName = expect(TokType.IDENT, "loop variable expected").text
                if (peek().text == ":") {
                    advance()
                    val iter = parseExpr()
                    expect(TokType.RPAREN, "')' expected")
                    return Stmt.ForEachStmt(varName, iter, parseStmt(), line)
                }
                pos = saved
            }
            val init: Stmt? = if (match(TokType.SEMI)) null else parseStmt()
            val cond = if (peek().type == TokType.SEMI) null else parseExpr()
            expect(TokType.SEMI, "';' expected")
            val update = if (peek().type == TokType.RPAREN) null else parseExpr()
            expect(TokType.RPAREN, "')' expected")
            return Stmt.ForStmt(init, cond, update, parseStmt(), line)
        }

        private fun parseExpr(): Expr = parseAssign()

        private fun parseAssign(): Expr {
            val l = parseOr()
            if (peek().type in setOf(TokType.ASSIGN, TokType.PLUSEQ, TokType.MINUSEQ, TokType.STAREQ, TokType.SLASHEQ)) {
                val op = advance().text
                return Expr.Assign(l, op, parseAssign(), l.line)
            }
            return l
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
            while (peek().type == TokType.EQ || peek().type == TokType.NEQ) {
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
            while (peek().type in setOf(TokType.STAR, TokType.SLASH, TokType.PERCENT)) {
                val op = advance().text
                l = Expr.Binary(l, op, parseUnary(), l.line)
            }
            return l
        }

        private fun parseUnary(): Expr {
            val t = peek()
            if (t.type in setOf(TokType.MINUS, TokType.PLUS, TokType.NOT)) {
                advance()
                return Expr.Unary(t.text, parseUnary(), t.line)
            }
            if (t.type == TokType.PLUSPLUS || t.type == TokType.MINUSMINUS) {
                advance()
                val name = expect(TokType.IDENT, "variable expected").text
                return Expr.Update(name, t.text, true, t.line)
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
                        expect(TokType.RPAREN, "')' expected")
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
                        expect(TokType.RBRACK, "']' expected")
                        expr = Expr.Index(expr, idx, line)
                    }
                    TokType.PLUSPLUS, TokType.MINUSMINUS -> {
                        val op = advance()
                        if (expr !is Expr.Var) throw JavaCompileError(op.line, "error: unexpected type for ${op.text}")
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
                TokType.INT -> { advance(); Expr.Lit(t.text.toLong(), t.line) }
                TokType.DOUBLE -> { advance(); Expr.Lit(t.text.toDouble(), t.line) }
                TokType.STRING -> { advance(); Expr.Lit(t.text, t.line) }
                TokType.CHAR -> { advance(); Expr.Lit(t.text.firstOrNull() ?: ' ', t.line) }
                TokType.KW_TRUE -> { advance(); Expr.Lit(true, t.line) }
                TokType.KW_FALSE -> { advance(); Expr.Lit(false, t.line) }
                TokType.KW_NULL -> { advance(); Expr.Lit(null, t.line) }
                TokType.IDENT, TokType.KW_STRING -> { advance(); Expr.Var(t.text, t.line) }
                TokType.LPAREN -> {
                    advance()
                    val inner = parseExpr()
                    expect(TokType.RPAREN, "')' expected")
                    inner
                }
                TokType.LBRACE -> {
                    advance()
                    val items = mutableListOf<Expr>()
                    if (peek().type != TokType.RBRACE) {
                        do { items.add(parseExpr()) } while (match(TokType.COMMA))
                    }
                    expect(TokType.RBRACE, "'}' expected")
                    Expr.ArrInit(items, t.line)
                }
                TokType.KW_NEW -> {
                    advance()
                    val type = advance().text
                    if (match(TokType.LBRACK)) {
                        val size = parseExpr()
                        expect(TokType.RBRACK, "']' expected")
                        Expr.NewArr(type, size, t.line)
                    } else {
                        expect(TokType.LPAREN, "'(' expected")
                        val args = mutableListOf<Expr>()
                        if (peek().type != TokType.RPAREN) {
                            do { args.add(parseExpr()) } while (match(TokType.COMMA))
                        }
                        expect(TokType.RPAREN, "')' expected")
                        Expr.NewObj(type, args, t.line)
                    }
                }
                else -> throw JavaCompileError(t.line, "error: illegal start of expression '${t.text}'")
            }
        }
    }

    private class JavaRuntime(
        private val methods: Map<String, MethodDecl>,
        private val io: BufferedExecutionIO
    ) {
        private var steps = 0
        private val lineBuf = StringBuilder()

        private fun tick(line: Int) {
            if (++steps > 120_000) throw JavaCompileError(line, "RuntimeException: execution step limit exceeded")
        }

        fun invokeMethod(method: MethodDecl, args: List<Any?>, callLine: Int): Any? {
            val scope = Scope()
            method.params.forEachIndexed { idx, (_, name) ->
                scope.declare(name, args.getOrNull(idx))
            }
            return try {
                execList(method.body, scope)
                if (lineBuf.isNotEmpty() && method.name == "main") {
                    io.onStdout(lineBuf.toString())
                    lineBuf.clear()
                }
                null
            } catch (r: ReturnVal) {
                r.value
            }
        }

        private fun execList(stmts: List<Stmt>, scope: Scope) {
            for (s in stmts) exec(s, scope)
        }

        private fun exec(stmt: Stmt, scope: Scope) {
            tick(stmt.line)
            when (stmt) {
                is Stmt.Block -> execList(stmt.stmts, Scope(scope))
                is Stmt.VarDecl -> {
                    val value = stmt.init?.let { eval(it, scope) } ?: defaultForType(stmt.typeName)
                    scope.declare(stmt.name, value)
                }
                is Stmt.ExprStmt -> eval(stmt.expr, scope)
                is Stmt.IfStmt -> {
                    if (toBool(eval(stmt.cond, scope))) exec(stmt.thenBranch, scope)
                    else stmt.elseBranch?.let { exec(it, scope) }
                }
                is Stmt.WhileStmt -> {
                    while (toBool(eval(stmt.cond, scope))) {
                        tick(stmt.line)
                        try { exec(stmt.body, scope) } catch (_: BreakSig) { break } catch (_: ContinueSig) { continue }
                    }
                }
                is Stmt.ForStmt -> {
                    val loopScope = Scope(scope)
                    stmt.init?.let { exec(it, loopScope) }
                    while (stmt.cond == null || toBool(eval(stmt.cond, loopScope))) {
                        tick(stmt.line)
                        try { exec(stmt.body, Scope(loopScope)) } catch (_: BreakSig) { break } catch (_: ContinueSig) { /* next */ }
                        stmt.update?.let { eval(it, loopScope) }
                    }
                }
                is Stmt.ForEachStmt -> {
                    val arr = eval(stmt.iterable, scope) as? List<*>
                        ?: throw JavaCompileError(stmt.line, "error: for-each not applicable to expression")
                    for (item in arr) {
                        tick(stmt.line)
                        val bodyScope = Scope(scope)
                        bodyScope.declare(stmt.varName, item)
                        try { exec(stmt.body, bodyScope) } catch (_: BreakSig) { break } catch (_: ContinueSig) { continue }
                    }
                }
                is Stmt.ReturnStmt -> throw ReturnVal(stmt.value?.let { eval(it, scope) })
                is Stmt.BreakStmt -> throw BreakSig()
                is Stmt.ContinueStmt -> throw ContinueSig()
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun eval(expr: Expr, scope: Scope): Any? {
            tick(expr.line)
            return when (expr) {
                is Expr.Lit -> expr.value
                is Expr.Var -> when (expr.name) {
                    "System" -> "JAVA_SYSTEM"
                    "Math" -> "JAVA_MATH"
                    "Integer" -> "JAVA_INTEGER"
                    "Double" -> "JAVA_DOUBLE"
                    else -> scope.get(expr.name, expr.line)
                }
                is Expr.ArrInit -> expr.items.map { eval(it, scope) }.toMutableList()
                is Expr.NewArr -> {
                    val sz = toLong(eval(expr.size, scope)).toInt().coerceAtLeast(0)
                    MutableList<Any?>(sz) { defaultForType(expr.elemType) }
                }
                is Expr.NewObj -> when (expr.className) {
                    "Scanner" -> "JAVA_SCANNER"
                    else -> expr.className
                }
                is Expr.Unary -> {
                    val v = eval(expr.right, scope)
                    when (expr.op) {
                        "-" -> if (v is Double) -v else -toLong(v)
                        "+" -> v
                        "!" -> !toBool(v)
                        else -> v
                    }
                }
                is Expr.Update -> {
                    val cur = scope.get(expr.target, expr.line)
                    val delta = if (expr.op == "++") 1L else -1L
                    val next: Any = if (cur is Double) cur + delta else toLong(cur) + delta
                    scope.set(expr.target, next, expr.line)
                    if (expr.prefix) next else cur
                }
                is Expr.Binary -> {
                    if (expr.op == "&&") return toBool(eval(expr.left, scope)) && toBool(eval(expr.right, scope))
                    if (expr.op == "||") return toBool(eval(expr.left, scope)) || toBool(eval(expr.right, scope))
                    applyBin(eval(expr.left, scope), expr.op, eval(expr.right, scope), expr.line)
                }
                is Expr.Assign -> {
                    val rhs = eval(expr.value, scope)
                    when (val t = expr.target) {
                        is Expr.Var -> {
                            val res = if (expr.op == "=") rhs else applyBin(scope.get(t.name, expr.line), expr.op.dropLast(1), rhs, expr.line)
                            scope.set(t.name, res, expr.line)
                            res
                        }
                        is Expr.Index -> {
                            val list = eval(t.obj, scope) as? MutableList<Any?>
                                ?: throw JavaCompileError(expr.line, "error: array required")
                            val idx = toLong(eval(t.idx, scope)).toInt()
                            if (idx !in list.indices) throw JavaCompileError(expr.line, "ArrayIndexOutOfBoundsException: $idx")
                            list[idx] = rhs
                            rhs
                        }
                        else -> throw JavaCompileError(expr.line, "error: unexpected assignment target")
                    }
                }
                is Expr.Member -> {
                    val obj = eval(expr.obj, scope)
                    when {
                        obj == "JAVA_SYSTEM" && expr.prop == "out" -> "JAVA_OUT"
                        obj == "JAVA_SYSTEM" && expr.prop == "err" -> "JAVA_ERR"
                        obj == "JAVA_SYSTEM" && expr.prop == "in" -> "JAVA_IN"
                        obj == "JAVA_MATH" && expr.prop == "PI" -> Math.PI
                        obj is List<*> && expr.prop == "length" -> obj.size.toLong()
                        else -> BoundTarget(obj, expr.prop)
                    }
                }
                is Expr.Index -> {
                    val list = eval(expr.obj, scope) as? List<*>
                        ?: throw JavaCompileError(expr.line, "error: array required")
                    val idx = toLong(eval(expr.idx, scope)).toInt()
                    if (idx !in list.indices) throw JavaCompileError(expr.line, "ArrayIndexOutOfBoundsException: $idx")
                    list[idx]
                }
                is Expr.Call -> {
                    val args = expr.args.map { eval(it, scope) }
                    if (expr.callee is Expr.Var && methods.containsKey(expr.callee.name)) {
                        return invokeMethod(methods[expr.callee.name]!!, args, expr.line)
                    }
                    val target = eval(expr.callee, scope) as? BoundTarget
                        ?: throw JavaCompileError(expr.line, "error: cannot resolve method call")
                    invokeBound(target.receiver, target.prop, args, expr.line)
                }
            }
        }

        private fun invokeBound(receiver: Any?, prop: String, args: List<Any?>, line: Int): Any? {
            if (receiver == "JAVA_OUT") {
                val text = args.firstOrNull()?.toString() ?: ""
                when (prop) {
                    "println" -> {
                        io.onStdout(lineBuf.toString() + text)
                        lineBuf.clear()
                    }
                    "print" -> lineBuf.append(text)
                }
                return null
            }
            if (receiver == "JAVA_ERR") {
                val text = args.firstOrNull()?.toString() ?: ""
                io.onStderr(text)
                return null
            }
            if (receiver == "JAVA_SCANNER") {
                val prompt = if (lineBuf.isNotEmpty()) {
                    val p = lineBuf.toString()
                    lineBuf.clear()
                    p
                } else null
                val nextLine = io.readLine(prompt)
                return when (prop) {
                    "nextLine", "next" -> nextLine
                    "nextInt" -> nextLine.trim().toLongOrNull() ?: 0L
                    "nextDouble" -> nextLine.trim().toDoubleOrNull() ?: 0.0
                    else -> nextLine
                }
            }
            if (receiver == "JAVA_MATH") {
                return when (prop) {
                    "sqrt" -> sqrt(toDouble(args[0]))
                    "abs" -> if (args[0] is Double) abs(toDouble(args[0])) else abs(toLong(args[0]))
                    "pow" -> toDouble(args[0]).pow(toDouble(args[1]))
                    "max" -> max(toDouble(args[0]), toDouble(args[1]))
                    "min" -> min(toDouble(args[0]), toDouble(args[1]))
                    "floor" -> floor(toDouble(args[0]))
                    "ceil" -> ceil(toDouble(args[0]))
                    "round" -> round(toDouble(args[0])).toLong()
                    else -> throw JavaCompileError(line, "error: cannot find symbol Math.$prop")
                }
            }
            if (receiver == "JAVA_INTEGER" && prop == "parseInt") {
                return args[0].toString().trim().toLongOrNull()
                    ?: throw JavaCompileError(line, "NumberFormatException: For input string \"${args[0]}\"")
            }
            if (receiver == "JAVA_DOUBLE" && prop == "parseDouble") {
                return args[0].toString().trim().toDoubleOrNull()
                    ?: throw JavaCompileError(line, "NumberFormatException: For input string \"${args[0]}\"")
            }
            if (receiver is String) {
                return when (prop) {
                    "length" -> receiver.length.toLong()
                    "toUpperCase" -> receiver.uppercase()
                    "toLowerCase" -> receiver.lowercase()
                    "trim" -> receiver.trim()
                    "contains" -> receiver.contains(args[0].toString())
                    "equals" -> receiver == args[0]?.toString()
                    "substring" -> {
                        val s = toLong(args[0]).toInt()
                        val e = args.getOrNull(1)?.let { toLong(it).toInt() } ?: receiver.length
                        receiver.substring(s, e)
                    }
                    "charAt" -> receiver[toLong(args[0]).toInt()]
                    else -> throw JavaCompileError(line, "error: cannot find symbol String.$prop")
                }
            }
            throw JavaCompileError(line, "error: cannot invoke method '$prop'")
        }

        private fun applyBin(l: Any?, op: String, r: Any?, line: Int): Any? {
            if (op == "+" && (l is String || r is String)) return "${l ?: "null"}${r ?: "null"}"
            if (op == "==") return l == r
            if (op == "!=") return l != r
            val isD = l is Double || r is Double
            val ld = toDouble(l)
            val rd = toDouble(r)
            return when (op) {
                "+" -> if (isD) ld + rd else toLong(l) + toLong(r)
                "-" -> if (isD) ld - rd else toLong(l) - toLong(r)
                "*" -> if (isD) ld * rd else toLong(l) * toLong(r)
                "/" -> {
                    if (rd == 0.0) throw JavaCompileError(line, "ArithmeticException: / by zero")
                    if (isD) ld / rd else toLong(l) / toLong(r)
                }
                "%" -> if (isD) ld % rd else toLong(l) % toLong(r)
                "<" -> ld < rd
                "<=" -> ld <= rd
                ">" -> ld > rd
                ">=" -> ld >= rd
                else -> throw JavaCompileError(line, "error: unsupported operator '$op'")
            }
        }

        private fun defaultForType(type: String): Any? = when (type) {
            "int", "long" -> 0L
            "double", "float" -> 0.0
            "boolean" -> false
            else -> null
        }

        private fun toBool(v: Any?): Boolean = (v as? Boolean) ?: false
        private fun toLong(v: Any?): Long = when (v) {
            is Long -> v
            is Double -> v.toLong()
            is Char -> v.code.toLong()
            else -> 0L
        }
        private fun toDouble(v: Any?): Double = when (v) {
            is Double -> v
            is Long -> v.toDouble()
            is Char -> v.code.toDouble()
            else -> 0.0
        }
    }
}
