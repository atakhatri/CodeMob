package com.example.engine

import com.example.data.db.ExtensionPackEntity
import com.example.data.db.KeyboardShortcutEntity

data class LanguageProfile(
    val id: String,
    val displayName: String,
    val runtimeEngineId: String,
    val extensions: Set<String>,
    val keywords: Set<String>,
    val lineComment: String,
    val blockCommentStart: String,
    val blockCommentEnd: String,
    val accentHex: Long,
    val isRunnable: Boolean
)

data class BuiltInCapability(
    val id: String,
    val name: String,
    val version: String,
    val extensions: List<String>,
    val runtimeEngineId: String,
    val cliCommand: String,
    val summary: String,
    val keywords: Set<String>,
    val lineComment: String,
    val blockCommentStart: String,
    val blockCommentEnd: String,
    val snippetTemplate: String
) {
    val isRunnable: Boolean get() = runtimeEngineId != "syntax_only"
}

data class DocumentSymbol(
    val name: String,
    val kind: String,
    val lineNumber: Int
)

object LanguageRegistry {

    fun defaultShortcuts(): List<KeyboardShortcutEntity> = listOf(
        KeyboardShortcutEntity("run_file", "Run Active File", "Execution", "Ctrl", "R"),
        KeyboardShortcutEntity("check_errors", "Check Syntax & Diagnostics", "Execution", "Ctrl+Shift", "D"),
        KeyboardShortcutEntity("save_file", "Save File", "File", "Ctrl", "S"),
        KeyboardShortcutEntity("toggle_terminal", "Toggle Integrated Terminal", "View", "Ctrl", "`"),
        KeyboardShortcutEntity("toggle_sidebar", "Toggle Sidebar Drawer", "View", "Ctrl", "B"),
        KeyboardShortcutEntity("toggle_zen", "Toggle Zen Mode", "View", "Ctrl", "K"),
        KeyboardShortcutEntity("format_code", "Format Document", "Editor", "Ctrl+Shift", "F"),
        KeyboardShortcutEntity("toggle_comment", "Toggle Line Comment", "Editor", "Ctrl", "/"),
        KeyboardShortcutEntity("find_in_file", "Find in Active File", "Editor", "Ctrl", "F"),
        KeyboardShortcutEntity("undo", "Undo", "Editor", "Ctrl", "Z"),
        KeyboardShortcutEntity("redo", "Redo", "Editor", "Ctrl", "Y"),
        KeyboardShortcutEntity("open_git", "Open Git Source Control", "Git", "Ctrl+Shift", "G")
    )

