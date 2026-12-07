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
        KeyboardShortcutEntity("new_file", "New File", "File", "Ctrl", "N"),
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

    fun defaultExtensions(): List<ExtensionPackEntity> = listOf(
        ExtensionPackEntity(
            id = "ext_python",
            name = "Python 3 Core Runtime",
            version = "3.12.0",
            author = "CodeMob Core",
            category = "Runtime",
            description = "Inbuilt Python 3 interpreter with functions, lists, dicts, f-strings, interactive input(), math, and diagnostics.",
            fileExtensionsCsv = "py,pyw",
            runtimeEngineId = "python",
            keywordsCsv = "def,class,return,if,elif,else,for,while,in,not,and,or,True,False,None,import,from,as,try,except,finally,raise,pass,break,continue,with,lambda,yield,global,assert,del,is",
            lineComment = "#",
            blockCommentStart = "",
            blockCommentEnd = "",
            snippetTemplate = "# Python 3 Script\nname = input(\"Name: \")\nprint(f\"Hello, {name}!\")\n",
            isInstalled = true,
            isBuiltIn = true,
            sizeKb = 340
        ),
        ExtensionPackEntity(
            id = "ext_javascript",
            name = "JavaScript ES6+ Engine",
            version = "20.11.0",
            author = "CodeMob Core",
            category = "Runtime",
            description = "Inbuilt JavaScript interpreter supporting ES6+ arrow functions, arrays, objects, template literals, and prompt().",
            fileExtensionsCsv = "js,mjs,jsx",
            runtimeEngineId = "javascript",
            keywordsCsv = "const,let,var,function,return,if,else,for,while,do,switch,case,default,break,continue,try,catch,finally,throw,new,this,class,extends,super,import,export,from,true,false,null,undefined,typeof,instanceof,in,of,async,await",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "// JavaScript File\nconst greet = (name) => `Hello, \${name}!`;\nconsole.log(greet(\"CodeMob\"));\n",
            isInstalled = true,
            isBuiltIn = true,
            sizeKb = 310
        ),
        ExtensionPackEntity(
            id = "ext_java",
            name = "Java SE Compiler & Runner",
            version = "21.0.2",
            author = "CodeMob Core",
            category = "Runtime",
            description = "Inbuilt Java syntax checker and runner with System.out, interactive Scanner, arrays, and static recursion.",
            fileExtensionsCsv = "java",
            runtimeEngineId = "java",
            keywordsCsv = "public,private,protected,class,interface,extends,implements,static,final,void,int,long,double,float,boolean,char,byte,short,var,String,new,return,if,else,for,while,do,switch,case,default,break,continue,try,catch,finally,throw,throws,import,package,this,super,true,false,null",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello from Java!\");\n    }\n}\n",
            isInstalled = true,
            isBuiltIn = true,
            sizeKb = 390
        ),
        ExtensionPackEntity(
            id = "ext_c",
            name = "C99 Compiler & Runner",
            version = "99.4.0",
            author = "CodeMob Core",
            category = "Runtime",
            description = "Inbuilt C99 runtime supporting printf, interactive scanf, typed variables, arrays, loops, and recursive functions.",
            fileExtensionsCsv = "c,h",
            runtimeEngineId = "c_lang",
            keywordsCsv = "int,double,float,char,void,long,short,unsigned,signed,const,static,return,if,else,for,while,do,switch,case,default,break,continue,struct,typedef,sizeof,enum,include,define,NULL",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "#include <stdio.h>\n\nint main() {\n    int n = 5;\n    printf(\"Value = %d\\n\", n * n);\n    return 0;\n}\n",
            isInstalled = true,
            isBuiltIn = true,
            sizeKb = 260
        ),
        ExtensionPackEntity(
            id = "ext_cpp",
            name = "C++17 Compiler & Runner",
            version = "17.2.0",
            author = "CodeMob Core",
            category = "Runtime",
            description = "Inbuilt C++17 runtime supporting iostream cout/cin, string, vector, auto, functions, loops, and recursion.",
            fileExtensionsCsv = "cpp,cc,cxx,hpp",
            runtimeEngineId = "cpp_lang",
            keywordsCsv = "int,double,float,char,bool,void,long,short,auto,const,static,class,struct,public,private,protected,namespace,using,std,cout,cin,endl,string,vector,return,if,else,for,while,do,switch,case,default,break,continue,new,delete,nullptr,true,false,template,typename,include",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "#include <iostream>\nusing namespace std;\n\nint main() {\n    cout << \"Hello from C++!\" << endl;\n    return 0;\n}\n",
            isInstalled = true,
            isBuiltIn = true,
            sizeKb = 290
        ),
        ExtensionPackEntity(
            id = "ext_csharp",
            name = "C# 12 (.NET) Runtime",
            version = "12.0.0",
            author = "CodeMob Core",
            category = "Runtime",
            description = "Inbuilt C# runner with Console.WriteLine/ReadLine, interpolated strings, classes, Main(), static methods, and loops.",
            fileExtensionsCsv = "cs",
            runtimeEngineId = "csharp_lang",
            keywordsCsv = "using,namespace,class,struct,interface,public,private,protected,internal,static,readonly,const,void,int,long,double,float,decimal,bool,char,string,var,new,return,if,else,for,foreach,in,while,do,switch,case,default,break,continue,try,catch,finally,throw,true,false,null,async,await,Console",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "using System;\n\nclass Program {\n    static void Main(string[] args) {\n        Console.WriteLine(\"Hello from C#!\");\n    }\n}\n",
            isInstalled = true,
            isBuiltIn = true,
            sizeKb = 310
        ),
        ExtensionPackEntity(
            id = "ext_lua",
            name = "Lua 5.4 Scripting Runtime",
            version = "5.4.6",
            author = "CodeMob Runtimes",
            category = "Runtime",
            description = "Lightweight embeddable Lua interpreter for scripting, loops, functions, and game logic prototyping.",
            fileExtensionsCsv = "lua",
            runtimeEngineId = "lua",
            keywordsCsv = "local,function,end,if,then,elseif,else,for,while,do,repeat,until,return,break,and,or,not,true,false,nil,in",
            lineComment = "--",
            blockCommentStart = "--[[",
            blockCommentEnd = "]]",
            snippetTemplate = "-- Lua 5.4 Script\nlocal function square(x)\n    return x * x\nend\n\nfor i = 1, 5 do\n    print(\"square(\" .. i .. \") = \" .. square(i))\nend\n",
            isInstalled = false,
            isBuiltIn = false,
            sizeKb = 185
        ),
        ExtensionPackEntity(
            id = "ext_sql",
            name = "SQLite Query Engine",
            version = "3.45.0",
            author = "CodeMob Runtimes",
            category = "Runtime",
            description = "Execute real SQL statements against an in-memory SQLite engine and view formatted ASCII tables in the terminal.",
            fileExtensionsCsv = "sql",
            runtimeEngineId = "sql",
            keywordsCsv = "SELECT,FROM,WHERE,INSERT,INTO,VALUES,CREATE,TABLE,UPDATE,SET,DELETE,DROP,ALTER,JOIN,LEFT,INNER,ON,GROUP,BY,ORDER,ASC,DESC,LIMIT,AS,AND,OR,NOT,NULL,PRIMARY,KEY,INTEGER,TEXT,REAL,DISTINCT,COUNT,SUM,AVG",
            lineComment = "--",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "-- In-Memory SQLite Query\nCREATE TABLE languages (id INTEGER PRIMARY KEY, name TEXT, year INTEGER);\nINSERT INTO languages VALUES (1, 'C', 1972), (2, 'C++', 1985), (3, 'C#', 2000);\nSELECT name, year FROM languages ORDER BY year ASC;\n",
            isInstalled = false,
            isBuiltIn = false,
            sizeKb = 160
        ),
        ExtensionPackEntity(
            id = "ext_shell",
            name = "Shell / Bash Script Runner",
            version = "2.1.0",
            author = "CodeMob Tools",
            category = "Runtime",
            description = "Run .sh scripts directly inside the CodeMob workspace with echo, file commands, and git automation.",
            fileExtensionsCsv = "sh,bash",
            runtimeEngineId = "shell",
            keywordsCsv = "echo,if,then,else,fi,for,in,do,done,while,export,local,function,return,ls,cd,pwd,cat,mkdir,touch,rm,git",
            lineComment = "#",
            blockCommentStart = "",
            blockCommentEnd = "",
            snippetTemplate = "#!/bin/sh\necho \"Workspace listing:\"\nls\n",
            isInstalled = false,
            isBuiltIn = false,
            sizeKb = 95
        ),
        ExtensionPackEntity(
            id = "ext_json",
            name = "JSON Validator & Prettifier",
            version = "1.2.0",
            author = "CodeMob Tools",
            category = "Linter & Tools",
            description = "Real-time JSON syntax checking, key counting, and one-tap pretty printing in the terminal.",
            fileExtensionsCsv = "json",
            runtimeEngineId = "json",
            keywordsCsv = "true,false,null",
            lineComment = "",
            blockCommentStart = "",
            blockCommentEnd = "",
            snippetTemplate = "{\n  \"name\": \"codemob-project\",\n  \"version\": \"1.0.0\"\n}\n",
            isInstalled = true,
            isBuiltIn = false,
            sizeKb = 64
        ),
        ExtensionPackEntity(
            id = "ext_kotlin_pack",
            name = "Kotlin Syntax & Snippets",
            version = "2.1.0",
            author = "CodeMob Languages",
            category = "Language Pack",
            description = "Syntax highlighting, symbol outline, and starter templates for Kotlin (.kt, .kts) files.",
            fileExtensionsCsv = "kt,kts",
            runtimeEngineId = "syntax_only",
            keywordsCsv = "fun,val,var,class,data,sealed,object,interface,enum,return,if,else,when,for,while,in,is,as,package,import,override,private,public,internal,suspend,companion,try,catch,finally,throw,true,false,null",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "data class Point(val x: Int, val y: Int)\n\nfun main() {\n    println(Point(3, 4))\n}\n",
            isInstalled = false,
            isBuiltIn = false,
            sizeKb = 78
        ),
        ExtensionPackEntity(
            id = "ext_rust_pack",
            name = "Rust Language Pack",
            version = "1.82.0",
            author = "CodeMob Languages",
            category = "Language Pack",
            description = "Syntax highlighting, bracket diagnostics, and idiomatic Rust (.rs) templates.",
            fileExtensionsCsv = "rs",
            runtimeEngineId = "syntax_only",
            keywordsCsv = "fn,let,mut,const,struct,enum,impl,trait,pub,use,mod,match,if,else,for,while,loop,in,return,break,continue,where,async,await,move,ref,self,Self,true,false,Some,None,Ok,Err",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "fn main() {\n    println!(\"Hello from Rust!\");\n}\n",
            isInstalled = false,
            isBuiltIn = false,
            sizeKb = 82
        ),
        ExtensionPackEntity(
            id = "ext_go_pack",
            name = "Go Language Pack",
            version = "1.23.0",
            author = "CodeMob Languages",
            category = "Language Pack",
            description = "Syntax highlighting, function outline, and Go (.go) project snippets.",
            fileExtensionsCsv = "go",
            runtimeEngineId = "syntax_only",
            keywordsCsv = "package,import,func,var,const,type,struct,interface,map,chan,go,defer,return,if,else,for,range,switch,case,default,break,continue,select,true,false,nil",
            lineComment = "//",
            blockCommentStart = "/*",
            blockCommentEnd = "*/",
            snippetTemplate = "package main\n\nimport \"fmt\"\n\nfunc main() {\n    fmt.Println(\"Hello from Go!\")\n}\n",
            isInstalled = false,
            isBuiltIn = false,
            sizeKb = 74
        ),
        ExtensionPackEntity(
            id = "ext_markdown",
            name = "Markdown Studio Pack",
            version = "1.1.0",
            author = "CodeMob Tools",
            category = "Linter & Tools",
            description = "Highlighting and outline summary for Markdown (.md) files.",
            fileExtensionsCsv = "md,markdown",
            runtimeEngineId = "markdown",
            keywordsCsv = "TODO,NOTE,TIP,WARNING,IMPORTANT",
            lineComment = "",
            blockCommentStart = "<!--",
            blockCommentEnd = "-->",
            snippetTemplate = "# Project Notes\n\n- Built with CodeMob\n",
            isInstalled = true,
            isBuiltIn = false,
            sizeKb = 52
        )
    )

    fun resolveLanguage(filePath: String, installedExtensions: List<ExtensionPackEntity>): LanguageProfile {
        val ext = filePath.substringAfterLast('.', "").lowercase()
        val match = installedExtensions.firstOrNull { pack ->
            pack.isInstalled && pack.fileExtensionsCsv
                .split(',')
                .map { it.trim().lowercase() }
                .contains(ext)
        }
        if (match != null) {
            return LanguageProfile(
                id = match.id,
                displayName = match.name
                    .removeSuffix(" Core Runtime")
                    .removeSuffix(" Engine")
                    .removeSuffix(" Compiler & Runner")
                    .removeSuffix(" Scripting Runtime")
                    .removeSuffix(" (.NET) Runtime")
                    .removeSuffix(" Language Pack")
                    .removeSuffix(" Pack"),
                runtimeEngineId = match.runtimeEngineId,
                extensions = match.fileExtensionsCsv.split(',').map { it.trim().lowercase() }.toSet(),
                keywords = match.keywordsCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                lineComment = match.lineComment,
                blockCommentStart = match.blockCommentStart,
                blockCommentEnd = match.blockCommentEnd,
                accentHex = accentColorForExtension(ext),
                isRunnable = match.runtimeEngineId != "syntax_only"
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
