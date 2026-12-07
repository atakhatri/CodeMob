package com.example

import com.example.engine.BufferedExecutionIO
import com.example.engine.CFamilyInterpreters
import com.example.engine.DiagnosticsEngine
import com.example.engine.ExtraRuntimes
import com.example.engine.JavaInterpreter
import com.example.engine.JavaScriptInterpreter
import com.example.engine.LanguageRegistry
import com.example.engine.PythonInterpreter
import com.example.update.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeMobEngineTest {

    @Test
    fun pythonStarterAndInteractiveInputExecuteCorrectly() {
        val code = """
            def fibonacci(n):
                seq = [0, 1]
                for i in range(2, n):
                    seq.append(seq[i - 1] + seq[i - 2])
                return seq[:n]
            name = input("Name: ")
            nums = fibonacci(8)
            print(f"Hi {name}, sum={sum(nums)}")
        """.trimIndent()
        val io = BufferedExecutionIO(presetInputs = listOf("Ada"))
        val res = PythonInterpreter.execute(code, io)
        assertEquals(0, res.exitCode)
        assertEquals("Hi Ada, sum=33", res.stdout.last())
    }

    @Test
    fun javascriptStarterExecutesCorrectly() {
        val code = """
            const tasks = [
                { title: "Build lexer", done: true },
                { title: "Run interpreter", done: true },
                { title: "Ship mobile IDE", done: false }
            ];
            const summary = (items) => {
                const completed = items.filter((t) => t.done).length;
                return `${'$'}{completed}/${'$'}{items.length}`;
            };
            console.log(summary(tasks));
        """.trimIndent()
        val res = JavaScriptInterpreter.execute(code, BufferedExecutionIO())
        assertEquals(0, res.exitCode)
        assertEquals("2/3", res.stdout[0])
    }

    @Test
    fun javaStarterExecutesCorrectly() {
        val code = """
            public class Main {
                public static int factorial(int n) {
                    if (n <= 1) { return 1; }
                    return n * factorial(n - 1);
                }
                public static void main(String[] args) {
                    System.out.println("5! = " + factorial(5));
                }
            }
        """.trimIndent()
        val res = JavaInterpreter.execute(code, "java/Main.java", BufferedExecutionIO())
        assertEquals(0, res.exitCode)
        assertEquals("5! = 120", res.stdout[0])
    }

    @Test
    fun cCppAndCSharpInterpretersExecuteWithStdin() {
        val cCode = """
            #include <stdio.h>
            int main() {
                int n = 0;
                scanf("%d", &n);
                int s = 0;
                for (int i = 1; i <= n; i++) { s = s + i; }
                printf("sum=%d\n", s);
                return 0;
            }
        """.trimIndent()
        val cRes = CFamilyInterpreters.executeC(cCode, BufferedExecutionIO(presetInputs = listOf("5")))
        assertEquals(0, cRes.exitCode)
        assertEquals("sum=15", cRes.stdout.last())

        val cppCode = """
            #include <iostream>
            using namespace std;
            int main() {
                int x;
                cin >> x;
                cout << "sq=" << (x * x) << endl;
                return 0;
            }
        """.trimIndent()
        val cppRes = CFamilyInterpreters.executeCpp(cppCode, BufferedExecutionIO(presetInputs = listOf("7")))
        assertEquals(0, cppRes.exitCode)
        assertEquals("sq=49", cppRes.stdout.last())

        val csCode = """
            using System;
            class Program {
                static void Main(string[] args) {
                    string user = Console.ReadLine();
                    int total = 0;
                    for (int i = 1; i <= 4; i++) { total += i; }
                    Console.WriteLine($"Hello {user}: {total}");
                }
            }
        """.trimIndent()
        val csRes = CFamilyInterpreters.executeCSharp(csCode, BufferedExecutionIO(presetInputs = listOf("Dev")))
        assertEquals(0, csRes.exitCode)
        assertEquals("Hello Dev: 10", csRes.stdout.last())
    }

    @Test
    fun luaExtensionExecutesCorrectly() {
        val luaCode = """
            local function square(x)
                return x * x
            end
            print("val=" .. square(6))
        """.trimIndent()
        val luaRes = ExtraRuntimes.executeLua(luaCode, BufferedExecutionIO())
        assertEquals(0, luaRes.exitCode)
        assertEquals("val=36", luaRes.stdout[0])
    }

    @Test
    fun pythonClassTwoSumExecutesAndPassesDiagnosticsWithZeroErrors() {
        val code = """
            class Solution(object):
                def twoSum(self, nums, target):
                    seen = {}
                    for i, num in enumerate(nums):
                        need = target - num
                        if need in seen:
                            return [seen[need], i]
                        seen[num] = i
                    return []
            S1 = Solution()
            print(S1.twoSum([3,2,5,9], 8))
        """.trimIndent()
        val py = LanguageRegistry.resolveLanguage("solution.py")
        val diags = DiagnosticsEngine.analyze(code, py)
        assertTrue("Expected zero diagnostics, got: $diags", diags.isEmpty())

        val res = PythonInterpreter.execute(code, BufferedExecutionIO())
        assertEquals("Errors: ${res.stderr}", 0, res.exitCode)
        assertEquals("[0, 2]", res.stdout.last())
    }

    @Test
    fun pythonAdvancedFeaturesExecuteCorrectly() {
        val code = """
            from collections import Counter, defaultdict

            class Animal:
                def __init__(self, name):
                    self.name = name
                def speak(self):
                    return f"{self.name} makes a sound"

            class Dog(Animal):
                def speak(self):
                    return f"{self.name} barks"

            d = Dog("Rex")
            squares = [x * x for x in range(1, 6) if x % 2 == 1]
            pairs = sorted([(2, "b"), (1, "a"), (3, "c")], key=lambda p: p[0])
            a, b = 10, 20
            a, b = b, a
            counts = Counter("banana")
            groups = defaultdict(list)
            groups["odd"].append(3)
            print(d.speak(), squares, pairs[0][1], a, b, counts["a"], groups["odd"], "abc"[::-1])
        """.trimIndent()
        val py = LanguageRegistry.resolveLanguage("advanced.py")
        assertTrue(DiagnosticsEngine.analyze(code, py).isEmpty())

        val res = PythonInterpreter.execute(code, BufferedExecutionIO())
        assertEquals("Errors: ${res.stderr}", 0, res.exitCode)
        assertEquals("Rex barks [1, 9, 25] a 20 10 3 [3] cba", res.stdout.last())
    }

    @Test
    fun diagnosticsCatchesPythonAndCFamilyIssues() {
        val py = LanguageRegistry.resolveLanguage("test.py")
        val issues = DiagnosticsEngine.analyze("def broken(x)\n    return (x + 1\n", py)
        assertTrue(issues.isNotEmpty())
        assertTrue(issues.any { it.message.contains(":") || it.message.contains("Unclosed") })

        val cpp = LanguageRegistry.resolveLanguage("main.cpp")
        val cppIssues = DiagnosticsEngine.analyze("int main() {\n  int x = 5\n  return 0;\n}", cpp)
        assertTrue(cppIssues.isNotEmpty())
    }

    @Test
    fun allBuiltInLanguagesResolveNativelyWithoutExtensions() {
        val expected = mapOf(
            "app.py" to "lang_python",
            "index.js" to "lang_javascript",
            "Main.java" to "lang_java",
            "main.c" to "lang_c",
            "main.cpp" to "lang_cpp",
            "Program.cs" to "lang_csharp",
            "script.lua" to "lang_lua",
            "query.sql" to "lang_sql",
            "run.sh" to "lang_shell",
            "data.json" to "lang_json",
            "README.md" to "lang_markdown",
            "Main.kt" to "lang_kotlin",
            "main.rs" to "lang_rust",
            "main.go" to "lang_go"
        )
        expected.forEach { (file, langId) ->
            assertEquals("Expected $langId for $file", langId, LanguageRegistry.resolveLanguage(file).id)
        }
        assertEquals(14, LanguageRegistry.builtInLanguages.size)
    }

    @Test
    fun builtInCodeExecutionEngineRunsAllRuntimesDirectly() = kotlinx.coroutines.runBlocking {
        val engine = com.example.engine.CodeExecutionEngine()

        val pyRes = engine.execute(
            "demo.py",
            "print(sum([1, 2, 3, 4]))",
            BufferedExecutionIO()
        )
        assertEquals(0, pyRes.exitCode)
        assertEquals("10", pyRes.stdout.last())

        val luaRes = engine.execute(
            "demo.lua",
            "print(3 * 7)",
            BufferedExecutionIO()
        )
        assertEquals(0, luaRes.exitCode)
        assertEquals("21", luaRes.stdout.last())

        val cRes = engine.execute(
            "demo.c",
            "#include <stdio.h>\nint main() { printf(\"ok=%d\\n\", 4 + 5); return 0; }",
            BufferedExecutionIO()
        )
        assertEquals(0, cRes.exitCode)
        assertEquals("ok=9", cRes.stdout.last())

        val mdRes = engine.execute(
            "README.md",
            "# CodeMob\n## Features\nFast mobile IDE.",
            BufferedExecutionIO()
        )
        assertEquals(0, mdRes.exitCode)
        assertTrue(mdRes.stdout.isNotEmpty())
    }

    @Test
    fun updateCheckerValidatesHostsAndComparesSemver() {
        assertEquals(
            "https://api.github.com/repos/octocat/codemob/releases/latest",
            AppUpdateChecker.normalizeToLatestReleaseApiUrl("https://github.com/octocat/codemob/releases")
        )
        assertEquals(
            "https://api.github.com/repos/octocat/codemob/releases/latest",
            AppUpdateChecker.normalizeToLatestReleaseApiUrl("https://github.com/octocat/codemob")
        )
        assertEquals(
            "https://api.github.com/repos/octocat/codemob/releases/latest",
            AppUpdateChecker.normalizeToLatestReleaseApiUrl("https://github.com/octocat/codemob/releases/latest")
        )
        assertNull(AppUpdateChecker.normalizeToLatestReleaseApiUrl("http://evil.example.com/releases"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.1", "1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.0.1", "1.0.1"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.0.2", "1.0.1"))
        assertTrue(AppUpdateChecker.isNewerVersion("v1.2.0", "1.0"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.0.0", "1.0"))
        assertTrue(BuildConfig.VERSION_NAME.isNotBlank())
        assertTrue(BuildConfig.VERSION_CODE > 0)
    }

    @Test
    fun aiSuggestionParserExtractsCleanQuickKeys() {
        val raw = """
            ```json
            ["self.", "return ", ".__dict__", "def ", "len("]
            ```
        """.trimIndent()
        val parsed = com.example.ai.AiAssistantClient.parseSuggestedTokens(raw)
        assertEquals(listOf("self.", "return", ".__dict__", "def", "len("), parsed)
    }
}
