package com.example.engine

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject

data class PhpExecutionResult(
    val body: String,
    val statusCode: Int = 200,
    val contentType: String = "text/html; charset=utf-8",
    val headers: Map<String, String> = emptyMap()
)

class PhpEngine(
    private val projectRoot: File,
    private val sessionStore: MutableMap<String, Any?> = mutableMapOf()
) {
    fun execute(
        entryFile: File,
        method: String = "GET",
        requestUri: String = "/${entryFile.name}",
        getParams: Map<String, String> = emptyMap(),
        postParams: Map<String, String> = emptyMap()
    ): PhpExecutionResult {
        if (!entryFile.exists()) {
            return PhpExecutionResult(
                body = "<h1>404 Not Found</h1><p>${escapeHtml(entryFile.name)} not found.</p>",
                statusCode = 404
            )
        }
        val state = ExecState(
            projectRoot = projectRoot,
            sessionStore = sessionStore,
            method = method.uppercase(),
            requestUri = requestUri,
            phpSelf = "/${entryFile.relativeTo(projectRoot).path.replace(File.separatorChar, '/')}",
            getParams = getParams,
            postParams = postParams
        )
        return try {
            renderFile(entryFile, state)
            val ct = state.headers.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value ?: "text/html; charset=utf-8"
            PhpExecutionResult(
                body = state.output.toString(),
                statusCode = state.statusCode,
                contentType = ct,
                headers = state.headers
            )
        } catch (e: ReturnSignal) {
            val ct = state.headers.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value ?: "text/html; charset=utf-8"
            PhpExecutionResult(
                body = state.output.toString(),
                statusCode = state.statusCode,
                contentType = ct,
                headers = state.headers
            )
        } catch (e: Throwable) {
            PhpExecutionResult(
                body = "<pre style='color:#dc2626;padding:16px;font-family:monospace'>PHP Runtime Error: ${escapeHtml(e.message ?: "Unknown error")}</pre>",
                statusCode = 500
            )
        }
    }

    private fun renderFile(file: File, state: ExecState) {
        val canonical = file.canonicalPath
        state.includedFiles.add(canonical)
        val source = file.readText()
        renderTemplate(source, state)
    }

    private fun renderTemplate(source: String, state: ExecState) {
        var idx = 0
        val len = source.length
        while (idx < len) {
            val openEcho = source.indexOf("<?=", idx)
            val openPhp = source.indexOf("<?php", idx, ignoreCase = true)
            val nextTag = when {
                openEcho >= 0 && openPhp >= 0 -> minOf(openEcho, openPhp)
                openEcho >= 0 -> openEcho
                openPhp >= 0 -> openPhp
                else -> -1
            }
            if (nextTag < 0) {
                state.output.append(source.substring(idx))
                break
            }
            if (nextTag > idx) {
                state.output.append(source.substring(idx, nextTag))
            }
            val isEchoTag = nextTag == openEcho
            val codeStart = if (isEchoTag) nextTag + 3 else nextTag + 5
            val closeTag = findPhpCloseTag(source, codeStart)
            val codeEnd = if (closeTag >= 0) closeTag else len
            val code = source.substring(codeStart, codeEnd)
            if (isEchoTag) {
                val tokens = Lexer(code).tokenize()
                val parser = Parser(tokens)
                val expr = parser.parseExpression()
                state.output.append(phpToString(evalExpr(expr, state, state.globals)))
            } else {
                val tokens = Lexer(code).tokenize()
                val stmts = Parser(tokens).parseProgram()
                execBlock(stmts, state, state.globals)
            }
            idx = if (closeTag >= 0) closeTag + 2 else len
        }
    }

    private fun findPhpCloseTag(src: String, start: Int): Int {
        var i = start
        var quote: Char? = null
        while (i < src.length) {
            val c = src[i]
            if (quote != null) {
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (c == quote) quote = null
                i++
                continue
            }
            if (c == '\'' || c == '"') {
                quote = c
                i++
                continue
            }
            if (c == '/' && i + 1 < src.length && src[i + 1] == '/') {
                val nl = src.indexOf('\n', i)
                i = if (nl >= 0) nl + 1 else src.length
                continue
            }
            if (c == '/' && i + 1 < src.length && src[i + 1] == '*') {
                val end = src.indexOf("*/", i + 2)
                i = if (end >= 0) end + 2 else src.length
                continue
            }
            if (c == '?' && i + 1 < src.length && src[i + 1] == '>') {
                return i
            }
            i++
        }
        return -1
    }

    // ---- Runtime State & Values ----
    private inner class PhpArray {
        val entries = LinkedHashMap<String, Any?>()
        var nextIndex = 0L

        fun append(value: Any?) {
            entries[nextIndex.toString()] = value
            nextIndex++
        }

        fun set(key: Any?, value: Any?) {
            val k = phpToString(key)
            val num = k.toLongOrNull()
            if (num != null && num >= nextIndex) {
                nextIndex = num + 1
            }
            entries[k] = value
        }

        fun get(key: Any?): Any? = entries[phpToString(key)]
    }

    private inner class ExecState(
        val projectRoot: File,
        val sessionStore: MutableMap<String, Any?>,
        val method: String,
        val requestUri: String,
        val phpSelf: String,
        getParams: Map<String, String>,
        postParams: Map<String, String>
    ) {
        val output = StringBuilder()
        val headers = LinkedHashMap<String, String>()
        var statusCode = 200
        val functions = mutableMapOf<String, FuncDecl>()
        val includedFiles = mutableSetOf<String>()
        val globals = mutableMapOf<String, Any?>()

        init {
            val getArr = PhpArray().apply { getParams.forEach { (k, v) -> set(k, v) } }
            val postArr = PhpArray().apply { postParams.forEach { (k, v) -> set(k, v) } }
            val reqArr = PhpArray().apply {
                getParams.forEach { (k, v) -> set(k, v) }
                postParams.forEach { (k, v) -> set(k, v) }
            }
            val serverArr = PhpArray().apply {
                set("REQUEST_METHOD", method)
                set("REQUEST_URI", requestUri)
                set("PHP_SELF", phpSelf)
                set("HTTP_HOST", "app.local")
                set("SERVER_SOFTWARE", "Web2APK-PHP/8.2")
            }
            val sessArr = PhpArray().apply {
                sessionStore.forEach { (k, v) -> set(k, v) }
            }
            globals["_GET"] = getArr
            globals["_POST"] = postArr
            globals["_REQUEST"] = reqArr
            globals["_SERVER"] = serverArr
            globals["_SESSION"] = sessArr
        }

        fun syncSessionBack() {
            val sess = globals["_SESSION"] as? PhpArray ?: return
            sessionStore.clear()
            sessionStore.putAll(sess.entries)
        }
    }

    private class BreakSignal : RuntimeException()
    private class ContinueSignal : RuntimeException()
    private class ReturnSignal(val value: Any?) : RuntimeException()

    private fun execBlock(stmts: List<Stmt>, state: ExecState, scope: MutableMap<String, Any?>) {
        for (stmt in stmts) {
            execStmt(stmt, state, scope)
        }
    }

    private fun execStmt(stmt: Stmt, state: ExecState, scope: MutableMap<String, Any?>) {
        when (stmt) {
            is Stmt.Empty -> Unit
            is Stmt.ExprStmt -> evalExpr(stmt.expr, state, scope)
            is Stmt.Echo -> {
                for (expr in stmt.exprs) {
                    state.output.append(phpToString(evalExpr(expr, state, scope)))
                }
            }
            is Stmt.Block -> execBlock(stmt.stmts, state, scope)
            is Stmt.If -> {
                if (isTruthy(evalExpr(stmt.cond, state, scope))) {
                    execStmt(stmt.thenBranch, state, scope)
                } else {
                    var matched = false
                    for ((eCond, eBody) in stmt.elseIfs) {
                        if (isTruthy(evalExpr(eCond, state, scope))) {
                            execStmt(eBody, state, scope)
                            matched = true
                            break
                        }
                    }
                    if (!matched && stmt.elseBranch != null) {
                        execStmt(stmt.elseBranch, state, scope)
                    }
                }
            }
            is Stmt.While -> {
                var guard = 0
                while (isTruthy(evalExpr(stmt.cond, state, scope)) && guard++ < 50_000) {
                    try {
                        execStmt(stmt.body, state, scope)
                    } catch (_: ContinueSignal) {
                        continue
                    } catch (_: BreakSignal) {
                        break
                    }
                }
            }
            is Stmt.For -> {
                stmt.init?.let { evalExpr(it, state, scope) }
                var guard = 0
                while ((stmt.cond == null || isTruthy(evalExpr(stmt.cond, state, scope))) && guard++ < 50_000) {
                    try {
                        execStmt(stmt.body, state, scope)
                    } catch (_: ContinueSignal) {
                        stmt.step?.let { evalExpr(it, state, scope) }
                        continue
                    } catch (_: BreakSignal) {
                        break
                    }
                    stmt.step?.let { evalExpr(it, state, scope) }
                }
            }
            is Stmt.Foreach -> {
                val arr = evalExpr(stmt.iterable, state, scope) as? PhpArray ?: return
                val snapshot = arr.entries.entries.toList()
                for ((k, v) in snapshot) {
                    if (stmt.keyVar != null) {
                        scope[stmt.keyVar] = k.toLongOrNull() ?: k
                    }
                    scope[stmt.valVar] = v
                    try {
                        execStmt(stmt.body, state, scope)
                    } catch (_: ContinueSignal) {
                        continue
                    } catch (_: BreakSignal) {
                        break
                    }
                }
            }
            is Stmt.Switch -> {
                val target = evalExpr(stmt.subject, state, scope)
                var fallthrough = false
                var matchedAny = false
                for (c in stmt.cases) {
                    if (!fallthrough && c.value != null && phpEquals(target, evalExpr(c.value, state, scope))) {
                        fallthrough = true
                        matchedAny = true
                    }
                    if (fallthrough || (c.value == null && !matchedAny)) {
                        fallthrough = true
                        try {
                            execBlock(c.body, state, scope)
                        } catch (_: BreakSignal) {
                            break
                        }
                    }
                }
            }
            is Stmt.Break -> throw BreakSignal()
            is Stmt.Continue -> throw ContinueSignal()
            is Stmt.Return -> throw ReturnSignal(stmt.expr?.let { evalExpr(it, state, scope) })
            is Stmt.FuncDef -> state.functions[stmt.decl.name.lowercase()] = stmt.decl
            is Stmt.Global -> {
                for (name in stmt.vars) {
                    if (scope !== state.globals) {
                        scope[name] = state.globals[name]
                    }
                }
            }
            is Stmt.Include -> {
                val rel = phpToString(evalExpr(stmt.path, state, scope))
                val target = File(state.projectRoot, rel.trimStart('/')).canonicalFile
                if (target.path.startsWith(state.projectRoot.canonicalPath) && target.exists()) {
                    if (!stmt.once || !state.includedFiles.contains(target.canonicalPath)) {
                        renderFile(target, state)
                    }
                } else if (stmt.required) {
                    throw IllegalStateException("Required file not found: $rel")
                }
            }
        }
    }

    private fun evalExpr(expr: Expr, state: ExecState, scope: MutableMap<String, Any?>): Any? {
        return when (expr) {
            is Expr.Literal -> expr.value
            is Expr.InterpolatedString -> interpolateString(expr.raw, state, scope)
            is Expr.Var -> lookupVar(expr.name, state, scope)
            is Expr.ArrayLiteral -> {
                val arr = PhpArray()
                for ((k, v) in expr.items) {
                    val value = evalExpr(v, state, scope)
                    if (k == null) arr.append(value) else arr.set(evalExpr(k, state, scope), value)
                }
                arr
            }
            is Expr.Index -> {
                val target = evalExpr(expr.target, state, scope)
                val idx = expr.index?.let { evalExpr(it, state, scope) }
                when (target) {
                    is PhpArray -> if (idx != null) target.get(idx) else null
                    is String -> {
                        val i = toNumber(idx).toInt()
                        if (i in target.indices) target[i].toString() else ""
                    }
                    else -> null
                }
            }
            is Expr.Assign -> {
                val value = evalExpr(expr.value, state, scope)
                assignTarget(expr.target, value, expr.op, state, scope)
            }
            is Expr.Unary -> {
                when (expr.op) {
                    "!" -> !isTruthy(evalExpr(expr.expr, state, scope))
                    "-" -> -toDouble(evalExpr(expr.expr, state, scope))
                    "+" -> toDouble(evalExpr(expr.expr, state, scope))
                    "pre++", "post++", "pre--", "post--" -> {
                        val delta = if (expr.op.endsWith("++")) 1L else -1L
                        val current = evalExpr(expr.expr, state, scope)
                        val next = if (current is Double) current + delta else toLong(current) + delta
                        assignTarget(expr.expr, next, "=", state, scope)
                        if (expr.op.startsWith("post")) current else next
                    }
                    else -> null
                }
            }
            is Expr.Binary -> evalBinary(expr, state, scope)
            is Expr.Ternary -> {
                if (isTruthy(evalExpr(expr.cond, state, scope))) {
                    evalExpr(expr.thenExpr, state, scope)
                } else {
                    evalExpr(expr.elseExpr, state, scope)
                }
            }
            is Expr.Call -> evalCall(expr.name, expr.args, state, scope)
            is Expr.Isset -> expr.targets.all { evalExpr(it, state, scope) != null }
            is Expr.EmptyCheck -> !isTruthy(evalExpr(expr.target, state, scope))
            is Expr.Unset -> {
                for (t in expr.targets) {
                    when (t) {
                        is Expr.Var -> scope.remove(t.name)
                        is Expr.Index -> {
                            val arr = evalExpr(t.target, state, scope) as? PhpArray
                            val key = t.index?.let { evalExpr(it, state, scope) }
                            if (arr != null && key != null) {
                                arr.entries.remove(phpToString(key))
                            }
                        }
                        else -> Unit
                    }
                }
                state.syncSessionBack()
                null
            }
        }
    }

    private fun assignTarget(
        target: Expr,
        rhs: Any?,
        op: String,
        state: ExecState,
        scope: MutableMap<String, Any?>
    ): Any? {
        fun combine(cur: Any?): Any? = when (op) {
            "=" -> rhs
            ".=" -> phpToString(cur) + phpToString(rhs)
            "+=" -> addNums(cur, rhs)
            "-=" -> subNums(cur, rhs)
            "*=" -> mulNums(cur, rhs)
            "/=" -> divNums(cur, rhs)
            else -> rhs
        }

        val result = when (target) {
            is Expr.Var -> {
                val cur = lookupVar(target.name, state, scope)
                val v = combine(cur)
                if (isSuperglobal(target.name)) state.globals[target.name] = v else scope[target.name] = v
                v
            }
            is Expr.Index -> {
                val container = ensureArrayAt(target.target, state, scope)
                if (target.index == null) {
                    val v = combine(null)
                    container.append(v)
                    v
                } else {
                    val key = evalExpr(target.index, state, scope)
                    val cur = container.get(key)
                    val v = combine(cur)
                    container.set(key, v)
                    v
                }
            }
            else -> rhs
        }
        state.syncSessionBack()
        return result
    }

    private fun ensureArrayAt(expr: Expr, state: ExecState, scope: MutableMap<String, Any?>): PhpArray {
        return when (expr) {
            is Expr.Var -> {
                val existing = lookupVar(expr.name, state, scope)
                if (existing is PhpArray) existing else PhpArray().also {
                    if (isSuperglobal(expr.name)) state.globals[expr.name] = it else scope[expr.name] = it
                }
            }
            is Expr.Index -> {
                val parent = ensureArrayAt(expr.target, state, scope)
                val k = expr.index?.let { evalExpr(it, state, scope) }
                val child = if (k != null) parent.get(k) else null
                if (child is PhpArray) child else PhpArray().also {
                    if (k != null) parent.set(k, it) else parent.append(it)
                }
            }
            else -> PhpArray()
        }
    }

    private fun isSuperglobal(name: String): Boolean =
        name in setOf("_GET", "_POST", "_REQUEST", "_SERVER", "_SESSION", "GLOBALS")

    private fun lookupVar(name: String, state: ExecState, scope: MutableMap<String, Any?>): Any? {
        if (isSuperglobal(name)) return state.globals[name]
        return scope[name] ?: state.globals[name]
    }

    private fun evalBinary(expr: Expr.Binary, state: ExecState, scope: MutableMap<String, Any?>): Any? {
        when (expr.op) {
            "&&", "and" -> return isTruthy(evalExpr(expr.left, state, scope)) && isTruthy(evalExpr(expr.right, state, scope))
            "||", "or" -> return isTruthy(evalExpr(expr.left, state, scope)) || isTruthy(evalExpr(expr.right, state, scope))
            "??" -> return evalExpr(expr.left, state, scope) ?: evalExpr(expr.right, state, scope)
        }
        val l = evalExpr(expr.left, state, scope)
        val r = evalExpr(expr.right, state, scope)
        return when (expr.op) {
            "." -> phpToString(l) + phpToString(r)
            "+" -> addNums(l, r)
            "-" -> subNums(l, r)
            "*" -> mulNums(l, r)
            "/" -> divNums(l, r)
            "%" -> toLong(l) % toLong(r).coerceAtLeast(1)
            "==" -> phpEquals(l, r)
            "===" -> l == r
            "!=", "<>" -> !phpEquals(l, r)
            "!==" -> l != r
            "<" -> toDouble(l) < toDouble(r)
            "<=" -> toDouble(l) <= toDouble(r)
            ">" -> toDouble(l) > toDouble(r)
            ">=" -> toDouble(l) >= toDouble(r)
            else -> null
        }
    }

    private fun evalCall(
        name: String,
        args: List<Expr>,
        state: ExecState,
        scope: MutableMap<String, Any?>
    ): Any? {
        val evaluated = args.map { evalExpr(it, state, scope) }
        val fnName = name.lowercase()

        state.functions[fnName]?.let { decl ->
            val localScope = mutableMapOf<String, Any?>()
            decl.params.forEachIndexed { idx, param ->
                localScope[param.name] = if (idx < evaluated.size) {
                    evaluated[idx]
                } else {
                    param.defaultExpr?.let { evalExpr(it, state, localScope) }
                }
            }
            return try {
                execBlock(decl.body, state, localScope)
                null
            } catch (ret: ReturnSignal) {
                ret.value
            }
        }

        return when (fnName) {
            "session_start" -> {
                state.syncSessionBack()
                true
            }
            "header" -> {
                val raw = phpToString(evaluated.firstOrNull())
                val colon = raw.indexOf(':')
                if (colon > 0) {
                    val key = raw.substring(0, colon).trim()
                    val value = raw.substring(colon + 1).trim()
                    state.headers[key] = value
                }
                null
            }
            "http_response_code" -> {
                if (evaluated.isNotEmpty()) state.statusCode = toLong(evaluated[0]).toInt()
                state.statusCode.toLong()
            }
            "count", "sizeof" -> {
                val arr = evaluated.firstOrNull() as? PhpArray
                (arr?.entries?.size ?: 0).toLong()
            }
            "strlen" -> phpToString(evaluated.firstOrNull()).length.toLong()
            "strtolower" -> phpToString(evaluated.firstOrNull()).lowercase()
            "strtoupper" -> phpToString(evaluated.firstOrNull()).uppercase()
            "ucfirst" -> phpToString(evaluated.firstOrNull()).replaceFirstChar { it.uppercase() }
            "trim" -> phpToString(evaluated.firstOrNull()).trim()
            "ltrim" -> phpToString(evaluated.firstOrNull()).trimStart()
            "rtrim" -> phpToString(evaluated.firstOrNull()).trimEnd()
            "str_replace" -> {
                val search = phpToString(evaluated.getOrNull(0))
                val replace = phpToString(evaluated.getOrNull(1))
                val subject = phpToString(evaluated.getOrNull(2))
                subject.replace(search, replace)
            }
            "substr" -> {
                val str = phpToString(evaluated.getOrNull(0))
                val start = toLong(evaluated.getOrNull(1)).toInt().let {
                    if (it < 0) (str.length + it).coerceAtLeast(0) else it.coerceAtMost(str.length)
                }
                val lenArg = evaluated.getOrNull(2)?.let { toLong(it).toInt() }
                if (lenArg == null) str.substring(start) else {
                    val end = (start + lenArg).coerceIn(start, str.length)
                    str.substring(start, end)
                }
            }
            "strpos" -> {
                val hay = phpToString(evaluated.getOrNull(0))
                val needle = phpToString(evaluated.getOrNull(1))
                val idx = hay.indexOf(needle)
                if (idx >= 0) idx.toLong() else false
            }
            "explode" -> {
                val delim = phpToString(evaluated.getOrNull(0))
                val str = phpToString(evaluated.getOrNull(1))
                val arr = PhpArray()
                if (delim.isEmpty()) arr.append(str) else str.split(delim).forEach { arr.append(it) }
                arr
            }
            "implode", "join" -> {
                val glue = phpToString(evaluated.getOrNull(0))
                val arr = evaluated.getOrNull(1) as? PhpArray
                arr?.entries?.values?.joinToString(glue) { phpToString(it) } ?: ""
            }
            "in_array" -> {
                val needle = evaluated.getOrNull(0)
                val hay = evaluated.getOrNull(1) as? PhpArray ?: return false
                hay.entries.values.any { phpEquals(it, needle) }
            }
            "array_push" -> {
                val arr = evaluated.getOrNull(0) as? PhpArray ?: return 0L
                evaluated.drop(1).forEach { arr.append(it) }
                arr.entries.size.toLong()
            }
            "array_pop" -> {
                val arr = evaluated.getOrNull(0) as? PhpArray ?: return null
                val lastKey = arr.entries.keys.lastOrNull() ?: return null
                arr.entries.remove(lastKey)
            }
            "array_keys" -> {
                val arr = evaluated.getOrNull(0) as? PhpArray ?: return PhpArray()
                PhpArray().apply { arr.entries.keys.forEach { append(it.toLongOrNull() ?: it) } }
            }
            "array_values" -> {
                val arr = evaluated.getOrNull(0) as? PhpArray ?: return PhpArray()
                PhpArray().apply { arr.entries.values.forEach { append(it) } }
            }
            "array_merge" -> {
                val out = PhpArray()
                for (item in evaluated) {
                    val arr = item as? PhpArray ?: continue
                    for ((k, v) in arr.entries) {
                        if (k.toLongOrNull() != null) out.append(v) else out.set(k, v)
                    }
                }
                out
            }
            "htmlspecialchars" -> escapeHtml(phpToString(evaluated.firstOrNull()))
            "urlencode" -> URLEncoder.encode(phpToString(evaluated.firstOrNull()), "UTF-8")
            "urldecode" -> URLDecoder.decode(phpToString(evaluated.firstOrNull()), "UTF-8")
            "base64_encode" -> android.util.Base64.encodeToString(
                phpToString(evaluated.firstOrNull()).toByteArray(),
                android.util.Base64.NO_WRAP
            )
            "base64_decode" -> String(
                android.util.Base64.decode(phpToString(evaluated.firstOrNull()), android.util.Base64.DEFAULT)
            )
            "md5" -> digestHex("MD5", phpToString(evaluated.firstOrNull()))
            "sha1" -> digestHex("SHA-1", phpToString(evaluated.firstOrNull()))
            "json_encode" -> toJsonValue(evaluated.firstOrNull()).toString()
            "json_decode" -> parseJsonToPhp(phpToString(evaluated.firstOrNull()))
            "date" -> formatPhpDate(phpToString(evaluated.firstOrNull()), evaluated.getOrNull(1))
            "time" -> System.currentTimeMillis() / 1000L
            "rand", "mt_rand" -> {
                val min = toLong(evaluated.getOrNull(0)).toInt()
                val max = if (evaluated.size >= 2) toLong(evaluated[1]).toInt() else Int.MAX_VALUE - 1
                Random.nextInt(min, maxOf(min + 1, max + 1)).toLong()
            }
            "number_format" -> {
                val num = toDouble(evaluated.firstOrNull())
                val dec = toLong(evaluated.getOrNull(1)).toInt().coerceIn(0, 6)
                String.format(Locale.US, "%,.${dec}f", num)
            }
            "round" -> toDouble(evaluated.firstOrNull()).roundToLong().toDouble()
            "floor" -> floor(toDouble(evaluated.firstOrNull()))
            "ceil" -> ceil(toDouble(evaluated.firstOrNull()))
            "abs" -> abs(toDouble(evaluated.firstOrNull()))
            "min" -> evaluated.minOfOrNull { toDouble(it) } ?: 0.0
            "max" -> evaluated.maxOfOrNull { toDouble(it) } ?: 0.0
            "intval" -> toLong(evaluated.firstOrNull())
            "floatval" -> toDouble(evaluated.firstOrNull())
            "strval" -> phpToString(evaluated.firstOrNull())
            "is_array" -> evaluated.firstOrNull() is PhpArray
            "is_string" -> evaluated.firstOrNull() is String
            "is_numeric" -> {
                val v = evaluated.firstOrNull()
                v is Number || (v is String && v.toDoubleOrNull() != null)
            }
            "is_int" -> evaluated.firstOrNull() is Long || evaluated.firstOrNull() is Int
            "print_r", "var_dump" -> {
                val txt = toJsonValue(evaluated.firstOrNull()).toString()
                state.output.append(txt)
                true
            }
            "phpversion" -> "8.2.0-web2apk"
            else -> null
        }
    }

    private fun interpolateString(raw: String, state: ExecState, scope: MutableMap<String, Any?>): String {
        val sb = StringBuilder()
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    '$' -> sb.append('$')
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    else -> sb.append(raw[i + 1])
                }
                i += 2
                continue
            }
            if (c == '{' && i + 1 < raw.length && raw[i + 1] == '$') {
                val end = raw.indexOf('}', i + 2)
                if (end > i) {
                    val exprCode = raw.substring(i + 1, end)
                    val expr = Parser(Lexer(exprCode).tokenize()).parseExpression()
                    sb.append(phpToString(evalExpr(expr, state, scope)))
                    i = end + 1
                    continue
                }
            }
            if (c == '$' && i + 1 < raw.length && (raw[i + 1].isLetter() || raw[i + 1] == '_')) {
                var j = i + 1
                while (j < raw.length && (raw[j].isLetterOrDigit() || raw[j] == '_')) j++
                val varName = raw.substring(i + 1, j)
                sb.append(phpToString(lookupVar(varName, state, scope)))
                i = j
                continue
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun formatPhpDate(pattern: String, timestamp: Any?): String {
        val millis = if (timestamp != null) toLong(timestamp) * 1000L else System.currentTimeMillis()
        val javaPattern = buildString {
            for (ch in pattern) {
                when (ch) {
                    'Y' -> append("yyyy")
                    'y' -> append("yy")
                    'm' -> append("MM")
                    'n' -> append("M")
                    'M' -> append("MMM")
                    'F' -> append("MMMM")
                    'd' -> append("dd")
                    'j' -> append("d")
                    'D' -> append("EEE")
                    'l' -> append("EEEE")
                    'H' -> append("HH")
                    'h' -> append("hh")
                    'i' -> append("mm")
                    's' -> append("ss")
                    'A', 'a' -> append("a")
                    else -> append(ch)
                }
            }
        }
        return runCatching {
            SimpleDateFormat(javaPattern, Locale.US).format(Date(millis))
        }.getOrDefault(Date(millis).toString())
    }

    private fun toJsonValue(v: Any?): Any = when (v) {
        null -> JSONObject.NULL
        is Boolean, is Long, is Int, is Double, is String -> v
        is PhpArray -> {
            val isSeq = v.entries.keys.withIndex().all { (idx, key) -> key == idx.toString() }
            if (isSeq) {
                JSONArray().apply { v.entries.values.forEach { put(toJsonValue(it)) } }
            } else {
                JSONObject().apply { v.entries.forEach { (k, value) -> put(k, toJsonValue(value)) } }
            }
        }
        else -> v.toString()
    }

    private fun parseJsonToPhp(json: String): Any? {
        val trimmed = json.trim()
        return runCatching {
            when {
                trimmed.startsWith("{") -> jsonObjToPhp(JSONObject(trimmed))
                trimmed.startsWith("[") -> jsonArrToPhp(JSONArray(trimmed))
                else -> null
            }
        }.getOrNull()
    }

    private fun jsonObjToPhp(obj: JSONObject): PhpArray = PhpArray().apply {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            set(k, jsonAnyToPhp(obj.get(k)))
        }
    }

    private fun jsonArrToPhp(arr: JSONArray): PhpArray = PhpArray().apply {
        for (i in 0 until arr.length()) {
            append(jsonAnyToPhp(arr.get(i)))
        }
    }

    private fun jsonAnyToPhp(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject -> jsonObjToPhp(v)
        is JSONArray -> jsonArrToPhp(v)
        is Int -> v.toLong()
        else -> v
    }

    private fun digestHex(alg: String, text: String): String {
        val bytes = MessageDigest.getInstance(alg).digest(text.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun phpToString(v: Any?): String = when (v) {
        null -> ""
        is Boolean -> if (v) "1" else ""
        is Double -> if (v % 1.0 == 0.0) v.toLong().toString() else v.toString()
        is PhpArray -> "Array"
        else -> v.toString()
    }

    private fun isTruthy(v: Any?): Boolean = when (v) {
        null -> false
        is Boolean -> v
        is Long -> v != 0L
        is Int -> v != 0
        is Double -> v != 0.0
        is String -> v.isNotEmpty() && v != "0"
        is PhpArray -> v.entries.isNotEmpty()
        else -> true
    }

    private fun toLong(v: Any?): Long = when (v) {
        is Long -> v
        is Int -> v.toLong()
        is Double -> v.toLong()
        is Boolean -> if (v) 1L else 0L
        is String -> v.trim().toLongOrNull() ?: v.trim().toDoubleOrNull()?.toLong() ?: 0L
        else -> 0L
    }

    private fun toDouble(v: Any?): Double = when (v) {
        is Double -> v
        is Long -> v.toDouble()
        is Int -> v.toDouble()
        is Boolean -> if (v) 1.0 else 0.0
        is String -> v.trim().toDoubleOrNull() ?: 0.0
        else -> 0.0
    }

    private fun toNumber(v: Any?): Number = when (v) {
        is Long -> v
        is Double -> v
        is Int -> v.toLong()
        is String -> v.trim().toLongOrNull() ?: v.trim().toDoubleOrNull() ?: 0L
        else -> 0L
    }

    private fun addNums(a: Any?, b: Any?): Number =
        if (a is Double || b is Double || (a is String && a.contains('.')) || (b is String && b.contains('.'))) {
            toDouble(a) + toDouble(b)
        } else {
            toLong(a) + toLong(b)
        }

    private fun subNums(a: Any?, b: Any?): Number =
        if (a is Double || b is Double) toDouble(a) - toDouble(b) else toLong(a) - toLong(b)

    private fun mulNums(a: Any?, b: Any?): Number =
        if (a is Double || b is Double) toDouble(a) * toDouble(b) else toLong(a) * toLong(b)

    private fun divNums(a: Any?, b: Any?): Number {
        val denom = toDouble(b)
        return if (denom == 0.0) 0.0 else toDouble(a) / denom
    }

    private fun phpEquals(a: Any?, b: Any?): Boolean {
        if (a == b) return true
        if ((a is Number || (a is String && a.toDoubleOrNull() != null)) &&
            (b is Number || (b is String && b.toDoubleOrNull() != null))
        ) {
            return toDouble(a) == toDouble(b)
        }
        return phpToString(a) == phpToString(b)
    }

    // ---- Lexer & Parser ----
    private enum class TokType {
        IDENT, VAR, NUMBER, STRING_SINGLE, STRING_DOUBLE, OP, PUNCT, EOF
    }

    private data class Tok(val type: TokType, val text: String)

    private class Lexer(private val src: String) {
        fun tokenize(): List<Tok> {
            val out = mutableListOf<Tok>()
            var i = 0
            val n = src.length
            while (i < n) {
                val c = src[i]
                if (c.isWhitespace()) {
                    i++; continue
                }
                if (c == '/' && i + 1 < n && src[i + 1] == '/') {
                    while (i < n && src[i] != '\n') i++
                    continue
                }
                if (c == '#') {
                    while (i < n && src[i] != '\n') i++
                    continue
                }
                if (c == '/' && i + 1 < n && src[i + 1] == '*') {
                    val end = src.indexOf("*/", i + 2)
                    i = if (end >= 0) end + 2 else n
                    continue
                }
                if (c == '\'') {
                    i++
                    val sb = StringBuilder()
                    while (i < n && src[i] != '\'') {
                        if (src[i] == '\\' && i + 1 < n && (src[i + 1] == '\'' || src[i + 1] == '\\')) {
                            sb.append(src[i + 1]); i += 2
                        } else {
                            sb.append(src[i]); i++
                        }
                    }
                    if (i < n) i++
                    out.add(Tok(TokType.STRING_SINGLE, sb.toString()))
                    continue
                }
                if (c == '"') {
                    i++
                    val sb = StringBuilder()
                    while (i < n && src[i] != '"') {
                        if (src[i] == '\\' && i + 1 < n) {
                            sb.append(src[i]).append(src[i + 1]); i += 2
                        } else {
                            sb.append(src[i]); i++
                        }
                    }
                    if (i < n) i++
                    out.add(Tok(TokType.STRING_DOUBLE, sb.toString()))
                    continue
                }
                if (c == '$') {
                    var j = i + 1
                    while (j < n && (src[j].isLetterOrDigit() || src[j] == '_')) j++
                    out.add(Tok(TokType.VAR, src.substring(i + 1, j)))
                    i = j
                    continue
                }
                if (c.isDigit()) {
                    var j = i
                    while (j < n && (src[j].isDigit() || src[j] == '.')) j++
                    out.add(Tok(TokType.NUMBER, src.substring(i, j)))
                    i = j
                    continue
                }
                if (c.isLetter() || c == '_') {
                    var j = i
                    while (j < n && (src[j].isLetterOrDigit() || src[j] == '_')) j++
                    out.add(Tok(TokType.IDENT, src.substring(i, j)))
                    i = j
                    continue
                }
                val three = if (i + 3 <= n) src.substring(i, i + 3) else ""
                if (three == "===" || three == "!==") {
                    out.add(Tok(TokType.OP, three)); i += 3; continue
                }
                val two = if (i + 2 <= n) src.substring(i, i + 2) else ""
                if (two in setOf("==", "!=", "<=", ">=", "&&", "||", "++", "--", "+=", "-=", "*=", "/=", ".=", "=>", "??", "<>")) {
                    out.add(Tok(TokType.OP, two)); i += 2; continue
                }
                if (c in setOf(';', ',', '(', ')', '{', '}', '[', ']', ':', '?')) {
                    out.add(Tok(TokType.PUNCT, c.toString())); i++; continue
                }
                out.add(Tok(TokType.OP, c.toString())); i++
            }
            out.add(Tok(TokType.EOF, ""))
            return out
        }
    }

    private data class FuncParam(val name: String, val defaultExpr: Expr?)
    private data class FuncDecl(val name: String, val params: List<FuncParam>, val body: List<Stmt>)
    private data class SwitchCase(val value: Expr?, val body: List<Stmt>)

    private sealed interface Stmt {
        data object Empty : Stmt
        data class ExprStmt(val expr: Expr) : Stmt
        data class Echo(val exprs: List<Expr>) : Stmt
        data class Block(val stmts: List<Stmt>) : Stmt
        data class If(val cond: Expr, val thenBranch: Stmt, val elseIfs: List<Pair<Expr, Stmt>>, val elseBranch: Stmt?) : Stmt
        data class While(val cond: Expr, val body: Stmt) : Stmt
        data class For(val init: Expr?, val cond: Expr?, val step: Expr?, val body: Stmt) : Stmt
        data class Foreach(val iterable: Expr, val keyVar: String?, val valVar: String, val body: Stmt) : Stmt
        data class Switch(val subject: Expr, val cases: List<SwitchCase>) : Stmt
        data object Break : Stmt
        data object Continue : Stmt
        data class Return(val expr: Expr?) : Stmt
        data class FuncDef(val decl: FuncDecl) : Stmt
        data class Global(val vars: List<String>) : Stmt
        data class Include(val path: Expr, val required: Boolean, val once: Boolean) : Stmt
    }

    private sealed interface Expr {
        data class Literal(val value: Any?) : Expr
        data class InterpolatedString(val raw: String) : Expr
        data class Var(val name: String) : Expr
        data class ArrayLiteral(val items: List<Pair<Expr?, Expr>>) : Expr
        data class Index(val target: Expr, val index: Expr?) : Expr
        data class Assign(val target: Expr, val op: String, val value: Expr) : Expr
        data class Unary(val op: String, val expr: Expr) : Expr
        data class Binary(val left: Expr, val op: String, val right: Expr) : Expr
        data class Ternary(val cond: Expr, val thenExpr: Expr, val elseExpr: Expr) : Expr
        data class Call(val name: String, val args: List<Expr>) : Expr
        data class Isset(val targets: List<Expr>) : Expr
        data class EmptyCheck(val target: Expr) : Expr
        data class Unset(val targets: List<Expr>) : Expr
    }

    private class Parser(private val toks: List<Tok>) {
        private var pos = 0
        private fun peek(): Tok = toks.getOrElse(pos) { Tok(TokType.EOF, "") }
        private fun next(): Tok = toks.getOrElse(pos++) { Tok(TokType.EOF, "") }
        private fun match(type: TokType, text: String): Boolean {
            val t = peek()
            if (t.type == type && t.text.equals(text, ignoreCase = type == TokType.IDENT)) {
                pos++; return true
            }
            return false
        }
        private fun expect(text: String) {
            if (peek().text == text) pos++
        }

        fun parseProgram(): List<Stmt> {
            val out = mutableListOf<Stmt>()
            while (peek().type != TokType.EOF) {
                out.add(parseStmt())
            }
            return out
        }

        private fun parseStmt(): Stmt {
            val t = peek()
            if (t.type == TokType.PUNCT && t.text == ";") {
                next(); return Stmt.Empty
            }
            if (t.type == TokType.PUNCT && t.text == "{") {
                next()
                val body = mutableListOf<Stmt>()
                while (peek().type != TokType.EOF && peek().text != "}") {
                    body.add(parseStmt())
                }
                expect("}")
                return Stmt.Block(body)
            }
            if (t.type == TokType.IDENT) {
                when (t.text.lowercase()) {
                    "echo", "print" -> {
                        next()
                        val list = mutableListOf(parseExpression())
                        while (match(TokType.PUNCT, ",")) list.add(parseExpression())
                        match(TokType.PUNCT, ";")
                        return Stmt.Echo(list)
                    }
                    "if" -> return parseIf()
                    "while" -> {
                        next(); expect("("); val cond = parseExpression(); expect(")")
                        return Stmt.While(cond, parseStmt())
                    }
                    "for" -> return parseFor()
                    "foreach" -> return parseForeach()
                    "switch" -> return parseSwitch()
                    "break" -> { next(); match(TokType.PUNCT, ";"); return Stmt.Break }
                    "continue" -> { next(); match(TokType.PUNCT, ";"); return Stmt.Continue }
                    "return" -> {
                        next()
                        val expr = if (peek().text == ";") null else parseExpression()
                        match(TokType.PUNCT, ";")
                        return Stmt.Return(expr)
                    }
                    "function" -> return parseFuncDef()
                    "global" -> {
                        next()
                        val vars = mutableListOf<String>()
                        while (peek().type == TokType.VAR) {
                            vars.add(next().text)
                            if (!match(TokType.PUNCT, ",")) break
                        }
                        match(TokType.PUNCT, ";")
                        return Stmt.Global(vars)
                    }
                    "include", "require", "include_once", "require_once" -> {
                        val kw = next().text.lowercase()
                        val hasParen = match(TokType.PUNCT, "(")
                        val expr = parseExpression()
                        if (hasParen) expect(")")
                        match(TokType.PUNCT, ";")
                        return Stmt.Include(expr, required = kw.startsWith("require"), once = kw.endsWith("_once"))
                    }
                }
            }
            val expr = parseExpression()
            match(TokType.PUNCT, ";")
            return Stmt.ExprStmt(expr)
        }

        private fun parseIf(): Stmt.If {
            next(); expect("("); val cond = parseExpression(); expect(")")
            val thenBranch = parseStmt()
            val elseIfs = mutableListOf<Pair<Expr, Stmt>>()
            while (match(TokType.IDENT, "elseif")) {
                expect("("); val ec = parseExpression(); expect(")")
                elseIfs.add(ec to parseStmt())
            }
            var elseBranch: Stmt? = null
            if (match(TokType.IDENT, "else")) {
                elseBranch = parseStmt()
            }
            return Stmt.If(cond, thenBranch, elseIfs, elseBranch)
        }

        private fun parseFor(): Stmt.For {
            next(); expect("(")
            val init = if (peek().text == ";") null else parseExpression()
            expect(";")
            val cond = if (peek().text == ";") null else parseExpression()
            expect(";")
            val step = if (peek().text == ")") null else parseExpression()
            expect(")")
            return Stmt.For(init, cond, step, parseStmt())
        }

        private fun parseForeach(): Stmt.Foreach {
            next(); expect("(")
            val iter = parseExpression()
            match(TokType.IDENT, "as")
            val firstVar = next().text
            var keyVar: String? = null
            var valVar = firstVar
            if (match(TokType.OP, "=>")) {
                keyVar = firstVar
                valVar = next().text
            }
            expect(")")
            return Stmt.Foreach(iter, keyVar, valVar, parseStmt())
        }

        private fun parseSwitch(): Stmt.Switch {
            next(); expect("("); val subj = parseExpression(); expect(")")
            expect("{")
            val cases = mutableListOf<SwitchCase>()
            while (peek().type != TokType.EOF && peek().text != "}") {
                val isDefault = match(TokType.IDENT, "default")
                val caseVal = if (!isDefault) {
                    match(TokType.IDENT, "case"); parseExpression()
                } else null
                expect(":")
                val body = mutableListOf<Stmt>()
                while (peek().type != TokType.EOF &&
                    peek().text != "}" &&
                    !(peek().type == TokType.IDENT && (peek().text.equals("case", true) || peek().text.equals("default", true)))
                ) {
                    body.add(parseStmt())
                }
                cases.add(SwitchCase(caseVal, body))
            }
            expect("}")
            return Stmt.Switch(subj, cases)
        }

        private fun parseFuncDef(): Stmt.FuncDef {
            next()
            val name = next().text
            expect("(")
            val params = mutableListOf<FuncParam>()
            while (peek().type != TokType.EOF && peek().text != ")") {
                val pName = next().text
                val def = if (match(TokType.OP, "=")) parseExpression() else null
                params.add(FuncParam(pName, def))
                if (!match(TokType.PUNCT, ",")) break
            }
            expect(")")
            expect("{")
            val body = mutableListOf<Stmt>()
            while (peek().type != TokType.EOF && peek().text != "}") {
                body.add(parseStmt())
            }
            expect("}")
            return Stmt.FuncDef(FuncDecl(name, params, body))
        }

        fun parseExpression(): Expr = parseAssign()

        private fun parseAssign(): Expr {
            val left = parseTernary()
            val t = peek()
            if (t.type == TokType.OP && t.text in setOf("=", ".=", "+=", "-=", "*=", "/=")) {
                next()
                val right = parseAssign()
                return Expr.Assign(left, t.text, right)
            }
            return left
        }

        private fun parseTernary(): Expr {
            var expr = parseNullCoalesce()
            if (match(TokType.PUNCT, "?")) {
                val tBranch = parseExpression()
                expect(":")
                val fBranch = parseExpression()
                expr = Expr.Ternary(expr, tBranch, fBranch)
            }
            return expr
        }

        private fun parseNullCoalesce(): Expr {
            var expr = parseOr()
            while (match(TokType.OP, "??")) {
                expr = Expr.Binary(expr, "??", parseOr())
            }
            return expr
        }

        private fun parseOr(): Expr {
            var expr = parseAnd()
            while (match(TokType.OP, "||") || match(TokType.IDENT, "or")) {
                expr = Expr.Binary(expr, "||", parseAnd())
            }
            return expr
        }

        private fun parseAnd(): Expr {
            var expr = parseEquality()
            while (match(TokType.OP, "&&") || match(TokType.IDENT, "and")) {
                expr = Expr.Binary(expr, "&&", parseEquality())
            }
            return expr
        }

        private fun parseEquality(): Expr {
            var expr = parseComparison()
            while (peek().type == TokType.OP && peek().text in setOf("==", "===", "!=", "!==", "<>")) {
                val op = next().text
                expr = Expr.Binary(expr, op, parseComparison())
            }
            return expr
        }

        private fun parseComparison(): Expr {
            var expr = parseAdditive()
            while (peek().type == TokType.OP && peek().text in setOf("<", "<=", ">", ">=")) {
                val op = next().text
                expr = Expr.Binary(expr, op, parseAdditive())
            }
            return expr
        }

        private fun parseAdditive(): Expr {
            var expr = parseMultiplicative()
            while (peek().type == TokType.OP && peek().text in setOf("+", "-", ".")) {
                val op = next().text
                expr = Expr.Binary(expr, op, parseMultiplicative())
            }
            return expr
        }

        private fun parseMultiplicative(): Expr {
            var expr = parseUnary()
            while (peek().type == TokType.OP && peek().text in setOf("*", "/", "%")) {
                val op = next().text
                expr = Expr.Binary(expr, op, parseUnary())
            }
            return expr
        }

        private fun parseUnary(): Expr {
            val t = peek()
            if (t.type == TokType.OP && t.text in setOf("!", "-", "+")) {
                next(); return Expr.Unary(t.text, parseUnary())
            }
            if (t.type == TokType.OP && (t.text == "++" || t.text == "--")) {
                next(); return Expr.Unary("pre${t.text}", parseUnary())
            }
            return parsePostfix()
        }

        private fun parsePostfix(): Expr {
            var expr = parsePrimary()
            while (true) {
                if (match(TokType.PUNCT, "[")) {
                    val idx = if (peek().text == "]") null else parseExpression()
                    expect("]")
                    expr = Expr.Index(expr, idx)
                } else if (peek().type == TokType.OP && (peek().text == "++" || peek().text == "--")) {
                    val op = next().text
                    expr = Expr.Unary("post$op", expr)
                } else {
                    break
                }
            }
            return expr
        }

        private fun parsePrimary(): Expr {
            val t = next()
            return when (t.type) {
                TokType.NUMBER -> {
                    val v: Any = if (t.text.contains('.')) t.text.toDoubleOrNull() ?: 0.0 else t.text.toLongOrNull() ?: 0L
                    Expr.Literal(v)
                }
                TokType.STRING_SINGLE -> Expr.Literal(t.text)
                TokType.STRING_DOUBLE -> Expr.InterpolatedString(t.text)
                TokType.VAR -> Expr.Var(t.text)
                TokType.PUNCT -> when (t.text) {
                    "(" -> {
                        val inner = parseExpression()
                        expect(")")
                        inner
                    }
                    "[" -> parseArrayItems("]")
                    else -> Expr.Literal(null)
                }
                TokType.IDENT -> when (t.text.lowercase()) {
                    "true" -> Expr.Literal(true)
                    "false" -> Expr.Literal(false)
                    "null" -> Expr.Literal(null)
                    "array" -> {
                        expect("(")
                        parseArrayItems(")")
                    }
                    "isset" -> {
                        expect("(")
                        val list = mutableListOf(parseExpression())
                        while (match(TokType.PUNCT, ",")) list.add(parseExpression())
                        expect(")")
                        Expr.Isset(list)
                    }
                    "empty" -> {
                        expect("(")
                        val target = parseExpression()
                        expect(")")
                        Expr.EmptyCheck(target)
                    }
                    "unset" -> {
                        expect("(")
                        val list = mutableListOf(parseExpression())
                        while (match(TokType.PUNCT, ",")) list.add(parseExpression())
                        expect(")")
                        Expr.Unset(list)
                    }
                    else -> {
                        if (match(TokType.PUNCT, "(")) {
                            val args = mutableListOf<Expr>()
                            if (peek().text != ")") {
                                args.add(parseExpression())
                                while (match(TokType.PUNCT, ",")) args.add(parseExpression())
                            }
                            expect(")")
                            Expr.Call(t.text, args)
                        } else {
                            Expr.Literal(t.text)
                        }
                    }
                }
                else -> Expr.Literal(null)
            }
        }

        private fun parseArrayItems(closing: String): Expr.ArrayLiteral {
            val items = mutableListOf<Pair<Expr?, Expr>>()
            while (peek().type != TokType.EOF && peek().text != closing) {
                val first = parseExpression()
                if (match(TokType.OP, "=>")) {
                    val value = parseExpression()
                    items.add(first to value)
                } else {
                    items.add(null to first)
                }
                if (!match(TokType.PUNCT, ",")) break
            }
            expect(closing)
            return Expr.ArrayLiteral(items)
        }
    }
}