    val builtInLanguages: List<BuiltInCapability> = listOf(
        BuiltInCapability(
            id = "lang_python",
            name = "Python 3",
            version = "3.12",
            extensions = listOf("py", "pyw"),
            runtimeEngineId = "python",
            cliCommand = "python <file.py>",
            summary = "Full OOP classes, inheritance, comprehensions, lambdas, f-strings, interactive input(), math, collections, and live syntax checking.",
            keywords = "def,class,return,if,elif,else,for,while,in,not,and,or,True,False,None,import,from,as,try,except,finally,raise,pass,break,continue,with,lambda,yield,global,assert,del,is".split(',').toSet(),
            lineComment = "#",
            blockCommentStart = "",
            blockCommentEnd = "",
            snippetTemplate = "# Python 3 Script\nname = input(\"Name: \")\nprint(f\"Hello, {name}!\")\n"
        ),
        BuiltInCapability(
            id = "lang_javascript",
            name = "JavaScript (ES6+)",
            version = "ES2023",
            extensions = listOf("js", "mjs", "jsx"),
            runtimeEngineId = "javascript",
            cliCommand = "node <file.js>",
            summary = "ES6+ arrow functions, arrays, objects, template literals, classes, interactive prompt(), and live diagnostics.",
            keywords = "const,let,var,function,return,if,else,for,while,do,switch,case,default,break,continue,try,catch,finally,throw,new,this,class,extends,super,import,export,from,true,false,null,undefined,typeof,instanceof,in,of,async,await".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "// JavaScript File\nconst greet = (name) => `Hello, \${name}!`;\nconsole.log(greet(\"CodeMob\"));\n"
        ),
        BuiltInCapability(
            id = "lang_java",
            name = "Java",
            version = "SE 21",
            extensions = listOf("java"),
            runtimeEngineId = "java",
            cliCommand = "java <Main.java>",
            summary = "Inbuilt Java runner with classes, static methods, recursion, arrays, System.out, and interactive Scanner input.",
            keywords = "public,private,protected,class,interface,extends,implements,static,final,void,int,long,double,float,boolean,char,byte,short,var,String,new,return,if,else,for,while,do,switch,case,default,break,continue,try,catch,finally,throw,throws,import,package,this,super,true,false,null".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello from Java!\");\n    }\n}\n"
        ),
        BuiltInCapability(
            id = "lang_c",
            name = "C",
            version = "C99",
            extensions = listOf("c", "h"),
            runtimeEngineId = "c_lang",
            cliCommand = "gcc <file.c>",
            summary = "Inbuilt C99 runner supporting printf, interactive scanf, typed variables, arrays, loops, and recursive functions.",
            keywords = "int,double,float,char,void,long,short,unsigned,signed,const,static,return,if,else,for,while,do,switch,case,default,break,continue,struct,typedef,sizeof,enum,include,define,NULL".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "#include <stdio.h>\n\nint main() {\n    int n = 5;\n    printf(\"Value = %d\\n\", n * n);\n    return 0;\n}\n"
        ),
        BuiltInCapability(
            id = "lang_cpp",
            name = "C++",
            version = "C++17",
            extensions = listOf("cpp", "cc", "cxx", "hpp"),
            runtimeEngineId = "cpp_lang",
            cliCommand = "g++ <file.cpp>",
            summary = "Inbuilt C++17 runner with iostream cout/cin, string, vector, auto, functions, loops, and recursion.",
            keywords = "int,double,float,char,bool,void,long,short,auto,const,static,class,struct,public,private,protected,namespace,using,std,cout,cin,endl,string,vector,return,if,else,for,while,do,switch,case,default,break,continue,new,delete,nullptr,true,false,template,typename,include".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "#include <iostream>\nusing namespace std;\n\nint main() {\n    cout << \"Hello from C++!\" << endl;\n    return 0;\n}\n"
        ),
        BuiltInCapability(
            id = "lang_csharp",
            name = "C#",
            version = ".NET 12",
            extensions = listOf("cs"),
            runtimeEngineId = "csharp_lang",
            cliCommand = "dotnet <Program.cs>",
            summary = "Inbuilt C# runner with Console.WriteLine/ReadLine, string interpolation, classes, Main(), and loops.",
            keywords = "using,namespace,class,struct,interface,public,private,protected,internal,static,readonly,const,void,int,long,double,float,decimal,bool,char,string,var,new,return,if,else,for,foreach,in,while,do,switch,case,default,break,continue,try,catch,finally,throw,true,false,null,async,await,Console".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "using System;\n\nclass Program {\n    static void Main(string[] args) {\n        Console.WriteLine(\"Hello from C#!\");\n    }\n}\n"
        ),
        BuiltInCapability(
            id = "lang_lua",
            name = "Lua",
            version = "5.4",
            extensions = listOf("lua"),
            runtimeEngineId = "lua",
            cliCommand = "lua <script.lua>",
            summary = "Embedded Lua 5.4 scripting runtime for functions, loops, math, and quick logic prototyping.",
            keywords = "local,function,end,if,then,elseif,else,for,while,do,repeat,until,return,break,and,or,not,true,false,nil,in".split(',').toSet(),
            lineComment = "--",
            blockCommentStart = "--[[",
            blockCommentEnd = "]]",
            snippetTemplate = "-- Lua 5.4 Script\nprint(\"Hello from Lua!\")\n"
        ),
        BuiltInCapability(
            id = "lang_sql",
            name = "SQL (SQLite)",
            version = "3.45",
            extensions = listOf("sql"),
            runtimeEngineId = "sql",
            cliCommand = "sql <query.sql>",
            summary = "In-memory SQLite engine for executing CREATE, INSERT, SELECT, JOIN, and aggregate queries as formatted tables.",
            keywords = "SELECT,FROM,WHERE,INSERT,INTO,VALUES,CREATE,TABLE,UPDATE,SET,DELETE,DROP,ALTER,JOIN,LEFT,INNER,ON,GROUP,BY,ORDER,ASC,DESC,LIMIT,AS,AND,OR,NOT,NULL,PRIMARY,KEY,INTEGER,TEXT,REAL,DISTINCT,COUNT,SUM,AVG".split(',').toSet(),
            lineComment = "--",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "-- SQLite Query\nSELECT 'Hello SQL' AS greeting;\n"
        ),
        BuiltInCapability(
            id = "lang_shell",
            name = "Shell / Bash",
            version = "POSIX",
            extensions = listOf("sh", "bash"),
            runtimeEngineId = "shell",
            cliCommand = "sh <script.sh>",
            summary = "Executes .sh scripts directly inside the CodeMob terminal with file ops, runners, and Git commands.",
            keywords = "echo,if,then,else,fi,for,in,do,done,while,export,local,function,return,ls,cd,pwd,cat,mkdir,touch,rm,git".split(',').toSet(),
            lineComment = "#",
            blockCommentStart = "",
            blockCommentEnd = "",
            snippetTemplate = "#!/bin/sh\necho \"Hello from Shell!\"\nls\n"
        ),
        BuiltInCapability(
            id = "lang_json",
            name = "JSON",
            version = "RFC 8259",
            extensions = listOf("json"),
            runtimeEngineId = "json",
            cliCommand = "Run button",
            summary = "Real-time JSON syntax validation, key counting, and one-tap pretty formatting.",
            keywords = setOf("true", "false", "null"),
            lineComment = "",
            blockCommentStart = "",
            blockCommentEnd = "",
            snippetTemplate = "{\n  \"name\": \"project\",\n  \"version\": \"1.0.0\"\n}\n"
        ),
        BuiltInCapability(
            id = "lang_markdown",
            name = "Markdown",
            version = "GFM",
            extensions = listOf("md", "markdown"),
            runtimeEngineId = "markdown",
            cliCommand = "Run button",
            summary = "Syntax highlighting, heading symbol outline, and document word/heading inspection.",
            keywords = setOf("TODO", "NOTE", "TIP", "WARNING", "IMPORTANT"),
            lineComment = "",
            blockCommentStart = "<!--",
            blockCommentEnd = "-->",
            snippetTemplate = "# Notes\n\n- Built with CodeMob\n"
        ),
        BuiltInCapability(
            id = "lang_kotlin",
            name = "Kotlin",
            version = "2.1",
            extensions = listOf("kt", "kts"),
            runtimeEngineId = "syntax_only",
            cliCommand = "Syntax + Outline",
            summary = "Syntax highlighting, live bracket diagnostics, and class/function symbol navigation.",
            keywords = "fun,val,var,class,data,sealed,object,interface,enum,return,if,else,when,for,while,in,is,as,package,import,override,private,public,internal,suspend,companion,try,catch,finally,throw,true,false,null".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "fun main() {\n    println(\"Hello from Kotlin!\")\n}\n"
        ),
        BuiltInCapability(
            id = "lang_rust",
            name = "Rust",
            version = "1.82",
            extensions = listOf("rs"),
            runtimeEngineId = "syntax_only",
            cliCommand = "Syntax + Outline",
            summary = "Syntax highlighting, bracket checking, and fn/struct outline navigation for Rust.",
            keywords = "fn,let,mut,const,struct,enum,impl,trait,pub,use,mod,match,if,else,for,while,loop,in,return,break,continue,where,async,await,move,ref,self,Self,true,false,Some,None,Ok,Err".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "fn main() {\n    println!(\"Hello from Rust!\");\n}\n"
        ),
        BuiltInCapability(
            id = "lang_go",
            name = "Go",
            version = "1.23",
            extensions = listOf("go"),
            runtimeEngineId = "syntax_only",
            cliCommand = "Syntax + Outline",
            summary = "Syntax highlighting, live bracket diagnostics, and function outline for Go files.",
            keywords = "package,import,func,var,const,type,struct,interface,map,chan,go,defer,return,if,else,for,range,switch,case,default,break,continue,select,true,false,nil".split(',').toSet(),
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "package main\n\nimport \"fmt\"\n\nfunc main() {\n    fmt.Println(\"Hello from Go!\")\n}\n"
        )
    )

