package com.example.engine

import com.example.data.db.ExtensionPackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface ExecutionIO {
    fun onStdout(line: String)
    fun onStderr(line: String)
    fun readLine(prompt: String? = null): String
}

class BufferedExecutionIO(
    private val presetInputs: List<String> = emptyList(),
    private val stdoutSink: ((String) -> Unit)? = null,
    private val stderrSink: ((String) -> Unit)? = null,
    private val interactiveReader: ((String?) -> String)? = null
) : ExecutionIO {
    val stdout = mutableListOf<String>()
    val stderr = mutableListOf<String>()
    private var idx = 0

    override fun onStdout(line: String) {
        stdout.add(line)
        stdoutSink?.invoke(line)
    }

    override fun onStderr(line: String) {
        stderr.add(line)
        stderrSink?.invoke(line)
    }

    override fun readLine(prompt: String?): String {
        if (interactiveReader != null) {
            return interactiveReader.invoke(prompt)
        }
        if (!prompt.isNullOrEmpty()) onStdout(prompt)
        return if (idx < presetInputs.size) presetInputs[idx++] else ""
    }
}

data class ExecutionResult(
    val exitCode: Int,
    val stdout: List<String>,
    val stderr: List<String>,
    val durationMs: Long,
    val engineName: String
)

class CodeExecutionEngine {

    suspend fun execute(
        filePath: String,
        code: String,
        io: BufferedExecutionIO,
        installedExtensions: List<ExtensionPackEntity>,
        allExtensions: List<ExtensionPackEntity>
    ): ExecutionResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val ext = filePath.substringAfterLast('.', "").lowercase()
        val profile = LanguageRegistry.resolveLanguage(filePath, installedExtensions)

        if (profile.runtimeEngineId == "syntax_only" && ext.isNotEmpty()) {
            val available = allExtensions.firstOrNull { pack ->
                !pack.isInstalled && pack.fileExtensionsCsv.split(',').map { it.trim().lowercase() }.contains(ext)
            }
            if (available != null && available.runtimeEngineId != "syntax_only") {
                val msg1 = "Runtime not installed for '.$ext' files."
                val msg2 = "Open Extensions -> Install '${available.name}' (${available.version}) to run this file."
                io.onStderr(msg1)
                io.onStderr(msg2)
                return@withContext ExecutionResult(
                    exitCode = 127,
                    stdout = io.stdout,
                    stderr = io.stderr,
                    durationMs = System.currentTimeMillis() - start,
                    engineName = "CodeMob Runner"
                )
            }
        }

        when (profile.runtimeEngineId) {
            "python" -> PythonInterpreter.execute(code, io)
            "javascript" -> JavaScriptInterpreter.execute(code, io)
            "java" -> JavaInterpreter.execute(code, filePath, io)
            "c_lang" -> CFamilyInterpreters.executeC(code, io)
            "cpp_lang" -> CFamilyInterpreters.executeCpp(code, io)
            "csharp_lang" -> CFamilyInterpreters.executeCSharp(code, io)
            "lua" -> ExtraRuntimes.executeLua(code, io)
            "sql" -> ExtraRuntimes.executeSql(code, io)
            "json" -> ExtraRuntimes.executeJson(code, io)
            "markdown" -> ExtraRuntimes.inspectMarkdown(code, io)
            else -> {
                io.onStdout("Syntax profile '${profile.displayName}' active (no executable runtime attached).")
                io.onStdout("Lines: ${code.lines().size}, Characters: ${code.length}")
                ExecutionResult(
                    exitCode = 0,
                    stdout = io.stdout,
                    stderr = io.stderr,
                    durationMs = System.currentTimeMillis() - start,
                    engineName = profile.displayName
                )
            }
        }
    }
}
