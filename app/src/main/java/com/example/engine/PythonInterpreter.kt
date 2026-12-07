package com.example.engine

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

object PythonInterpreter {

    private class ReturnSignal(val value: Any?) : RuntimeException()
    private class BreakSignal : RuntimeException()
    private class ContinueSignal : RuntimeException()

    private data class PyTuple(val items: List<Any?>)
    private data class PySet(val items: LinkedHashSet<Any?>)

    private data class PyFunction(
        val name: String,
        val params: List<PyParam>,
        val body: List<PyStmt>,
        val closure: Env,
        val isStaticMethod: Boolean = false,
        val isClassMethod: Boolean = false,
        val isProperty: Boolean = false
    )

    private data class PyLambda(
        val params: List<PyParam>,
        val body: PyExpr,
        val closure: Env
    )

    private class PyClass(
        val name: String,
        val bases: List<PyClass>,
        val attrs: MutableMap<String, Any?> = linkedMapOf()
    ) {
        fun lookup(attr: String): Pair<Boolean, Any?> {
            if (attrs.containsKey(attr)) return true to attrs[attr]
            for (b in bases) {
                val res = b.lookup(attr)
                if (res.first) return res
            }
            return false to null
        }
    }

    private class PyInstance(
        val pyClass: PyClass,
        val fields: MutableMap<String, Any?> = linkedMapOf()
    )

    private data class BoundUserMethod(val receiver: Any?, val func: PyFunction)
    private data class BoundBuiltinMethod(val receiver: Any?, val name: String)
    private data class PyBuiltinFunc(val name: String, val fn: (List<Any?>, Map<String, Any?>, Int) -> Any?)
    private data class PyModule(val name: String, val members: Map<String, Any?>)
    private data class PyDefaultDict(val factory: Any?, val map: LinkedHashMap<Any?, Any?> = linkedMapOf())
    private data class PyDeque(val list: ArrayDeque<Any?> = ArrayDeque())

    private class Env(val parent: Env? = null, val isGlobal: Boolean = false) {
        val values = linkedMapOf<String, Any?>()
        val globalsDeclared = mutableSetOf<String>()

        fun has(name: String): Boolean {
            if (values.containsKey(name)) return true
            return parent?.has(name) ?: false
        }

        fun get(name: String, line: Int): Any? {
            if (values.containsKey(name)) return values[name]
            if (parent != null) return parent.get(name, line)
            throw PyError(line, "NameError: name '$name' is not defined")
        }

        fun set(name: String, value: Any?) {
            if (name in globalsDeclared && parent != null) {
                var root = this
                while (root.parent != null) root = root.parent!!
                root.values[name] = value
            } else {
                values[name] = value
            }
        }
    }