    fun templateForExtension(ext: String): String {
        val clean = ext.trim().trimStart('.').lowercase()
        return builtInLanguages.firstOrNull { clean in it.extensions }?.snippetTemplate.orEmpty()
    }

    fun resolveLanguage(filePath: String, installedExtensions: List<ExtensionPackEntity> = emptyList()): LanguageProfile {
        val ext = filePath.substringAfterLast('.', "").lowercase()
        val match = builtInLanguages.firstOrNull { ext in it.extensions }
        if (match != null) {
            return LanguageProfile(
                id = match.id,
                displayName = match.name,
                runtimeEngineId = match.runtimeEngineId,
                extensions = match.extensions.toSet(),
                keywords = match.keywords,
                lineComment = match.lineComment,
                blockCommentStart = match.blockCommentStart,
                blockCommentEnd = match.blockCommentEnd,
                accentHex = accentColorForExtension(ext),
                isRunnable = match.isRunnable
            )
        }
        return LanguageProfile(
            id = "plain_text",
            displayName = if (ext.isBlank()) "Plain Text" else ext.uppercase(),
            runtimeEngineId = "syntax_only",
            extensions = if (ext.isBlank()) emptySet() else setOf(ext),
            keywords = emptySet(),
            lineComment = "//",
            blockCommentStart = "",
            blockCommentEnd = "",
            accentHex = 0xFF94A3B8,
            isRunnable = false
        )
    }

