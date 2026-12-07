package com.example

import com.example.engine.BufferedExecutionIO
import com.example.engine.CodeExecutionEngine
import com.example.engine.DiagnosticsEngine
import com.example.engine.LanguageRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Developer-only Automated Multi-Language Runtime Audit Suite.
 *
 * Runs common & essential real-world code patterns across all integrated CodeMob
 * runtimes (Python, JavaScript, Java, C, C++, C#, Lua, SQL, JSON, Markdown) and reports
 * any syntax diagnostic false positives or execution failures in one structured report.
 *
 * Run via:
 *   gradle :app:testDebugUnitTest --tests "com.example.LanguageRuntimeAuditTest"
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LanguageRuntimeAuditTest {

    private data class AuditCase(
        val id: String,
        val fileName: String,
        val code: String,
        val expectedOutputContains: String,
        val stdin: List<String> = emptyList(),
        val checkDiagnosticsClean: Boolean = true
    )

    private val engine = CodeExecutionEngine()

    @Test
    fun runFullMultiLanguageAuditAndReportErrors() = runBlocking {
        val cases = listOf(
            // ---------------- PYTHON ----------------
            AuditCase(
                id = "py_obj_dunder_dict_and_introspection",
                fileName = "dunder.py",
                code = """
                    class Person:
                        species = "human"
                        def __init__(self, name, age):
                            self.name = name
                            self.age = age
                    p = Person("Ata", 22)
                    p.__dict__["role"] = "dev"
                    print(p.__dict__["name"], p.role, p.__class__.__name__, hasattr(p, "__dict__"), vars(p)["age"], issubclass(Person, object))
                """.trimIndent(),
                expectedOutputContains = "Ata dev Person True 22 True"
            ),
            AuditCase(
                id = "py_comprehensions_and_dicts",
                fileName = "comp.py",
                code = """
                    evens = [x for x in range(10) if x % 2 == 0]
                    sq = {x: x * x for x in evens}
                    print(len(evens), sq[4], sum(evens))
                """.trimIndent(),
                expectedOutputContains = "5 16 20"
            ),
            AuditCase(
                id = "py_exceptions_and_finally",
                fileName = "exc.py",
                code = """
                    log = []
                    try:
                        x = 10 / 0
                    except ZeroDivisionError:
                        log.append("caught")
                    finally:
                        log.append("done")
                    print(",".join(log))
                """.trimIndent(),
                expectedOutputContains = "caught,done"
            ),
            AuditCase(
                id = "py_closures_decorators_and_recursion",
                fileName = "closure.py",
                code = """
                    def make_adder(k):
                        def add(n):
                            return n + k
                        return add
                    def fib(n):
                        return n if n <= 1 else fib(n - 1) + fib(n - 2)
                    add5 = make_adder(5)
                    print(add5(7), fib(8))
                """.trimIndent(),
                expectedOutputContains = "12 21"
            ),
            AuditCase(
                id = "py_property_staticmethod_classmethod",
                fileName = "oop_decorators.py",
                code = """
                    class Circle:
                        pi = 3
                        def __init__(self, r):
                            self.r = r
                        @property
                        def area(self):
                            return self.pi * self.r * self.r
                        @staticmethod
                        def double(v):
                            return v * 2
                        @classmethod
                        def unit(cls):
                            return cls(1)
                    c = Circle(4)
                    u = Circle.unit()
                    print(c.area, Circle.double(6), u.r)
                """.trimIndent(),
                expectedOutputContains = "48 12 1"
            ),
            AuditCase(
                id = "py_strings_slicing_and_unpacking",
                fileName = "strings.py",
                code = """
                    s = "  hello,world,codemob  "
                    parts = s.strip().split(",")
                    first, second, third = parts
                    print(first.upper(), second[::-1], third.replace("mob", "IDE"))
                """.trimIndent(),
                expectedOutputContains = "HELLO dlrow codeIDE"
            ),
            AuditCase(
                id = "py_sets_tuples_and_builtins",
                fileName = "collections_test.py",
                code = """
                    a = {1, 2, 3}
                    b = {2, 3, 4}
                    nums = [5, 1, 9, 2]
                    print(sorted(list(a | b)), min(nums), max(nums), any(x > 8 for x in nums), all(x > 0 for x in nums))
                """.trimIndent(),
                expectedOutputContains = "[1, 2, 3, 4] 1 9 True True"
            ),

            // ---------------- JAVASCRIPT ----------------
            AuditCase(
                id = "js_arrays_map_filter_reduce",
                fileName = "arrays.js",
                code = """
                    const nums = [1, 2, 3, 4, 5, 6];
                    const doubledEvens = nums.filter((n) => n % 2 === 0).map((n) => n * 2);
                    const total = doubledEvens.reduce((acc, x) => acc + x, 0);
                    console.log(doubledEvens.join("-") + "=" + total);
                """.trimIndent(),
                expectedOutputContains = "4-8-12=24"
            ),
            AuditCase(
                id = "js_objects_and_closures",
                fileName = "obj.js",
                code = """
                    function counter(start) {
                        let c = start;
                        return () => { c = c + 1; return c; };
                    }
                    const next = counter(10);
                    console.log(next(), next(), next());
                """.trimIndent(),
                expectedOutputContains = "11 12 13"
            ),
            AuditCase(
                id = "js_loops_and_recursion",
                fileName = "algo.js",
                code = """
                    function gcd(a, b) {
                        while (b !== 0) {
                            let t = b;
                            b = a % b;
                            a = t;
                        }
                        return a;
                    }
                    console.log("gcd=" + gcd(48, 18));
                """.trimIndent(),
                expectedOutputContains = "gcd=6"
            ),

            // ---------------- JAVA ----------------
            AuditCase(
                id = "java_methods_loops_and_recursion",
                fileName = "Main.java",
                code = """
                    public class Main {
                        public static int sumRange(int n) {
                            int s = 0;
                            for (int i = 1; i <= n; i++) {
                                s = s + i;
                            }
                            return s;
                        }
                        public static void main(String[] args) {
                            System.out.println("sum10=" + sumRange(10));
                        }
                    }
                """.trimIndent(),
                expectedOutputContains = "sum10=55"
            ),

            // ---------------- C ----------------
            AuditCase(
                id = "c_functions_loops_and_stdin",
                fileName = "calc.c",
                code = """
                    #include <stdio.h>
                    int square(int x) {
                        return x * x;
                    }
                    int main() {
                        int v = 0;
                        scanf("%d", &v);
                        printf("res=%d\n", square(v) + 1);
                        return 0;
                    }
                """.trimIndent(),
                stdin = listOf("9"),
                expectedOutputContains = "res=82"
            ),

            // ---------------- C++ ----------------
            AuditCase(
                id = "cpp_loops_functions_and_iostream",
                fileName = "calc.cpp",
                code = """
                    #include <iostream>
                    using namespace std;
                    int fact(int n) {
                        if (n <= 1) return 1;
                        return n * fact(n - 1);
                    }
                    int main() {
                        int k;
                        cin >> k;
                        cout << "fact=" << fact(k) << endl;
                        return 0;
                    }
                """.trimIndent(),
                stdin = listOf("6"),
                expectedOutputContains = "fact=720"
            ),

            // ---------------- C# ----------------
            AuditCase(
                id = "csharp_interpolation_and_loops",
                fileName = "Program.cs",
                code = """
                    using System;
                    class Program {
                        static void Main(string[] args) {
                            string name = Console.ReadLine();
                            int acc = 0;
                            for (int i = 1; i <= 5; i++) { acc += i; }
                            Console.WriteLine($"User {name} total={acc}");
                        }
                    }
                """.trimIndent(),
                stdin = listOf("Ata"),
                expectedOutputContains = "User Ata total=15"
            ),

            // ---------------- LUA ----------------
            AuditCase(
                id = "lua_functions_and_loops",
                fileName = "script.lua",
                code = """
                    local function fact(n)
                        if n <= 1 then
                            return 1
                        end
                        return n * fact(n - 1)
                    end
                    print("lua_fact=" .. fact(5))
                """.trimIndent(),
                expectedOutputContains = "lua_fact=120"
            ),

            // ---------------- JSON & MARKDOWN ----------------
            AuditCase(
                id = "json_validation",
                fileName = "config.json",
                code = """{"app":"CodeMob","version":"1.0.2","features":["ai","git","terminal"]}""",
                expectedOutputContains = "Valid JSON"
            ),
            AuditCase(
                id = "markdown_outline",
                fileName = "README.md",
                code = "# CodeMob\n## Features\nFast IDE.",
                expectedOutputContains = "Headings"
            )
        )

        val failures = mutableListOf<String>()

        for (c in cases) {
            val profile = LanguageRegistry.resolveLanguage(c.fileName)
            if (c.checkDiagnosticsClean) {
                val diags = DiagnosticsEngine.analyze(c.code, profile)
                if (diags.isNotEmpty()) {
                    failures.add("[${c.id}] Diagnostics false positive: ${diags.joinToString { "L${it.line}: ${it.message}" }}")
                }
            }
            val io = BufferedExecutionIO(presetInputs = c.stdin)
            val res = engine.execute(c.fileName, c.code, io)
            val joinedOut = res.stdout.joinToString("\n")
            if (res.exitCode != 0) {
                failures.add("[${c.id}] Non-zero exit=${res.exitCode}, stderr=${res.stderr.joinToString(" | ")}, stdout=$joinedOut")
            } else if (!joinedOut.contains(c.expectedOutputContains)) {
                failures.add("[${c.id}] Output mismatch. Expected to contain '${c.expectedOutputContains}', got: '$joinedOut'")
            }
        }

        if (failures.isNotEmpty()) {
            val report = buildString {
                appendLine("=== CodeMob Language Runtime Audit Report (${failures.size}/${cases.size} failed) ===")
                failures.forEachIndexed { i, err -> appendLine("${i + 1}. $err") }
            }
            fail(report)
        }
    }
}
