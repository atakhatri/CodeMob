package com.example.engine

object CFamilyInterpreters {

    // ---------------------------------------------------------
    // 1. C99 Compiler & Runner (supports printf, scanf, functions, loops, recursion)
    // ---------------------------------------------------------
    fun executeC(code: String, io: BufferedExecutionIO): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        try {
            val body = code.lines()
                .filterNot { it.trim().startsWith("#include") || it.trim().startsWith("#define") }
                .joinToString("\n")
                // Function definitions: int foo(int a, double b) { -> function foo(a, b) {
                .replace(Regex("""\b(?:static\s+|const\s+|unsigned\s+)?(?:int|long|double|float|char\s*\*|char|void)\s+([A-Za-z_]\w*)\s*\(([^)]*)\)\s*\{""")) { m ->
                    val name = m.groupValues[1]
                    val rawParams = m.groupValues[2].trim()
                    val params = if (rawParams.isEmpty() || rawParams == "void") "" else {
                        rawParams.split(',').map { it.trim().substringAfterLast(' ').trimStart('*').removeSuffix("[]") }.joinToString(", ")
                    }
                    "function $name($params) {"
                }
                // scanf("%d", &x); -> x = __scanf("%d");
                .replace(Regex("""scanf\s*\(\s*("[^"]*")\s*,\s*&?([A-Za-z_]\w*)\s*\)\s*;""")) { m ->
                    "${m.groupValues[2]} = __scanf(${m.groupValues[1]});"
                }
                // Array declaration with initializer: int arr[] = {1, 2, 3}; -> let arr = [1, 2, 3];
                .replace(Regex("""\b(?:const\s+)?(?:int|long|double|float|char)\s+([A-Za-z_]\w*)\s*\[\d*\]\s*=\s*\{([^}]*)\}""")) { m ->
                    "let ${m.groupValues[1]} = [${m.groupValues[2]}]"
                }
                // Local typed variable declarations
                .replace(Regex("""\b(?:const\s+|unsigned\s+)?(?:int|long|double|float|char\s*\*|char)\s+([A-Za-z_]\w*)""")) { m ->
                    "let ${m.groupValues[1]}"
                }
                .replace(Regex("""\bNULL\b"""), "null")

            val prelude = """
                let __cBuf = "";
                function printf(fmt, a, b, c, d) {
                    let vals = [a, b, c, d];
                    let vi = 0;
                    let out = "" + fmt;
                    let res = "";
                    for (let i = 0; i < out.length; i++) {
                        if (out[i] === "%" && i + 1 < out.length) {
                            let spec = out[i + 1];
                            if (spec === "." && i + 3 < out.length && out[i + 3] === "f") {
                                let prec = parseInt(out[i + 2]);
                                let num = Number(vals[vi++]);
                                let factor = 10 ** prec;
                                res += "" + (Math.round(num * factor) / factor);
                                i += 3;
                                continue;
                            }
                            if (spec === "d" || spec === "i" || spec === "l") {
                                res += "" + parseInt(vals[vi++]);
                                if (spec === "l" && i + 2 < out.length && out[i + 2] === "d") i += 2; else i += 1;
                                continue;
                            }
                            if (spec === "f" || spec === "s" || spec === "c") {
                                res += "" + vals[vi++];
                                i += 1;
                                continue;
                            }
                        }
                        res += out[i];
                    }
                    __cBuf += res;
                    if (__cBuf.includes("\n")) {
                        let parts = __cBuf.split("\n");
                        for (let p = 0; p < parts.length - 1; p++) { console.log(parts[p]); }
                        __cBuf = parts[parts.length - 1];
                    }
                }
                function __scanf(fmt) {
                    if (__cBuf.length > 0) {
                        let line = prompt(__cBuf);
                        __cBuf = "";
                        return fmt.includes("d") || fmt.includes("f") ? Number(line) : line;
                    }
                    let line = prompt("");
                    return fmt.includes("d") || fmt.includes("f") ? Number(line) : line;
                }
            """.trimIndent() + "\n"

            val epilogue = "\nmain();\nif (__cBuf.length > 0) { console.log(__cBuf); }\n"
            val jsRes = JavaScriptInterpreter.execute(prelude + body + epilogue, io)
            exitCode = jsRes.exitCode
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("C99 Error: ${e.message}")
        }
        return ExecutionResult(exitCode, io.stdout, io.stderr, System.currentTimeMillis() - start, "C99 (Inbuilt)")
    }

    // ---------------------------------------------------------
    // 2. C++17 Compiler & Runner (supports cout, cin, getline, string, vector, functions, loops)
    // ---------------------------------------------------------
    fun executeCpp(code: String, io: BufferedExecutionIO): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        try {
            val transformedLines = mutableListOf<String>()
            for (raw in code.lines()) {
                val trimmed = raw.trim()
                if (trimmed.startsWith("#include") || trimmed.startsWith("#define") || trimmed.startsWith("using namespace")) {
                    continue
                }
                var line = raw
                    .replace("std::cout", "cout")
                    .replace("std::cin", "cin")
                    .replace("std::endl", "endl")
                    .replace("std::string", "string")
                    .replace("std::vector", "vector")

                // Convert cout << a << b << endl;
                val coutMatch = Regex("""^\s*cout\s*<<(.+);\s*$""").find(line)
                if (coutMatch != null) {
                    val parts = splitStreamOps(coutMatch.groupValues[1], "<<")
                    val endsWithEndl = parts.lastOrNull()?.trim() == "endl"
                    val exprParts = if (endsWithEndl) parts.dropLast(1) else parts
                    val joined = if (exprParts.isEmpty()) "\"\"" else exprParts.joinToString(" + \"\" + ") { "(${it.trim()})" }
                    line = if (endsWithEndl) "__coutLine($joined);" else "__coutPart($joined);"
                }

                // Convert getline(cin, name);
                val getlineMatch = Regex("""^\s*getline\s*\(\s*cin\s*,\s*([A-Za-z_]\w*)\s*\)\s*;\s*$""").find(line)
                if (getlineMatch != null) {
                    line = "${getlineMatch.groupValues[1]} = __cinLine(false);"
                }

                // Convert cin >> x; or cin >> a >> b;
                val cinMatch = Regex("""^\s*cin\s*>>(.+);\s*$""").find(line)
                if (cinMatch != null) {
                    val vars = cinMatch.groupValues[1].split(">>").map { it.trim() }.filter { it.isNotEmpty() }
                    line = vars.joinToString(" ") { v -> "$v = __cinAuto();" }
                }

                transformedLines.add(line)
            }

            val body = transformedLines.joinToString("\n")
                // Function definitions
                .replace(Regex("""\b(?:static\s+|const\s+|inline\s+)?(?:int|long|double|float|bool|char|string|void|auto)\s+([A-Za-z_]\w*)\s*\(([^)]*)\)\s*\{""")) { m ->
                    val name = m.groupValues[1]
                    val rawParams = m.groupValues[2].trim()
                    val params = if (rawParams.isEmpty() || rawParams == "void") "" else {
                        rawParams.split(',').map { it.trim().substringAfterLast(' ').trimStart('&', '*') }.joinToString(", ")
                    }
                    "function $name($params) {"
                }
                // vector<int> v = {1, 2, 3}; -> let v = [1, 2, 3];
                .replace(Regex("""\bvector\s*<[^>]+>\s+([A-Za-z_]\w*)\s*=\s*\{([^}]*)\}""")) { m ->
                    "let ${m.groupValues[1]} = [${m.groupValues[2]}]"
                }
                .replace(Regex("""\bvector\s*<[^>]+>\s+([A-Za-z_]\w*)""")) { m ->
                    "let ${m.groupValues[1]} = []"
                }
                .replace(".push_back(", ".push(")
                .replace(".size()", ".length")
                // Typed variables
                .replace(Regex("""\b(?:const\s+)?(?:int|long|double|float|bool|char|string|auto)\s+([A-Za-z_]\w*)""")) { m ->
                    "let ${m.groupValues[1]}"
                }
                .replace(Regex("""\bnullptr\b"""), "null")

            val prelude = """
                let __cppBuf = "";
                function __coutPart(v) { __cppBuf += "" + v; }
                function __coutLine(v) { console.log(__cppBuf + v); __cppBuf = ""; }
                function __cinLine(asNum) {
                    let raw = prompt(__cppBuf);
                    __cppBuf = "";
                    return asNum ? Number(raw) : raw;
                }
                function __cinAuto() {
                    let raw = prompt(__cppBuf);
                    __cppBuf = "";
                    let trimmed = raw.trim();
                    let n = Number(trimmed);
                    return (trimmed !== "" && !isNaN(n)) ? n : raw;
                }
                function isNaN(x) { return x !== x; }
            """.trimIndent() + "\n"

            val epilogue = "\nmain();\nif (__cppBuf.length > 0) { console.log(__cppBuf); }\n"
            val jsRes = JavaScriptInterpreter.execute(prelude + body + epilogue, io)
            exitCode = jsRes.exitCode
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("C++17 Error: ${e.message}")
        }
        return ExecutionResult(exitCode, io.stdout, io.stderr, System.currentTimeMillis() - start, "C++17 (Inbuilt)")
    }

    // ---------------------------------------------------------
    // 3. C# 12 (.NET) Runner (supports Program.Main, top-level, Console.WriteLine/ReadLine, $"...", foreach, static methods)
    // ---------------------------------------------------------
    fun executeCSharp(code: String, io: BufferedExecutionIO): ExecutionResult {
        val start = System.currentTimeMillis()
        var exitCode = 0
        try {
            var cleaned = code.lines()
                .filterNot { it.trim().startsWith("using ") }
                .joinToString("\n")

            // Convert C# interpolated strings $"Hello {name}!" -> `Hello ${name}!`
            cleaned = convertCSharpInterpolatedStrings(cleaned)

            // Unwrap outer namespace / class Program block if present
            val hasClassMain = Regex("""\bstatic\s+(?:void|int)\s+Main\s*\(""").containsMatchIn(cleaned)
            if (hasClassMain) {
                cleaned = cleaned
                    .replace(Regex("""\bnamespace\s+[A-Za-z0-9_.]+\s*\{"""), "")
                    .replace(Regex("""\b(?:public\s+|internal\s+)?class\s+[A-Za-z_]\w*\s*\{"""), "")
                // Remove matching trailing closing braces for unwrapped namespace/class
                val openCount = cleaned.count { it == '{' }
                val closeCount = cleaned.count { it == '}' }
                repeat((closeCount - openCount).coerceAtLeast(0)) {
                    val lastBrace = cleaned.lastIndexOf('}')
                    if (lastBrace >= 0) cleaned = cleaned.removeRange(lastBrace, lastBrace + 1)
                }
            }

            cleaned = cleaned
                // Method declarations
                .replace(Regex("""\b(?:public\s+|private\s+|protected\s+|internal\s+)?(?:static\s+)?(?:void|int|long|double|float|decimal|bool|char|string|var)\s+([A-Za-z_]\w*)\s*\(([^)]*)\)\s*\{""")) { m ->
                    val name = m.groupValues[1]
                    val rawParams = m.groupValues[2].trim()
                    val params = if (rawParams.isEmpty()) "" else {
                        rawParams.split(',').map { it.trim().substringAfterLast(' ') }.joinToString(", ")
                    }
                    "function $name($params) {"
                }
                // foreach (var x in items) -> for (const x of items)
                .replace(Regex("""\bforeach\s*\(\s*(?:var|int|double|string|bool|long)\s+([A-Za-z_]\w*)\s+in\s+([^)]+)\)""")) { m ->
                    "for (const ${m.groupValues[1]} of ${m.groupValues[2]})"
                }
                // Array init: int[] nums = {1, 2, 3}; -> let nums = [1, 2, 3];
                .replace(Regex("""\b(?:int|double|string|bool|long)\[\]\s+([A-Za-z_]\w*)\s*=\s*(?:new\s+\w+\[\]\s*)?\{([^}]*)\}""")) { m ->
                    "let ${m.groupValues[1]} = [${m.groupValues[2]}]"
                }
                // Local typed variables
                .replace(Regex("""\b(?:const\s+)?(?:int|long|double|float|decimal|bool|char|string|var)\s+([A-Za-z_]\w*)""")) { m ->
                    "let ${m.groupValues[1]}"
                }
                .replace("int.Parse(", "parseInt(")
                .replace("double.Parse(", "parseFloat(")
                .replace(".Length", ".length")
                .replace(".ToUpper()", ".toUpperCase()")
                .replace(".ToLower()", ".toLowerCase()")
                .replace("Math.Sqrt(", "Math.sqrt(")
                .replace("Math.Abs(", "Math.abs(")
                .replace("Math.Pow(", "Math.pow(")
                .replace("Math.Max(", "Math.max(")
                .replace("Math.Min(", "Math.min(")
                .replace("Math.Round(", "Math.round(")
                .replace("Math.Floor(", "Math.floor(")
                .replace("Math.Ceiling(", "Math.ceil(")

            val prelude = """
                let __csBuf = "";
                const Console = {
                    WriteLine: (v) => {
                        let text = v === undefined ? "" : "" + v;
                        console.log(__csBuf + text);
                        __csBuf = "";
                    },
                    Write: (v) => {
                        __csBuf += (v === undefined ? "" : "" + v);
                    },
                    ReadLine: () => {
                        let line = prompt(__csBuf);
                        __csBuf = "";
                        return line;
                    }
                };
            """.trimIndent() + "\n"

            val epilogue = if (hasClassMain) {
                "\nMain([]);\nif (__csBuf.length > 0) { console.log(__csBuf); }\n"
            } else {
                "\nif (__csBuf.length > 0) { console.log(__csBuf); }\n"
            }

            val jsRes = JavaScriptInterpreter.execute(prelude + cleaned + epilogue, io)
            exitCode = jsRes.exitCode
        } catch (e: Exception) {
            exitCode = 1
            io.onStderr("C# Error: ${e.message}")
        }
        return ExecutionResult(exitCode, io.stdout, io.stderr, System.currentTimeMillis() - start, "C# 12 (Inbuilt)")
    }

    private fun convertCSharpInterpolatedStrings(src: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < src.length) {
            if (src[i] == '$' && i + 1 < src.length && src[i + 1] == '"') {
                sb.append('`')
                i += 2
                while (i < src.length && src[i] != '"') {
                    if (src[i] == '\\' && i + 1 < src.length) {
                        sb.append(src[i]).append(src[i + 1])
                        i += 2
                    } else if (src[i] == '{') {
                        sb.append("\${")
                        i++
                    } else {
                        sb.append(src[i])
                        i++
                    }
                }
                if (i < src.length && src[i] == '"') i++
                sb.append('`')
            } else {
                sb.append(src[i])
                i++
            }
        }
        return sb.toString()
    }

    private fun splitStreamOps(expr: String, op: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inStr = false
        var i = 0
        while (i < expr.length) {
            val ch = expr[i]
            if (ch == '\\' && inStr && i + 1 < expr.length) {
                cur.append(ch).append(expr[i + 1])
                i += 2
                continue
            }
            if (ch == '"') inStr = !inStr
            if (!inStr && expr.startsWith(op, i)) {
                result.add(cur.toString())
                cur.clear()
                i += op.length
                continue
            }
            cur.append(ch)
            i++
        }
        if (cur.isNotEmpty()) result.add(cur.toString())
        return result
    }
}