    fun accentColorForExtension(ext: String): Long = when (ext.lowercase()) {
        "py", "pyw" -> 0xFF38BDF8
        "js", "mjs", "jsx" -> 0xFFFACC15
        "java" -> 0xFFFB923C
        "c", "h" -> 0xFF60A5FA
        "cpp", "cc", "cxx", "hpp" -> 0xFF3B82F6
        "cs" -> 0xFF34D399
        "lua" -> 0xFF818CF8
        "sql" -> 0xFF2DD4BF
        "sh", "bash" -> 0xFF4ADE80
        "json" -> 0xFFF472B6
        "md", "markdown" -> 0xFFA78BFA
        "kt", "kts" -> 0xFFC084FC
        "rs" -> 0xFFF97316
        "go" -> 0xFF22D3EE
        else -> 0xFF94A3B8
    }

    fun extractSymbols(code: String, runtimeEngineId: String): List<DocumentSymbol> {
        val symbols = mutableListOf<DocumentSymbol>()
        val lines = code.lines()
        val pyDef = Regex("""^\s*def\s+([A-Za-z_]\w*)\s*\(""")
        val pyClass = Regex("""^\s*class\s+([A-Za-z_]\w*)""")
        val jsFunc = Regex("""^\s*(?:async\s+)?function\s+([A-Za-z_$]\w*)\s*\(""")
        val jsArrow = Regex("""^\s*(?:const|let|var)\s+([A-Za-z_$]\w*)\s*=\s*(?:async\s*)?\([^)]*\)\s*=>""")
        val classRegex = Regex("""^\s*(?:public\s+|private\s+|protected\s+|internal\s+)?(?:abstract\s+|final\s+|static\s+)?(?:class|struct)\s+([A-Za-z_]\w*)""")
        val cLikeFunc = Regex("""^\s*(?:public|private|protected|internal)?\s*(?:static\s+)?(?:final\s+|const\s+|inline\s+)?(?:void|int|long|double|float|bool|boolean|char|string|String|auto|var|std::string)\s+\*?([A-Za-z_]\w*)\s*\(""")
        val luaFunc = Regex("""^\s*(?:local\s+)?function\s+([A-Za-z_][\w.:]*)\s*\(""")
        val genericFunc = Regex("""^\s*(?:pub\s+)?(?:fn|func|fun)\s+([A-Za-z_]\w*)\s*\(""")
        val mdHeading = Regex("""^#{1,3}\s+(.+)$""")
        val controlWords = setOf("if", "for", "foreach", "while", "switch", "catch")

        lines.forEachIndexed { idx, line ->
            val lineNum = idx + 1
            when (runtimeEngineId) {
                "python" -> {
                    pyClass.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "class", lineNum)) }
                    pyDef.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "fn", lineNum)) }
                }
                "javascript" -> {
                    jsFunc.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "fn", lineNum)) }
                    jsArrow.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "fn", lineNum)) }
                    pyClass.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "class", lineNum)) }
                }
                "java", "c_lang", "cpp_lang", "csharp_lang" -> {
                    classRegex.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "class", lineNum)) }
                    cLikeFunc.find(line)?.let { m ->
                        val name = m.groupValues[1]
                        if (name !in controlWords) {
                            symbols.add(DocumentSymbol(name, "fn", lineNum))
                        }
                    }
                }
                "lua" -> {
                    luaFunc.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "fn", lineNum)) }
                }
                "markdown" -> {
                    mdHeading.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1].trim(), "heading", lineNum)) }
                }
                else -> {
                    genericFunc.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "fn", lineNum)) }
                    classRegex.find(line)?.let { symbols.add(DocumentSymbol(it.groupValues[1], "class", lineNum)) }
                }
            }
        }
        return symbols
    }
}
