package com.example.engine

import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

object ExtraRuntimes {

    fun executeSql(code: String, io: BufferedExecutionIO = BufferedExecutionIO()): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.create(null)
            val statements = code.lines()
                .filterNot { it.trim().startsWith("--") }
                .joinToString("\n")
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            for (sql in statements) {
                val upper = sql.uppercase()
                if (upper.startsWith("SELECT") || upper.startsWith("PRAGMA") || upper.startsWith("WITH")) {
                    db.rawQuery(sql, null).use { cursor ->
                        val cols = cursor.columnNames
                        val rows = mutableListOf<List<String>>()
                        while (cursor.moveToNext()) {
                            rows.add((0 until cols.size).map { idx -> cursor.getString(idx) ?: "NULL" })
                        }
                        if (cols.isNotEmpty()) {
                            val widths = cols.indices.map { c ->
                                maxOf(cols[c].length, rows.maxOfOrNull { it[c].length } ?: 0)
                            }
                            val sep = "+" + widths.joinToString("+") { "-".repeat(it + 2) } + "+"
                            io.onStdout(sep)
                            io.onStdout("| " + cols.indices.joinToString(" | ") { cols[it].padEnd(widths[it]) } + " |")
                            io.onStdout(sep)
                            for (row in rows) {
                                io.onStdout("| " + row.indices.joinToString(" | ") { row[it].padEnd(widths[it]) } + " |")
                            }
                            io.onStdout(sep)
                            io.onStdout("(${rows.size} row${if (rows.size == 1) "" else "s"})")
                        }
                    }
                } else {
                    db.execSQL(sql)
                    io.onStdout("OK: ${sql.lines().first().take(52)}")
                }
            }
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("SQLite Error: ${e.message}")
        } finally {
            db?.close()
        }
        return ExecutionResult(exitCode, io.stdout, io.stderr, System.currentTimeMillis() - start, "SQLite 3.45 (In-Memory)")
    }

    fun validateJson(code: String): List<CodeDiagnostic> {
        if (code.isBlank()) return emptyList()
        return try {
            JSONTokener(code).nextValue()
            emptyList()
        } catch (e: Exception) {
            listOf(CodeDiagnostic(1, 1, "JSON Error: ${e.message ?: "Invalid JSON"}"))
        }
    }

    fun executeJson(code: String, io: BufferedExecutionIO = BufferedExecutionIO()): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        try {
            when (val parsed = JSONTokener(code).nextValue()) {
                is JSONObject -> {
                    io.onStdout("Valid JSON Object (${parsed.length()} top-level keys)")
                    parsed.toString(2).lines().forEach { io.onStdout(it) }
                }
                is JSONArray -> {
                    io.onStdout("Valid JSON Array (${parsed.length()} elements)")
                    parsed.toString(2).lines().forEach { io.onStdout(it) }
                }
                else -> io.onStdout("Valid JSON Value: $parsed")
            }
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("JSON Parse Error: ${e.message}")
        }
        return ExecutionResult(exitCode, io.stdout, io.stderr, System.currentTimeMillis() - start, "JSON Validator")
    }

    fun executeLua(code: String, io: BufferedExecutionIO = BufferedExecutionIO()): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        try {
            val jsLines = mutableListOf<String>()
            for (raw in code.lines()) {
                val noComment = raw.substringBefore("--").trim()
                if (noComment.isEmpty()) continue
                val converted = when {
                    noComment.startsWith("local function ") -> "function ${noComment.removePrefix("local function ").trim()} {"
                    noComment.startsWith("function ") -> "function ${noComment.removePrefix("function ").trim()} {"
                    noComment.startsWith("for ") && noComment.contains("=") && noComment.endsWith(" do") -> {
                        val body = noComment.removePrefix("for ").removeSuffix(" do").trim()
                        val varName = body.substringBefore("=").trim()
                        val rangeParts = body.substringAfter("=").split(",").map { it.trim() }
                        val from = rangeParts.getOrElse(0) { "1" }
                        val to = rangeParts.getOrElse(1) { "1" }
                        val step = rangeParts.getOrElse(2) { "1" }
                        "for (let $varName = $from; $varName <= $to; $varName += $step) {"
                    }
                    noComment.startsWith("while ") && noComment.endsWith(" do") ->
                        "while (${convertLuaExpr(noComment.removePrefix("while ").removeSuffix(" do").trim())}) {"
                    noComment.startsWith("if ") && noComment.endsWith(" then") ->
                        "if (${convertLuaExpr(noComment.removePrefix("if ").removeSuffix(" then").trim())}) {"
                    noComment.startsWith("elseif ") && noComment.endsWith(" then") ->
                        "} else if (${convertLuaExpr(noComment.removePrefix("elseif ").removeSuffix(" then").trim())}) {"
                    noComment == "else" -> "} else {"
                    noComment == "end" -> "}"
                    noComment.startsWith("local ") -> "let " + convertLuaExpr(noComment.removePrefix("local ")) + ";"
                    else -> convertLuaExpr(noComment) + ";"
                }
                jsLines.add(converted)
            }
            val prelude = "function print(a, b, c) { const vals = []; if (a !== undefined) vals.push(a); if (b !== undefined) vals.push(b); if (c !== undefined) vals.push(c); console.log(vals.join(' ')); }\n"
            val result = JavaScriptInterpreter.execute(prelude + jsLines.joinToString("\n"), io)
            exitCode = result.exitCode
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("Lua Error: ${e.message}")
        }
        return ExecutionResult(exitCode, io.stdout, io.stderr, System.currentTimeMillis() - start, "Lua 5.4 (Inbuilt)")
    }

    private fun convertLuaExpr(expr: String): String {
        return expr
            .replace("..", " + ")
            .replace("~=", " != ")
            .replace(Regex("""\band\b"""), "&&")
            .replace(Regex("""\bor\b"""), "||")
            .replace(Regex("""\bnot\b"""), "!")
            .replace(Regex("""\bnil\b"""), "null")
    }

    fun inspectMarkdown(code: String, io: BufferedExecutionIO = BufferedExecutionIO()): ExecutionResult {
        val start = System.currentTimeMillis()
        val lines = code.lines()
        val headings = lines.filter { it.trimStart().startsWith("#") }
        val words = code.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.size
        io.onStdout("Markdown Summary:")
        io.onStdout("  Lines: ${lines.size} | Words: $words | Headings: ${headings.size}")
        if (headings.isNotEmpty()) {
            io.onStdout("Outline:")
            headings.forEach { io.onStdout("  $it") }
        }
        return ExecutionResult(0, io.stdout, io.stderr, System.currentTimeMillis() - start, "Markdown Inspector")
    }
}