    fun validateSyntax(code: String): CodeDiagnostic? {
        return try {
            val tokens = PythonLexer.tokenize(code)
            PythonParser(tokens).parseProgram()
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
            val tokens = PythonLexer.tokenize(code)
            val program = PythonParser(tokens).parseProgram()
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

    private class Runtime(private val io: BufferedExecutionIO) {
        val globalEnv = Env(isGlobal = true)
        private val objectClass = PyClass("object", emptyList())
        private var steps = 0
        private val maxSteps = 250_000

        init {
            globalEnv.set("object", objectClass)
            globalEnv.set("__name__", "__main__")
            registerBuiltins()
        }

        private fun tick(line: Int) {
            if (++steps > maxSteps) {
                throw PyError(line, "RuntimeError: execution step limit exceeded (possible infinite loop)")
            }
        }

        private fun registerBuiltins() {
            fun add(name: String, fn: (List<Any?>, Map<String, Any?>, Int) -> Any?) {
                globalEnv.set(name, PyBuiltinFunc(name, fn))
            }

            add("print") { args, kwargs, _ ->
                val sep = kwargs["sep"]?.let { formatValue(it) } ?: " "
                val end = kwargs["end"]?.let { formatValue(it) } ?: "\n"
                val lineText = args.joinToString(sep) { formatValue(it) }
                if (end == "\n") {
                    io.onStdout(lineText)
                } else {
                    io.onStdout(lineText + end.trimEnd('\n'))
                }
                null
            }
            add("input") { args, _, _ ->
                val prompt = args.firstOrNull()?.let { formatValue(it) }
                io.readLine(prompt)
            }
            add("len") { args, _, line -> pyLen(args.firstOrNull(), line) }
            add("range") { args, _, line ->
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
                    if (out.size > 100_000) throw PyError(line, "MemoryError: range too large")
                }
                out
            }
            add("enumerate") { args, kwargs, line ->
                val items = toIterableList(args.firstOrNull(), line)
                val startIdx = (args.getOrNull(1) ?: kwargs["start"])?.let { toLong(it, line) } ?: 0L
                items.mapIndexed { idx, v -> PyTuple(listOf(startIdx + idx, v)) }.toMutableList()
            }
            add("zip") { args, _, line ->
                if (args.isEmpty()) mutableListOf<Any?>()
                else {
                    val lists = args.map { toIterableList(it, line) }
                    val minSize = lists.minOf { it.size }
                    (0 until minSize).map { i -> PyTuple(lists.map { it[i] }) }.toMutableList()
                }
            }
            add("reversed") { args, _, line -> toIterableList(args.firstOrNull(), line).reversed().toMutableList() }
            add("map") { args, _, line ->
                val fn = args[0]
                val list = toIterableList(args[1], line)
                list.map { callValue(fn, listOf(it), emptyMap(), line) }.toMutableList()
            }
            add("filter") { args, _, line ->
                val fn = args[0]
                val list = toIterableList(args[1], line)
                list.filter { item ->
                    if (fn == null) isTruthy(item) else isTruthy(callValue(fn, listOf(item), emptyMap(), line))
                }.toMutableList()
            }
            add("any") { args, _, line -> toIterableList(args.firstOrNull(), line).any { isTruthy(it) } }
            add("all") { args, _, line -> toIterableList(args.firstOrNull(), line).all { isTruthy(it) } }
            add("int") { args, _, line ->
                val base = args.getOrNull(1)?.let { toLong(it, line).toInt() }
                when (val x = args.firstOrNull()) {
                    null -> 0L
                    is Long -> x
                    is Double -> x.toLong()
                    is Boolean -> if (x) 1L else 0L
                    is String -> {
                        val s = x.trim()
                        if (base != null) s.toLongOrNull(base) ?: throw PyError(line, "ValueError: invalid literal for int(): '$x'")
                        else s.toLongOrNull() ?: throw PyError(line, "ValueError: invalid literal for int(): '$x'")
                    }
                    else -> throw PyError(line, "TypeError: int() argument unsupported")
                }
            }
            add("float") { args, _, line -> if (args.isEmpty()) 0.0 else toDouble(args[0], line) }
            add("str") { args, _, _ -> if (args.isEmpty()) "" else formatValue(args[0]) }
            add("repr") { args, _, _ -> formatRepr(args.firstOrNull()) }
            add("bool") { args, _, _ -> isTruthy(args.firstOrNull()) }
            add("list") { args, _, line ->
                if (args.isEmpty()) mutableListOf<Any?>() else toIterableList(args[0], line).toMutableList()
            }
            add("tuple") { args, _, line ->
                if (args.isEmpty()) PyTuple(emptyList()) else PyTuple(toIterableList(args[0], line))
            }
            add("set") { args, _, line ->
                if (args.isEmpty()) PySet(linkedSetOf()) else PySet(LinkedHashSet(toIterableList(args[0], line)))
            }
            add("dict") { args, kwargs, line ->
                val m = linkedMapOf<Any?, Any?>()
                if (args.isNotEmpty()) {
                    when (val first = args[0]) {
                        is Map<*, *> -> for ((k, v) in first) m[k] = v
                        is PyDefaultDict -> for ((k, v) in first.map) m[k] = v
                        else -> for (item in toIterableList(first, line)) {
                            val pair = toIterableList(item, line)
                            if (pair.size != 2) throw PyError(line, "ValueError: dictionary update sequence element has length ${pair.size}; 2 is required")
                            m[pair[0]] = pair[1]
                        }
                    }
                }
                for ((k, v) in kwargs) m[k] = v
                m
            }
            add("abs") { args, _, line ->
                when (val x = args.firstOrNull()) {
                    is Long -> abs(x)
                    is Double -> abs(x)
                    else -> throw PyError(line, "TypeError: bad operand type for abs()")
                }
            }
            add("round") { args, _, line ->
                val v = toDouble(args[0], line)
                val digits = args.getOrNull(1)?.let { toLong(it, line).toInt() }
                if (digits == null) round(v).toLong()
                else {
                    val factor = 10.0.pow(digits)
                    round(v * factor) / factor
                }
            }
            add("pow") { args, _, line ->
                val a = toDouble(args[0], line)
                val b = toDouble(args[1], line)
                val res = a.pow(b)
                if (args.size >= 3) {
                    res.toLong() % toLong(args[2], line)
                } else if (args[0] is Long && args[1] is Long && (args[1] as Long) >= 0) {
                    res.toLong()
                } else res
            }
            add("divmod") { args, _, line ->
                val a = toLong(args[0], line)
                val b = toLong(args[1], line)
                PyTuple(listOf(Math.floorDiv(a, b), Math.floorMod(a, b)))
            }
            add("sum") { args, _, line ->
                val list = toIterableList(args.firstOrNull(), line)
                var accD = args.getOrNull(1)?.let { toDouble(it, line) } ?: 0.0
                var allLong = args.getOrNull(1) == null || args.getOrNull(1) is Long
                var accL = if (allLong) (args.getOrNull(1) as? Long ?: 0L) else 0L
                for (item in list) {
                    when (item) {
                        is Long -> { accL += item; accD += item }
                        is Double -> { allLong = false; accD += item }
                        is Boolean -> { val v = if (item) 1L else 0L; accL += v; accD += v }
                        else -> throw PyError(line, "TypeError: unsupported operand type for sum()")
                    }
                }
                if (allLong) accL else accD
            }
            add("min") { args, kwargs, line ->
                val list = if (args.size == 1) toIterableList(args[0], line) else args
                if (list.isEmpty()) return@add kwargs["default"] ?: throw PyError(line, "ValueError: min() arg is empty")
                val keyFn = kwargs["key"]
                list.reduce { acc, item ->
                    val kAcc = if (keyFn != null) callValue(keyFn, listOf(acc), emptyMap(), line) else acc
                    val kItem = if (keyFn != null) callValue(keyFn, listOf(item), emptyMap(), line) else item
                    if (compareValuesPy(kItem, kAcc, line) < 0) item else acc
                }
            }
            add("max") { args, kwargs, line ->
                val list = if (args.size == 1) toIterableList(args[0], line) else args
                if (list.isEmpty()) return@add kwargs["default"] ?: throw PyError(line, "ValueError: max() arg is empty")
                val keyFn = kwargs["key"]
                list.reduce { acc, item ->
                    val kAcc = if (keyFn != null) callValue(keyFn, listOf(acc), emptyMap(), line) else acc
                    val kItem = if (keyFn != null) callValue(keyFn, listOf(item), emptyMap(), line) else item
                    if (compareValuesPy(kItem, kAcc, line) > 0) item else acc
                }
            }
            add("sorted") { args, kwargs, line ->
                val list = toIterableList(args.firstOrNull(), line).toMutableList()
                val keyFn = kwargs["key"]
                val rev = isTruthy(kwargs["reverse"])
                list.sortWith { a, b ->
                    val ka = if (keyFn != null) callValue(keyFn, listOf(a), emptyMap(), line) else a
                    val kb = if (keyFn != null) callValue(keyFn, listOf(b), emptyMap(), line) else b
                    val cmp = compareValuesPy(ka, kb, line)
                    if (rev) -cmp else cmp
                }
                list
            }
            add("ord") { args, _, line ->
                val s = args.firstOrNull() as? String ?: throw PyError(line, "TypeError: ord() expected string")
                if (s.length != 1) throw PyError(line, "TypeError: ord() expected a character")
                s[0].code.toLong()
            }
            add("chr") { args, _, line -> toLong(args.firstOrNull(), line).toInt().toChar().toString() }
            add("bin") { args, _, line ->
                val v = toLong(args.firstOrNull(), line)
                if (v < 0) "-0b${(-v).toString(2)}" else "0b${v.toString(2)}"
            }
            add("hex") { args, _, line ->
                val v = toLong(args.firstOrNull(), line)
                if (v < 0) "-0x${(-v).toString(16)}" else "0x${v.toString(16)}"
            }
            add("oct") { args, _, line ->
                val v = toLong(args.firstOrNull(), line)
                if (v < 0) "-0o${(-v).toString(8)}" else "0o${v.toString(8)}"
            }
            add("type") { args, _, _ ->
                when (val x = args.firstOrNull()) {
                    null -> "<class 'NoneType'>"
                    is Long -> "<class 'int'>"
                    is Double -> "<class 'float'>"
                    is String -> "<class 'str'>"
                    is Boolean -> "<class 'bool'>"
                    is List<*> -> "<class 'list'>"
                    is PyTuple -> "<class 'tuple'>"
                    is PySet -> "<class 'set'>"
                    is Map<*, *>, is PyDefaultDict -> "<class 'dict'>"
                    is PyInstance -> "<class '${x.pyClass.name}'>"
                    is PyClass -> "<class 'type'>"
                    else -> "<class 'object'>"
                }
            }
            add("isinstance") { args, _, _ ->
                val obj = args.getOrNull(0)
                val target = args.getOrNull(1)
                when (target) {
                    is PyClass -> obj is PyInstance && isClassOrSubclass(obj.pyClass, target)
                    is PyBuiltinFunc -> when (target.name) {
                        "int" -> obj is Long || obj is Boolean
                        "float" -> obj is Double
                        "str" -> obj is String
                        "bool" -> obj is Boolean
                        "list" -> obj is List<*>
                        "tuple" -> obj is PyTuple
                        "set" -> obj is PySet
                        "dict" -> obj is Map<*, *> || obj is PyDefaultDict
                        else -> false
                    }
                    else -> false
                }
            }
            add("hasattr") { args, _, _ ->
                val obj = args.getOrNull(0)
                val name = args.getOrNull(1)?.toString() ?: ""
                when (obj) {
                    is PyInstance -> name == "__dict__" || name == "__class__" ||
                        obj.fields.containsKey(name) || obj.pyClass.lookup(name).first
                    is PyClass -> name == "__dict__" || name == "__name__" || name == "__bases__" ||
                        obj.lookup(name).first
                    is PyModule -> name == "__name__" || obj.members.containsKey(name)
                    else -> false
                }
            }
            add("getattr") { args, _, line ->
                val obj = args.getOrNull(0)
                val name = args.getOrNull(1)?.toString() ?: ""
                try {
                    evalAttr(obj, name, line)
                } catch (_: PyError) {
                    if (args.size >= 3) args[2]
                    else throw PyError(line, "AttributeError: object has no attribute '$name'")
                }
            }
            add("setattr") { args, _, line ->
                val target = args.getOrNull(0)
                val name = args.getOrNull(1)?.toString() ?: ""
                val value = args.getOrNull(2)
                when (target) {
                    is PyInstance -> {
                        if (name == "__dict__" && value is Map<*, *>) {
                            target.fields.clear()
                            value.forEach { (k, v) -> target.fields[k.toString()] = v }
                        } else {
                            target.fields[name] = value
                        }
                    }
                    is PyClass -> target.attrs[name] = value
                    else -> throw PyError(line, "TypeError: setattr target must be an instance or class")
                }
                null
            }
            add("delattr") { args, _, line ->
                val target = args.getOrNull(0)
                val name = args.getOrNull(1)?.toString() ?: ""
                when (target) {
                    is PyInstance -> {
                        if (!target.fields.containsKey(name)) {
                            throw PyError(line, "AttributeError: '${target.pyClass.name}' object has no attribute '$name'")
                        }
                        target.fields.remove(name)
                    }
                    is PyClass -> target.attrs.remove(name)
                    else -> throw PyError(line, "TypeError: delattr target must be an instance or class")
                }
                null
            }
            add("vars") { args, _, line ->
                val target = args.firstOrNull()
                    ?: throw PyError(line, "TypeError: vars() expects an object argument")
                when (target) {
                    is PyInstance -> target.fields
                    is PyClass -> target.attrs
                    is PyModule -> target.members.toMutableMap()
                    else -> throw PyError(line, "TypeError: vars() argument must have __dict__ attribute")
                }
            }
            add("dir") { args, _, _ ->
                val target = args.firstOrNull()
                val names = linkedSetOf<String>()
                when (target) {
                    is PyInstance -> {
                        names.addAll(listOf("__class__", "__dict__"))
                        names.addAll(target.fields.keys)
                        var cur: List<PyClass> = listOf(target.pyClass)
                        val visited = mutableSetOf<PyClass>()
                        while (cur.isNotEmpty()) {
                            val next = mutableListOf<PyClass>()
                            for (c in cur) {
                                if (visited.add(c)) {
                                    names.addAll(c.attrs.keys)
                                    next.addAll(c.bases)
                                }
                            }
                            cur = next
                        }
                    }
                    is PyClass -> {
                        names.addAll(listOf("__bases__", "__dict__", "__name__"))
                        names.addAll(target.attrs.keys)
                    }
                    is PyModule -> names.addAll(target.members.keys)
                }
                names.sorted().toMutableList<Any?>()
            }
            add("issubclass") { args, _, line ->
                val sub = args.getOrNull(0) as? PyClass
                    ?: throw PyError(line, "TypeError: issubclass() arg 1 must be a class")
                val base = args.getOrNull(1) as? PyClass
                    ?: throw PyError(line, "TypeError: issubclass() arg 2 must be a class")
                isClassOrSubclass(sub, base)
            }
            add("callable") { args, _, _ ->
                val x = args.firstOrNull()
                x is PyFunction || x is PyLambda || x is PyBuiltinFunc || x is PyClass ||
                    x is BoundUserMethod || x is BoundBuiltinMethod ||
                    (x is PyInstance && x.pyClass.lookup("__call__").first)
            }
            add("staticmethod") { args, _, _ ->
                val f = args.firstOrNull() as? PyFunction
                f?.copy(isStaticMethod = true) ?: args.firstOrNull()
            }
            add("classmethod") { args, _, _ ->
                val f = args.firstOrNull() as? PyFunction
                f?.copy(isClassMethod = true) ?: args.firstOrNull()
            }
            add("property") { args, _, _ ->
                val f = args.firstOrNull() as? PyFunction
                f?.copy(isProperty = true) ?: args.firstOrNull()
            }
        }

        private fun isClassOrSubclass(sub: PyClass, target: PyClass): Boolean {
            if (sub === target) return true
            return sub.bases.any { isClassOrSubclass(it, target) }
        }

        fun execBlock(stmts: List<PyStmt>, env: Env) {
            for (stmt in stmts) execStmt(stmt, env)
        }

        private fun execStmt(stmt: PyStmt, env: Env) {
            tick(stmt.line)
            when (stmt) {
                is PyStmt.ExprStmt -> eval(stmt.expr, env)
                is PyStmt.PassStmt -> Unit
                is PyStmt.BreakStmt -> throw BreakSignal()
                is PyStmt.ContinueStmt -> throw ContinueSignal()
                is PyStmt.ReturnStmt -> throw ReturnSignal(stmt.value?.let { eval(it, env) })
                is PyStmt.GlobalStmt -> env.globalsDeclared.addAll(stmt.names)
                is PyStmt.AssertStmt -> {
                    if (!isTruthy(eval(stmt.cond, env))) {
                        val msg = stmt.msg?.let { formatValue(eval(it, env)) } ?: "Assertion failed"
                        throw PyError(stmt.line, "AssertionError: $msg")
                    }
                }
                is PyStmt.RaiseStmt -> {
                    val msg = stmt.expr?.let { formatValue(eval(it, env)) } ?: "Exception raised"
                    throw PyError(stmt.line, msg)
                }
                is PyStmt.DelStmt -> deleteTarget(stmt.target, env)
                is PyStmt.Assign -> {
                    val rhs = eval(stmt.value, env)
                    if (stmt.op == "=") {
                        for (target in stmt.targets) assignTarget(target, rhs, env)
                    } else {
                        val target = stmt.targets.first()
                        val cur = readTarget(target, env)
                        val binOp = stmt.op.dropLast(1)
                        val updated = applyBinary(cur, binOp, rhs, stmt.line)
                        assignTarget(target, updated, env)
                    }
                }
                is PyStmt.IfStmt -> {
                    for ((cond, body) in stmt.branches) {
                        if (isTruthy(eval(cond, env))) {
                            execBlock(body, env)
                            return
                        }
                    }
                    execBlock(stmt.elseBody, env)
                }
                is PyStmt.WhileStmt -> {
                    var broke = false
                    while (isTruthy(eval(stmt.cond, env))) {
                        tick(stmt.line)
                        try {
                            execBlock(stmt.body, env)
                        } catch (_: BreakSignal) {
                            broke = true
                            break
                        } catch (_: ContinueSignal) {
                            continue
                        }
                    }
                    if (!broke && stmt.elseBody.isNotEmpty()) execBlock(stmt.elseBody, env)
                }
                is PyStmt.ForStmt -> {
                    val items = toIterableList(eval(stmt.iterable, env), stmt.line)
                    var broke = false
                    for (item in items) {
                        tick(stmt.line)
                        assignTarget(stmt.target, item, env)
                        try {
                            execBlock(stmt.body, env)
                        } catch (_: BreakSignal) {
                            broke = true
                            break
                        } catch (_: ContinueSignal) {
                            continue
                        }
                    }
                    if (!broke && stmt.elseBody.isNotEmpty()) execBlock(stmt.elseBody, env)
                }
                is PyStmt.FuncDef -> {
                    var fnVal: Any? = PyFunction(stmt.name, stmt.params, stmt.body, env)
                    for (decExpr in stmt.decorators.reversed()) {
                        val dec = eval(decExpr, env)
                        fnVal = callValue(dec, listOf(fnVal), emptyMap(), stmt.line)
                    }
                    env.set(stmt.name, fnVal)
                }
                is PyStmt.ClassDef -> {
                    val baseClasses = stmt.bases.mapNotNull { b ->
                        eval(b, env) as? PyClass
                    }.ifEmpty { listOf(objectClass) }
                    val classEnv = Env(env)
                    execBlock(stmt.body, classEnv)
                    var clsVal: Any? = PyClass(stmt.name, baseClasses, classEnv.values)
                    for (decExpr in stmt.decorators.reversed()) {
                        val dec = eval(decExpr, env)
                        clsVal = callValue(dec, listOf(clsVal), emptyMap(), stmt.line)
                    }
                    env.set(stmt.name, clsVal)
                }
                is PyStmt.ImportStmt -> {
                    for ((modName, alias) in stmt.modules) {
                        val mod = loadModule(modName, stmt.line)
                        env.set(alias ?: modName.substringBefore('.'), mod)
                    }
                }
                is PyStmt.FromImportStmt -> {
                    val mod = loadModule(stmt.module, stmt.line)
                    for ((sym, alias) in stmt.names) {
                        if (sym == "*") {
                            for ((k, v) in mod.members) env.set(k, v)
                        } else if (mod.members.containsKey(sym)) {
                            env.set(alias ?: sym, mod.members[sym])
                        } else {
                            // Provide harmless stub for typing annotations like List, Dict, Optional
                            if (stmt.module == "typing") {
                                env.set(alias ?: sym, PyClass(sym, listOf(objectClass)))
                            } else {
                                throw PyError(stmt.line, "ImportError: cannot import name '$sym' from '${stmt.module}'")
                            }
                        }
                    }
                }
                is PyStmt.TryStmt -> {
                    var caught = false
                    try {
                        execBlock(stmt.tryBody, env)
                    } catch (e: PyError) {
                        caught = true
                        val clause = stmt.exceptClauses.firstOrNull()
                            ?: throw e
                        if (clause.varName != null) env.set(clause.varName, e.message ?: "Error")
                        execBlock(clause.body, env)
                    } finally {
                        if (stmt.finallyBody.isNotEmpty()) execBlock(stmt.finallyBody, env)
                    }
                    if (!caught && stmt.elseBody.isNotEmpty()) execBlock(stmt.elseBody, env)
                }
                is PyStmt.WithStmt -> {
                    val value = eval(stmt.expr, env)
                    if (stmt.varName != null) env.set(stmt.varName, value)
                    execBlock(stmt.body, env)
                }
            }
        }

        private fun assignTarget(target: PyTarget, value: Any?, env: Env) {
            when (target) {
                is PyTarget.Name -> env.set(target.name, value)
                is PyTarget.Attr -> {
                    val obj = eval(target.obj, env)
                    when (obj) {
                        is PyInstance -> {
                            if (target.name == "__dict__" && value is Map<*, *>) {
                                obj.fields.clear()
                                value.forEach { (k, v) -> obj.fields[k.toString()] = v }
                            } else {
                                obj.fields[target.name] = value
                            }
                        }
                        is PyClass -> obj.attrs[target.name] = value
                        else -> throw PyError(target.line, "AttributeError: cannot set attribute '${target.name}'")
                    }
                }
                is PyTarget.Index -> {
                    val container = eval(target.obj, env)
                    val idx = eval(target.index, env)
                    @Suppress("UNCHECKED_CAST")
                    when (container) {
                        is MutableList<*> -> {
                            val list = container as MutableList<Any?>
                            list[normalizeIndex(toLong(idx, target.line).toInt(), list.size, target.line)] = value
                        }
                        is MutableMap<*, *> -> (container as MutableMap<Any?, Any?>)[idx] = value
                        is PyDefaultDict -> container.map[idx] = value
                        else -> throw PyError(target.line, "TypeError: object does not support item assignment")
                    }
                }
                is PyTarget.TupleTarget -> {
                    val items = toIterableList(value, target.line)
                    if (items.size != target.elements.size) {
                        throw PyError(target.line, "ValueError: not enough/too many values to unpack (expected ${target.elements.size}, got ${items.size})")
                    }
                    for (i in target.elements.indices) {
                        assignTarget(target.elements[i], items[i], env)
                    }
                }
            }
        }

        private fun readTarget(target: PyTarget, env: Env): Any? {
            return when (target) {
                is PyTarget.Name -> env.get(target.name, target.line)
                is PyTarget.Attr -> evalAttr(eval(target.obj, env), target.name, target.line)
                is PyTarget.Index -> evalSubscript(eval(target.obj, env), eval(target.index, env), target.line)
                is PyTarget.TupleTarget -> throw PyError(target.line, "SyntaxError: cannot augment-assign tuple")
            }
        }

        private fun deleteTarget(target: PyTarget, env: Env) {
            when (target) {
                is PyTarget.Name -> env.values.remove(target.name)
                is PyTarget.Attr -> {
                    val obj = eval(target.obj, env)
                    if (obj is PyInstance) obj.fields.remove(target.name)
                }
                is PyTarget.Index -> {
                    val container = eval(target.obj, env)
                    val idx = eval(target.index, env)
                    @Suppress("UNCHECKED_CAST")
                    when (container) {
                        is MutableList<*> -> {
                            val list = container as MutableList<Any?>
                            list.removeAt(normalizeIndex(toLong(idx, target.line).toInt(), list.size, target.line))
                        }
                        is MutableMap<*, *> -> container.remove(idx)
                        is PyDefaultDict -> container.map.remove(idx)
                    }
                }
                is PyTarget.TupleTarget -> target.elements.forEach { deleteTarget(it, env) }
            }
        }

        private fun eval(expr: PyExpr, env: Env): Any? {
            tick(expr.line)
            return when (expr) {
                is PyExpr.Literal -> expr.value
                is PyExpr.FString -> evalFString(expr.raw, env, expr.line)
                is PyExpr.Var -> env.get(expr.name, expr.line)
                is PyExpr.ListLit -> expr.items.map { eval(it, env) }.toMutableList()
                is PyExpr.TupleLit -> PyTuple(expr.items.map { eval(it, env) })
                is PyExpr.SetLit -> PySet(LinkedHashSet(expr.items.map { eval(it, env) }))
                is PyExpr.DictLit -> linkedMapOf<Any?, Any?>().apply {
                    for ((k, v) in expr.entries) put(eval(k, env), eval(v, env))
                }
                is PyExpr.ListComp -> {
                    val out = mutableListOf<Any?>()
                    evalComp(expr.clauses, 0, Env(env)) { cEnv -> out.add(eval(expr.expr, cEnv)) }
                    out
                }
                is PyExpr.SetComp -> {
                    val out = linkedSetOf<Any?>()
                    evalComp(expr.clauses, 0, Env(env)) { cEnv -> out.add(eval(expr.expr, cEnv)) }
                    PySet(out)
                }
                is PyExpr.DictComp -> {
                    val out = linkedMapOf<Any?, Any?>()
                    evalComp(expr.clauses, 0, Env(env)) { cEnv -> out[eval(expr.keyExpr, cEnv)] = eval(expr.valExpr, cEnv) }
                    out
                }
                is PyExpr.Unary -> {
                    val r = eval(expr.right, env)
                    when (expr.op) {
                        "-" -> if (r is Double) -r else -toLong(r, expr.line)
                        "+" -> r
                        "~" -> toLong(r, expr.line).inv()
                        "not" -> !isTruthy(r)
                        else -> throw PyError(expr.line, "Unsupported unary operator '${expr.op}'")
                    }
                }
                is PyExpr.Binary -> {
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
                is PyExpr.CompareChain -> {
                    var left = eval(expr.first, env)
                    for ((op, rightExpr) in expr.ops) {
                        val right = eval(rightExpr, env)
                        if (!isTruthy(applyBinary(left, op, right, expr.line))) return false
                        left = right
                    }
                    true
                }
                is PyExpr.Ternary -> {
                    if (isTruthy(eval(expr.cond, env))) eval(expr.trueExpr, env) else eval(expr.falseExpr, env)
                }
                is PyExpr.Lambda -> PyLambda(expr.params, expr.body, env)
                is PyExpr.Attr -> evalAttr(eval(expr.obj, env), expr.name, expr.line)
                is PyExpr.Index -> evalIndex(expr, env)
                is PyExpr.Call -> {
                    val callee = eval(expr.callee, env)
                    val posArgs = mutableListOf<Any?>()
                    val kwArgs = linkedMapOf<String, Any?>()
                    for (arg in expr.args) {
                        when {
                            arg.isStar -> posArgs.addAll(toIterableList(eval(arg.value, env), expr.line))
                            arg.isDoubleStar -> {
                                val m = eval(arg.value, env) as? Map<*, *>
                                    ?: throw PyError(expr.line, "TypeError: ** argument must be a mapping")
                                for ((k, v) in m) kwArgs[k.toString()] = v
                            }
                            arg.name != null -> kwArgs[arg.name] = eval(arg.value, env)
                            else -> posArgs.add(eval(arg.value, env))
                        }
                    }
                    callValue(callee, posArgs, kwArgs, expr.line)
                }
            }
        }

        private fun evalComp(clauses: List<PyCompClause>, idx: Int, env: Env, emit: (Env) -> Unit) {
            if (idx >= clauses.size) {
                emit(env)
                return
            }
            val clause = clauses[idx]
            val items = toIterableList(eval(clause.iterable, env), clause.iterable.line)
            for (item in items) {
                tick(clause.iterable.line)
                assignTarget(clause.target, item, env)
                if (clause.filters.all { isTruthy(eval(it, env)) }) {
                    evalComp(clauses, idx + 1, env, emit)
                }
            }
        }

        private fun evalAttr(obj: Any?, name: String, line: Int): Any? {
            return when (obj) {
                is PyModule -> {
                    if (name == "__name__") return obj.name
                    if (name == "__dict__") return obj.members.toMutableMap()
                    obj.members[name] ?: throw PyError(line, "AttributeError: module '${obj.name}' has no attribute '$name'")
                }
                is PyInstance -> {
                    if (name == "__dict__") return obj.fields
                    if (name == "__class__") return obj.pyClass
                    if (obj.fields.containsKey(name)) return obj.fields[name]
                    val (found, member) = obj.pyClass.lookup(name)
                    if (!found) throw PyError(line, "AttributeError: '${obj.pyClass.name}' object has no attribute '$name'")
                    when (member) {
                        is PyFunction -> when {
                            member.isProperty -> callValue(BoundUserMethod(obj, member), emptyList(), emptyMap(), line)
                            member.isStaticMethod -> member
                            member.isClassMethod -> BoundUserMethod(obj.pyClass, member)
                            else -> BoundUserMethod(obj, member)
                        }
                        else -> member
                    }
                }
                is PyClass -> {
                    if (name == "__name__") return obj.name
                    if (name == "__dict__") return obj.attrs
                    if (name == "__bases__") return PyTuple(obj.bases)
                    val (found, member) = obj.lookup(name)
                    if (!found) throw PyError(line, "AttributeError: class '${obj.name}' has no attribute '$name'")
                    if (member is PyFunction && member.isClassMethod) BoundUserMethod(obj, member) else member
                }
                is PyFunction -> {
                    if (name == "__name__") return obj.name
                    throw PyError(line, "AttributeError: 'function' object has no attribute '$name'")
                }
                is BoundUserMethod -> {
                    if (name == "__name__") return obj.func.name
                    if (name == "__self__") return obj.receiver
                    throw PyError(line, "AttributeError: 'method' object has no attribute '$name'")
                }
                else -> BoundBuiltinMethod(obj, name)
            }
        }

        private fun evalIndex(expr: PyExpr.Index, env: Env): Any? {
            val obj = eval(expr.obj, env)
            if (obj is PyClass) return obj // Support type subscripting like List[int], Dict[str, int]
            if (expr.isSlice) {
                val size = when (obj) {
                    is List<*> -> obj.size
                    is PyTuple -> obj.items.size
                    is String -> obj.length
                    else -> throw PyError(expr.line, "TypeError: object is not sliceable")
                }
                val step = expr.step?.let { toLong(eval(it, env), expr.line).toInt() } ?: 1
                if (step == 0) throw PyError(expr.line, "ValueError: slice step cannot be zero")
                val defaultStart = if (step > 0) 0 else size - 1
                val defaultEnd = if (step > 0) size else -1
                val startRaw = expr.start?.let {
                    val v = toLong(eval(it, env), expr.line).toInt()
                    if (v < 0) size + v else v
                } ?: defaultStart
                val endRaw = expr.end?.let {
                    val v = toLong(eval(it, env), expr.line).toInt()
                    if (v < 0) size + v else v
                } ?: defaultEnd

                val indices = mutableListOf<Int>()
                var i = if (step > 0) startRaw.coerceIn(0, size) else startRaw.coerceIn(-1, size - 1)
                val bound = if (step > 0) endRaw.coerceIn(0, size) else endRaw.coerceIn(-1, size - 1)
                while ((step > 0 && i < bound) || (step < 0 && i > bound)) {
                    indices.add(i)
                    i += step
                }
                return when (obj) {
                    is List<*> -> indices.map { obj[it] }.toMutableList()
                    is PyTuple -> PyTuple(indices.map { obj.items[it] })
                    is String -> buildString { for (idx in indices) append(obj[idx]) }
                    else -> null
                }
            }
            val key = eval(expr.start!!, env)
            return evalSubscript(obj, key, expr.line)
        }

        private fun evalSubscript(obj: Any?, key: Any?, line: Int): Any? {
            return when (obj) {
                is List<*> -> obj[normalizeIndex(toLong(key, line).toInt(), obj.size, line)]
                is PyTuple -> obj.items[normalizeIndex(toLong(key, line).toInt(), obj.items.size, line)]
                is String -> obj[normalizeIndex(toLong(key, line).toInt(), obj.length, line)].toString()
                is Map<*, *> -> {
                    if (!obj.containsKey(key)) throw PyError(line, "KeyError: ${formatRepr(key)}")
                    obj[key]
                }
                is PyDefaultDict -> {
                    if (obj.map.containsKey(key)) obj.map[key]
                    else {
                        val defVal = if (obj.factory != null) callValue(obj.factory, emptyList(), emptyMap(), line) else null
                        obj.map[key] = defVal
                        defVal
                    }
                }
                is PyDeque -> {
                    val idx = normalizeIndex(toLong(key, line).toInt(), obj.list.size, line)
                    obj.list[idx]
                }
                is PyInstance -> {
                    val (found, dunder) = obj.pyClass.lookup("__getitem__")
                    if (found && dunder is PyFunction) callValue(BoundUserMethod(obj, dunder), listOf(key), emptyMap(), line)
                    else throw PyError(line, "TypeError: '${obj.pyClass.name}' object is not subscriptable")
                }
                else -> throw PyError(line, "TypeError: object is not subscriptable")
            }
        }

        private fun callValue(callee: Any?, posArgs: List<Any?>, kwArgs: Map<String, Any?>, line: Int): Any? {
            return when (callee) {
                is PyBuiltinFunc -> callee.fn(posArgs, kwArgs, line)
                is PyClass -> {
                    val instance = PyInstance(callee)
                    val (found, initFn) = callee.lookup("__init__")
                    if (found && initFn is PyFunction) {
                        callUserFunction(initFn, listOf(instance) + posArgs, kwArgs, line)
                    }
                    instance
                }
                is BoundUserMethod -> callUserFunction(callee.func, listOf(callee.receiver) + posArgs, kwArgs, line)
                is PyFunction -> callUserFunction(callee, posArgs, kwArgs, line)
                is PyLambda -> {
                    val fnEnv = bindParams(callee.params, callee.closure, posArgs, kwArgs, "<lambda>", line)
                    eval(callee.body, fnEnv)
                }
                is BoundBuiltinMethod -> callBuiltinMethod(callee.receiver, callee.name, posArgs, kwArgs, line)
                is PyInstance -> {
                    val (found, callFn) = callee.pyClass.lookup("__call__")
                    if (found && callFn is PyFunction) callUserFunction(callFn, listOf(callee) + posArgs, kwArgs, line)
                    else throw PyError(line, "TypeError: '${callee.pyClass.name}' object is not callable")
                }
                else -> throw PyError(line, "TypeError: object is not callable")
            }
        }

        private fun callUserFunction(fn: PyFunction, posArgs: List<Any?>, kwArgs: Map<String, Any?>, line: Int): Any? {
            val fnEnv = bindParams(fn.params, fn.closure, posArgs, kwArgs, fn.name, line)
            return try {
                execBlock(fn.body, fnEnv)
                null
            } catch (r: ReturnSignal) {
                r.value
            }
        }

        private fun bindParams(
            params: List<PyParam>,
            closure: Env,
            posArgs: List<Any?>,
            kwArgs: Map<String, Any?>,
            fnName: String,
            line: Int
        ): Env {
            val fnEnv = Env(closure)
            val remainingKw = LinkedHashMap(kwArgs)
            var posIdx = 0
            for (p in params) {
                when {
                    p.isVarArg -> {
                        val rest = if (posIdx < posArgs.size) posArgs.subList(posIdx, posArgs.size) else emptyList()
                        posIdx = posArgs.size
                        fnEnv.set(p.name, PyTuple(rest))
                    }
                    p.isKwArg -> {
                        val kwMap = linkedMapOf<Any?, Any?>()
                        for ((k, v) in remainingKw) kwMap[k] = v
                        remainingKw.clear()
                        fnEnv.set(p.name, kwMap)
                    }
                    else -> {
                        val value = when {
                            posIdx < posArgs.size -> posArgs[posIdx++]
                            remainingKw.containsKey(p.name) -> remainingKw.remove(p.name)
                            p.defaultExpr != null -> eval(p.defaultExpr, closure)
                            else -> throw PyError(line, "TypeError: $fnName() missing required argument '${p.name}'")
                        }
                        fnEnv.set(p.name, value)
                    }
                }
            }
            return fnEnv
        }

        @Suppress("UNCHECKED_CAST")
        private fun callBuiltinMethod(receiver: Any?, name: String, args: List<Any?>, kwargs: Map<String, Any?>, line: Int): Any? {
            return when (receiver) {
                is MutableList<*> -> {
                    val list = receiver as MutableList<Any?>
                    when (name) {
                        "append" -> { list.add(args.firstOrNull()); null }
                        "extend" -> { list.addAll(toIterableList(args.firstOrNull(), line)); null }
                        "insert" -> {
                            val idx = toLong(args[0], line).toInt().coerceIn(0, list.size)
                            list.add(idx, args[1]); null
                        }
                        "pop" -> {
                            if (list.isEmpty()) throw PyError(line, "IndexError: pop from empty list")
                            val idx = args.firstOrNull()?.let { normalizeIndex(toLong(it, line).toInt(), list.size, line) } ?: list.lastIndex
                            list.removeAt(idx)
                        }
                        "remove" -> {
                            val idx = list.indexOfFirst { valuesEqual(it, args.firstOrNull()) }
                            if (idx < 0) throw PyError(line, "ValueError: list.remove(x): x not in list")
                            list.removeAt(idx); null
                        }
                        "index" -> {
                            val idx = list.indexOfFirst { valuesEqual(it, args.firstOrNull()) }
                            if (idx < 0) throw PyError(line, "ValueError: x is not in list")
                            idx.toLong()
                        }
                        "clear" -> { list.clear(); null }
                        "copy" -> list.toMutableList()
                        "reverse" -> { list.reverse(); null }
                        "sort" -> {
                            val keyFn = kwargs["key"]
                            val rev = isTruthy(kwargs["reverse"])
                            list.sortWith { a, b ->
                                val ka = if (keyFn != null) callValue(keyFn, listOf(a), emptyMap(), line) else a
                                val kb = if (keyFn != null) callValue(keyFn, listOf(b), emptyMap(), line) else b
                                val cmp = compareValuesPy(ka, kb, line)
                                if (rev) -cmp else cmp
                            }
                            null
                        }
                        "count" -> list.count { valuesEqual(it, args.firstOrNull()) }.toLong()
                        else -> throw PyError(line, "AttributeError: 'list' object has no attribute '$name'")
                    }
                }
                is PySet -> when (name) {
                    "add" -> { receiver.items.add(args.firstOrNull()); null }
                    "remove" -> {
                        if (!receiver.items.remove(args.firstOrNull())) throw PyError(line, "KeyError: element not in set")
                        null
                    }
                    "discard" -> { receiver.items.remove(args.firstOrNull()); null }
                    "pop" -> {
                        val first = receiver.items.firstOrNull() ?: throw PyError(line, "KeyError: pop from empty set")
                        receiver.items.remove(first); first
                    }
                    "clear" -> { receiver.items.clear(); null }
                    "copy" -> PySet(LinkedHashSet(receiver.items))
                    "union" -> PySet(LinkedHashSet(receiver.items + toIterableList(args.firstOrNull(), line)))
                    "intersection" -> PySet(LinkedHashSet(receiver.items.intersect(toIterableList(args.firstOrNull(), line).toSet())))
                    "difference" -> PySet(LinkedHashSet(receiver.items.subtract(toIterableList(args.firstOrNull(), line).toSet())))
                    "update" -> { receiver.items.addAll(toIterableList(args.firstOrNull(), line)); null }
                    else -> throw PyError(line, "AttributeError: 'set' object has no attribute '$name'")
                }
                is MutableMap<*, *> -> callDictMethod(receiver as MutableMap<Any?, Any?>, name, args, line)
                is PyDefaultDict -> callDictMethod(receiver.map, name, args, line)
                is PyDeque -> when (name) {
                    "append" -> { receiver.list.addLast(args.firstOrNull()); null }
                    "appendleft" -> { receiver.list.addFirst(args.firstOrNull()); null }
                    "pop" -> receiver.list.removeLastOrNull() ?: throw PyError(line, "IndexError: pop from empty deque")
                    "popleft" -> receiver.list.removeFirstOrNull() ?: throw PyError(line, "IndexError: pop from empty deque")
                    "clear" -> { receiver.list.clear(); null }
                    else -> throw PyError(line, "AttributeError: 'deque' object has no attribute '$name'")
                }
                is String -> when (name) {
                    "upper" -> receiver.uppercase()
                    "lower" -> receiver.lowercase()
                    "title" -> receiver.split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
                    "capitalize" -> receiver.replaceFirstChar { it.uppercase() }
                    "strip" -> args.firstOrNull()?.toString()?.let { chars -> receiver.trim { it in chars } } ?: receiver.trim()
                    "lstrip" -> args.firstOrNull()?.toString()?.let { chars -> receiver.trimStart { it in chars } } ?: receiver.trimStart()
                    "rstrip" -> args.firstOrNull()?.toString()?.let { chars -> receiver.trimEnd { it in chars } } ?: receiver.trimEnd()
                    "split" -> {
                        val sep = args.firstOrNull()?.toString()
                        if (sep == null) {
                            val trimmed = receiver.trim()
                            if (trimmed.isEmpty()) mutableListOf() else trimmed.split(Regex("\\s+")).toMutableList()
                        } else receiver.split(sep).toMutableList()
                    }
                    "splitlines" -> receiver.lines().toMutableList()
                    "join" -> toIterableList(args.firstOrNull(), line).joinToString(receiver) { formatValue(it) }
                    "replace" -> receiver.replace(args[0].toString(), args[1].toString())
                    "startswith" -> receiver.startsWith(args[0].toString())
                    "endswith" -> receiver.endsWith(args[0].toString())
                    "find" -> receiver.indexOf(args[0].toString(), args.getOrNull(1)?.let { toLong(it, line).toInt() } ?: 0).toLong()
                    "rfind" -> receiver.lastIndexOf(args[0].toString()).toLong()
                    "index" -> {
                        val idx = receiver.indexOf(args[0].toString())
                        if (idx < 0) throw PyError(line, "ValueError: substring not found")
                        idx.toLong()
                    }
                    "count" -> {
                        val sub = args[0].toString()
                        if (sub.isEmpty()) (receiver.length + 1).toLong()
                        else {
                            var c = 0L; var p = 0
                            while (true) {
                                val i = receiver.indexOf(sub, p)
                                if (i < 0) break
                                c++; p = i + sub.length
                            }
                            c
                        }
                    }
                    "isdigit" -> receiver.isNotEmpty() && receiver.all { it.isDigit() }
                    "isalpha" -> receiver.isNotEmpty() && receiver.all { it.isLetter() }
                    "isalnum" -> receiver.isNotEmpty() && receiver.all { it.isLetterOrDigit() }
                    "isspace" -> receiver.isNotEmpty() && receiver.all { it.isWhitespace() }
                    "islower" -> receiver.any { it.isLetter() } && receiver.all { !it.isLetter() || it.isLowerCase() }
                    "isupper" -> receiver.any { it.isLetter() } && receiver.all { !it.isLetter() || it.isUpperCase() }
                    "zfill" -> receiver.padStart(toLong(args[0], line).toInt(), '0')
                    else -> throw PyError(line, "AttributeError: 'str' object has no attribute '$name'")
                }
                else -> throw PyError(line, "AttributeError: object has no attribute '$name'")
            }
        }

        private fun callDictMethod(map: MutableMap<Any?, Any?>, name: String, args: List<Any?>, line: Int): Any? {
            return when (name) {
                "keys" -> map.keys.toMutableList()
                "values" -> map.values.toMutableList()
                "items" -> map.entries.map { PyTuple(listOf(it.key, it.value)) }.toMutableList()
                "get" -> if (map.containsKey(args[0])) map[args[0]] else args.getOrNull(1)
                "pop" -> if (map.containsKey(args[0])) map.remove(args[0]) else if (args.size >= 2) args[1] else throw PyError(line, "KeyError: ${args[0]}")
                "setdefault" -> {
                    val k = args[0]
                    if (!map.containsKey(k)) map[k] = args.getOrNull(1)
                    map[k]
                }
                "update" -> {
                    val other = args.firstOrNull() as? Map<*, *> ?: throw PyError(line, "TypeError: update expects dict")
                    for ((k, v) in other) map[k] = v
                    null
                }
                "clear" -> { map.clear(); null }
                "copy" -> LinkedHashMap(map)
                else -> throw PyError(line, "AttributeError: 'dict' object has no attribute '$name'")
            }
        }

        private fun loadModule(modName: String, line: Int): PyModule {
            return when (modName) {
                "math" -> PyModule("math", mapOf(
                    "pi" to Math.PI,
                    "e" to Math.E,
                    "inf" to Double.POSITIVE_INFINITY,
                    "nan" to Double.NaN,
                    "sqrt" to PyBuiltinFunc("sqrt") { a, _, l -> sqrt(toDouble(a[0], l)) },
                    "sin" to PyBuiltinFunc("sin") { a, _, l -> sin(toDouble(a[0], l)) },
                    "cos" to PyBuiltinFunc("cos") { a, _, l -> cos(toDouble(a[0], l)) },
                    "tan" to PyBuiltinFunc("tan") { a, _, l -> tan(toDouble(a[0], l)) },
                    "floor" to PyBuiltinFunc("floor") { a, _, l -> floor(toDouble(a[0], l)).toLong() },
                    "ceil" to PyBuiltinFunc("ceil") { a, _, l -> ceil(toDouble(a[0], l)).toLong() },
                    "pow" to PyBuiltinFunc("pow") { a, _, l -> toDouble(a[0], l).pow(toDouble(a[1], l)) },
                    "fabs" to PyBuiltinFunc("fabs") { a, _, l -> abs(toDouble(a[0], l)) },
                    "log" to PyBuiltinFunc("log") { a, _, l -> ln(toDouble(a[0], l)) },
                    "log10" to PyBuiltinFunc("log10") { a, _, l -> log10(toDouble(a[0], l)) },
                    "gcd" to PyBuiltinFunc("gcd") { a, _, l ->
                        var x = abs(toLong(a[0], l)); var y = abs(toLong(a[1], l))
                        while (y != 0L) { val t = x % y; x = y; y = t }
                        x
                    },
                    "factorial" to PyBuiltinFunc("factorial") { a, _, l ->
                        val n = toLong(a[0], l); var r = 1L; for (k in 2..n) r *= k; r
                    }
                ))
                "random" -> PyModule("random", mapOf(
                    "randint" to PyBuiltinFunc("randint") { a, _, l -> Random.nextLong(toLong(a[0], l), toLong(a[1], l) + 1) },
                    "random" to PyBuiltinFunc("random") { _, _, _ -> Random.nextDouble() },
                    "choice" to PyBuiltinFunc("choice") { a, _, l ->
                        val list = toIterableList(a[0], l)
                        list[Random.nextInt(list.size)]
                    },
                    "shuffle" to PyBuiltinFunc("shuffle") { a, _, l ->
                        @Suppress("UNCHECKED_CAST")
                        val list = a[0] as? MutableList<Any?> ?: throw PyError(l, "TypeError: shuffle expects list")
                        list.shuffle(); null
                    }
                ))
                "collections" -> PyModule("collections", mapOf(
                    "defaultdict" to PyBuiltinFunc("defaultdict") { a, _, _ -> PyDefaultDict(a.firstOrNull()) },
                    "Counter" to PyBuiltinFunc("Counter") { a, _, l ->
                        val m = linkedMapOf<Any?, Any?>()
                        if (a.isNotEmpty()) {
                            for (item in toIterableList(a[0], l)) {
                                m[item] = ((m[item] as? Long) ?: 0L) + 1L
                            }
                        }
                        m
                    },
                    "deque" to PyBuiltinFunc("deque") { a, _, l ->
                        val d = PyDeque()
                        if (a.isNotEmpty()) d.list.addAll(toIterableList(a[0], l))
                        d
                    }
                ))
                "heapq" -> PyModule("heapq", mapOf(
                    "heappush" to PyBuiltinFunc("heappush") { a, _, l ->
                        @Suppress("UNCHECKED_CAST")
                        val h = a[0] as MutableList<Any?>
                        h.add(a[1])
                        h.sortWith { x, y -> compareValuesPy(x, y, l) }
                        null
                    },
                    "heappop" to PyBuiltinFunc("heappop") { a, _, l ->
                        @Suppress("UNCHECKED_CAST")
                        val h = a[0] as MutableList<Any?>
                        if (h.isEmpty()) throw PyError(l, "IndexError: index out of range")
                        h.sortWith { x, y -> compareValuesPy(x, y, l) }
                        h.removeAt(0)
                    },
                    "heapify" to PyBuiltinFunc("heapify") { a, _, l ->
                        @Suppress("UNCHECKED_CAST")
                        val h = a[0] as MutableList<Any?>
                        h.sortWith { x, y -> compareValuesPy(x, y, l) }
                        null
                    }
                ))
                "functools" -> PyModule("functools", mapOf(
                    "reduce" to PyBuiltinFunc("reduce") { a, _, l ->
                        val fn = a[0]
                        val items = toIterableList(a[1], l)
                        var acc = if (a.size >= 3) a[2] else items.first()
                        val startIdx = if (a.size >= 3) 0 else 1
                        for (i in startIdx until items.size) acc = callValue(fn, listOf(acc, items[i]), emptyMap(), l)
                        acc
                    }
                ))
                "typing" -> PyModule("typing", listOf("List", "Dict", "Set", "Tuple", "Optional", "Any", "Union", "Callable", "Sequence", "Iterable")
                    .associateWith { PyClass(it, listOf(objectClass)) })
                "string" -> PyModule("string", mapOf(
                    "ascii_lowercase" to "abcdefghijklmnopqrstuvwxyz",
                    "ascii_uppercase" to "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
                    "ascii_letters" to "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ",
                    "digits" to "0123456789"
                ))
                "sys" -> PyModule("sys", mapOf(
                    "maxsize" to Long.MAX_VALUE,
                    "version" to "3.12 (CodeMob)"
                ))
                else -> throw PyError(line, "ModuleNotFoundError: No module named '$modName'")
            }
        }

        private fun evalFString(raw: String, env: Env, line: Int): String {
            val sb = StringBuilder()
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '{') {
                    if (i + 1 < raw.length && raw[i + 1] == '{') { sb.append('{'); i += 2; continue }
                    var depth = 1
                    var j = i + 1
                    while (j < raw.length && depth > 0) {
                        if (raw[j] == '{') depth++
                        else if (raw[j] == '}') depth--
                        j++
                    }
                    if (depth != 0) throw PyError(line, "SyntaxError: f-string expecting '}'")
                    val innerRaw = raw.substring(i + 1, j - 1)
                    val exprPart = innerRaw.substringBefore(':').trim()
                    val innerToks = PythonLexer.tokenize(exprPart)
                    val innerStmts = PythonParser(innerToks).parseProgram()
                    val expr = (innerStmts.firstOrNull() as? PyStmt.ExprStmt)?.expr
                        ?: throw PyError(line, "SyntaxError: invalid f-string expression")
                    sb.append(formatValue(eval(expr, env)))
                    i = j
                } else if (raw[i] == '}' && i + 1 < raw.length && raw[i + 1] == '}') {
                    sb.append('}'); i += 2
                } else {
                    sb.append(raw[i]); i++
                }
            }
            return sb.toString()
        }

        private fun pyLen(obj: Any?, line: Int): Long = when (obj) {
            is List<*> -> obj.size.toLong()
            is PyTuple -> obj.items.size.toLong()
            is PySet -> obj.items.size.toLong()
            is String -> obj.length.toLong()
            is Map<*, *> -> obj.size.toLong()
            is PyDefaultDict -> obj.map.size.toLong()
            is PyDeque -> obj.list.size.toLong()
            is PyInstance -> {
                val (found, dunder) = obj.pyClass.lookup("__len__")
                if (found && dunder is PyFunction) toLong(callValue(BoundUserMethod(obj, dunder), emptyList(), emptyMap(), line), line)
                else throw PyError(line, "TypeError: object of type '${obj.pyClass.name}' has no len()")
            }
            else -> throw PyError(line, "TypeError: object has no len()")
        }

        private fun toIterableList(value: Any?, line: Int): List<Any?> = when (value) {
            is List<*> -> value.toList()
            is PyTuple -> value.items
            is PySet -> value.items.toList()
            is String -> value.map { it.toString() }
            is Map<*, *> -> value.keys.toList()
            is PyDefaultDict -> value.map.keys.toList()
            is PyDeque -> value.list.toList()
            else -> throw PyError(line, "TypeError: object is not iterable")
        }

        private fun normalizeIndex(i: Int, size: Int, line: Int): Int {
            val actual = if (i < 0) size + i else i
            if (actual !in 0 until size) throw PyError(line, "IndexError: index out of range")
            return actual
        }

        private fun applyBinary(left: Any?, op: String, right: Any?, line: Int): Any? {
            if (op == "==") return valuesEqual(left, right)
            if (op == "!=") return !valuesEqual(left, right)
            if (op == "is") return left === right || (left == null && right == null) || (left is Boolean && left == right)
            if (op == "is not") return !(left === right || (left == null && right == null) || (left is Boolean && left == right))
            if (op == "in" || op == "not in") {
                val found = when (right) {
                    is List<*> -> right.any { valuesEqual(it, left) }
                    is PyTuple -> right.items.any { valuesEqual(it, left) }
                    is PySet -> right.items.any { valuesEqual(it, left) }
                    is Map<*, *> -> right.containsKey(left)
                    is PyDefaultDict -> right.map.containsKey(left)
                    is PyDeque -> right.list.any { valuesEqual(it, left) }
                    is String -> right.contains(left?.toString() ?: "")
                    else -> throw PyError(line, "TypeError: argument of type is not iterable")
                }
                return if (op == "in") found else !found
            }
            if (op in setOf("<", "<=", ">", ">=")) {
                val cmp = compareValuesPy(left, right, line)
                return when (op) {
                    "<" -> cmp < 0
                    "<=" -> cmp <= 0
                    ">" -> cmp > 0
                    else -> cmp >= 0
                }
            }
            if (op == "+") {
                if (left is String && right is String) return left + right
                if (left is List<*> && right is List<*>) return (left + right).toMutableList()
                if (left is PyTuple && right is PyTuple) return PyTuple(left.items + right.items)
            }
            if (op == "*") {
                if (left is String && right is Long) return left.repeat(right.toInt().coerceAtLeast(0))
                if (right is String && left is Long) return right.repeat(left.toInt().coerceAtLeast(0))
                if (left is List<*> && right is Long) {
                    val out = mutableListOf<Any?>(); repeat(right.toInt().coerceAtLeast(0)) { out.addAll(left) }; return out
                }
                if (right is List<*> && left is Long) {
                    val out = mutableListOf<Any?>(); repeat(left.toInt().coerceAtLeast(0)) { out.addAll(right) }; return out
                }
            }
            if (op in setOf("&", "|", "^", "<<", ">>")) {
                if (left is PySet && right is PySet) {
                    return when (op) {
                        "&" -> PySet(LinkedHashSet(left.items.intersect(right.items)))
                        "|" -> PySet(LinkedHashSet(left.items + right.items))
                        "^" -> PySet(LinkedHashSet((left.items - right.items) + (right.items - left.items)))
                        else -> throw PyError(line, "TypeError: unsupported set operator '$op'")
                    }
                }
                val a = toLong(left, line)
                val b = toLong(right, line)
                return when (op) {
                    "&" -> a and b
                    "|" -> a or b
                    "^" -> a xor b
                    "<<" -> a shl b.toInt()
                    else -> a shr b.toInt()
                }
            }
            if (op == "-" && left is PySet && right is PySet) {
                return PySet(LinkedHashSet(left.items.subtract(right.items)))
            }

            val isFloat = left is Double || right is Double
            if (op == "/") {
                val d = toDouble(right, line)
                if (d == 0.0) throw PyError(line, "ZeroDivisionError: division by zero")
                return toDouble(left, line) / d
            }
            if (isFloat) {
                val a = toDouble(left, line)
                val b = toDouble(right, line)
                return when (op) {
                    "+" -> a + b
                    "-" -> a - b
                    "*" -> a * b
                    "//" -> { if (b == 0.0) throw PyError(line, "ZeroDivisionError: division by zero"); floor(a / b) }
                    "%" -> { if (b == 0.0) throw PyError(line, "ZeroDivisionError: modulo by zero"); a % b }
                    "**" -> a.pow(b)
                    else -> throw PyError(line, "TypeError: unsupported operator '$op'")
                }
            } else {
                val a = toLong(left, line)
                val b = toLong(right, line)
                return when (op) {
                    "+" -> a + b
                    "-" -> a - b
                    "*" -> a * b
                    "//" -> { if (b == 0L) throw PyError(line, "ZeroDivisionError: integer division by zero"); Math.floorDiv(a, b) }
                    "%" -> { if (b == 0L) throw PyError(line, "ZeroDivisionError: integer modulo by zero"); Math.floorMod(a, b) }
                    "**" -> if (b >= 0) a.toDouble().pow(b.toDouble()).toLong() else a.toDouble().pow(b.toDouble())
                    else -> throw PyError(line, "TypeError: unsupported operator '$op'")
                }
            }
        }

        private fun compareValuesPy(a: Any?, b: Any?, line: Int): Int {
            if (a is String && b is String) return a.compareTo(b)
            if (a is PyTuple && b is PyTuple) {
                val minLen = minOf(a.items.size, b.items.size)
                for (i in 0 until minLen) {
                    val c = compareValuesPy(a.items[i], b.items[i], line)
                    if (c != 0) return c
                }
                return a.items.size.compareTo(b.items.size)
            }
            if (a is List<*> && b is List<*>) {
                val minLen = minOf(a.size, b.size)
                for (i in 0 until minLen) {
                    val c = compareValuesPy(a[i], b[i], line)
                    if (c != 0) return c
                }
                return a.size.compareTo(b.size)
            }
            return toDouble(a, line).compareTo(toDouble(b, line))
        }

        private fun valuesEqual(a: Any?, b: Any?): Boolean {
            if (a == null && b == null) return true
            if (a == null || b == null) return false
            if ((a is Long || a is Double) && (b is Long || b is Double)) {
                return (if (a is Long) a.toDouble() else a as Double) == (if (b is Long) b.toDouble() else b as Double)
            }
            if (a is List<*> && b is List<*>) {
                return a.size == b.size && a.indices.all { valuesEqual(a[it], b[it]) }
            }
            if (a is PyTuple && b is PyTuple) {
                return a.items.size == b.items.size && a.items.indices.all { valuesEqual(a.items[it], b.items[it]) }
            }
            if (a is PySet && b is PySet) return a.items == b.items
            return a == b
        }

        private fun isTruthy(v: Any?): Boolean = when (v) {
            null -> false
            is Boolean -> v
            is Long -> v != 0L
            is Double -> v != 0.0
            is String -> v.isNotEmpty()
            is List<*> -> v.isNotEmpty()
            is PyTuple -> v.items.isNotEmpty()
            is PySet -> v.items.isNotEmpty()
            is Map<*, *> -> v.isNotEmpty()
            is PyDefaultDict -> v.map.isNotEmpty()
            is PyDeque -> v.list.isNotEmpty()
            else -> true
        }

        private fun toLong(v: Any?, line: Int): Long = when (v) {
            is Long -> v
            is Double -> v.toLong()
            is Boolean -> if (v) 1L else 0L
            else -> throw PyError(line, "TypeError: expected int, got '${v?.javaClass?.simpleName ?: "None"}'")
        }

        private fun toDouble(v: Any?, line: Int): Double = when (v) {
            is Double -> v
            is Long -> v.toDouble()
            is Boolean -> if (v) 1.0 else 0.0
            is String -> v.trim().toDoubleOrNull() ?: throw PyError(line, "ValueError: could not convert string to float: '$v'")
            else -> throw PyError(line, "TypeError: expected number, got '${v?.javaClass?.simpleName ?: "None"}'")
        }

        private fun formatValue(v: Any?): String = when (v) {
            null -> "None"
            is Boolean -> if (v) "True" else "False"
            is Long -> v.toString()
            is Double -> if (v == floor(v) && !v.isInfinite()) "${v.toLong()}.0" else v.toString()
            is String -> v
            is List<*> -> v.joinToString(", ", "[", "]") { formatRepr(it) }
            is PyTuple -> if (v.items.size == 1) "(${formatRepr(v.items[0])},)" else v.items.joinToString(", ", "(", ")") { formatRepr(it) }
            is PySet -> if (v.items.isEmpty()) "set()" else v.items.joinToString(", ", "{", "}") { formatRepr(it) }
            is Map<*, *> -> v.entries.joinToString(", ", "{", "}") { (k, vl) -> "${formatRepr(k)}: ${formatRepr(vl)}" }
            is PyDefaultDict -> v.map.entries.joinToString(", ", "{", "}") { (k, vl) -> "${formatRepr(k)}: ${formatRepr(vl)}" }
            is PyDeque -> "deque([${v.list.joinToString(", ") { formatRepr(it) }}])"
            is PyInstance -> {
                val (found, strFn) = v.pyClass.lookup("__str__")
                if (found && strFn is PyFunction) formatValue(callUserFunction(strFn, listOf(v), emptyMap(), 1))
                else "<${v.pyClass.name} object>"
            }
            is PyClass -> "<class '${v.name}'>"
            else -> v.toString()
        }

        private fun formatRepr(v: Any?): String = when (v) {
            is String -> "'$v'"
            else -> formatValue(v)
        }
    }
}
