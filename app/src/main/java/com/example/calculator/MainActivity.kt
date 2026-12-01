package com.example.calculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { CalcApp() } } }
    }
}

object Eval {
    private sealed class Tok {
        data class Num(val v: Double) : Tok()
        data class Op(val c: Char) : Tok()
        data class Fn(val n: String) : Tok()
        data class Con(val n: String) : Tok()
        object LP : Tok(); object RP : Tok()
        object Fact : Tok(); object Percent : Tok()
    }

    private fun lex(s: String): List<Tok> {
        val t = mutableListOf<Tok>(); var i = 0
        while (i < s.length) {
            when (val c = s[i]) {
                ' ', ',' -> i++
                in '0'..'9', '.' -> {
                    var j = i; while (j < s.length && (s[j].isDigit() || s[j] == '.')) j++
                    t += Tok.Num(s.substring(i, j).toDouble()); i = j
                }
                '+','-','*','/','^' -> { t += Tok.Op(c); i++ }
                '(' -> { t += Tok.LP; i++ } ; ')' -> { t += Tok.RP; i++ }
                '!' -> { t += Tok.Fact; i++ } ; '%' -> { t += Tok.Percent; i++ }
                else -> {
                    var j = i; while (j < s.length && s[j].isLetter()) j++
                    val w = s.substring(i, j)
                    when (w.lowercase()) {
                        "pi" -> t += Tok.Con("pi"); "e" -> t += Tok.Con("e")
                        else -> t += Tok.Fn(w.lowercase())
                    }; i = j
                }
            }
        }
        return t
    }

    private class P(val toks: List<Tok>, val rad: Boolean) {
        var i = 0
        fun peek(): Tok? = toks.getOrNull(i)
        fun prec(o: Tok.Op) = when (o.c) { '+','-' -> 1; '*','/' -> 2; '^' -> 4; else -> 0 }
        fun expr(min: Int): Double {
            var l = unary()
            while (true) {
                val tk = peek()
                if (tk is Tok.Op && prec(tk) >= min) {
                    i++
                    val r = expr(if (tk.c == '^') prec(tk) else prec(tk) + 1)
                    l = when (tk.c) {
                        '+' -> l + r; '-' -> l - r; '*' -> l * r; '/' -> l / r
                        else -> l.pow(r)
                    }
                } else return l
            }
        }
        fun unary(): Double {
            return when (val tk = peek()) {
                is Tok.Op -> when (tk.c) {
                    '-' -> { i++; -unary() } ; '+' -> { i++; unary() }
                    else -> throw IllegalArgumentException("misplaced ${tk.c}")
                }
                else -> postfix(primary())
            }
        }
        fun postfix(v: Double): Double {
            var x = v
            while (true) when (peek()) {
                is Tok.Fact -> { i++; x = fact(x) }
                is Tok.Percent -> { i++; x = x / 100.0 }
                else -> return x
            }
        }
        fun primary(): Double = when (val tk = peek()) {
            is Tok.Num -> { i++; tk.v }
            is Tok.Con -> { i++; if (tk.n == "pi") PI else E }
            is Tok.Fn -> {
                i++; if (peek() !is Tok.LP) throw IllegalArgumentException("need (")
                i++; val a = expr(0); if (peek() !is Tok.RP) throw IllegalArgumentException("need )"); i++
                applyFn(tk.n, a, rad)
            }
            is Tok.LP -> { i++; val v = expr(0); if (peek() !is Tok.RP) throw IllegalArgumentException("need )"); i++; v }
            else -> throw IllegalArgumentException("bad token")
        }
    }

    private fun applyFn(n: String, a: Double, rad: Boolean): Double {
        val d = if (rad) a else Math.toRadians(a)
        return when (n) {
            "sin" -> sin(d); "cos" -> cos(d); "tan" -> tan(d)
            "asin" -> { val v = asin(a); if (rad) v else Math.toDegrees(v) }
            "acos" -> { val v = acos(a); if (rad) v else Math.toDegrees(v) }
            "atan" -> { val v = atan(a); if (rad) v else Math.toDegrees(v) }
            "ln" -> ln(a); "log" -> log10(a); "sqrt" -> sqrt(a); "abs" -> abs(a); "exp" -> exp(a)
            else -> throw IllegalArgumentException("fn $n")
        }
    }

    private fun fact(x: Double): Double {
        if (x < 0 || x != floor(x) || x > 170) throw IllegalArgumentException("bad !")
        var r = 1.0; var k = 2; while (k <= x.toInt()) { r *= k; k++ }; return r
    }

    fun eval(src: String, rad: Boolean): Double {
        val toks = lex(src.replace("×", "*").replace("÷", "/").replace("−", "-"))
        if (toks.isEmpty()) throw IllegalArgumentException("empty")
        return P(toks, rad).expr(0)
    }
}

private fun fmt(v: Double): String = when {
    v.isNaN() || v.isInfinite() -> "错误"
    abs(v) >= 1e15 -> String.format(Locale.US, "%.6e", v)
    abs(v - v.toLong()) < 1e-9 && abs(v) < 1e12 -> v.toLong().toString()
    else -> String.format(Locale.US, "%.10f", v).trimEnd('0').trimEnd('.')
}
private fun money(v: Double) = String.format(Locale.US, "%,.2f", v)
private fun pretty(s: String) = s.replace("*", "×").replace("/", "÷").replace("-", "−")

@Composable fun CalcApp() {
    var tab by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TabRow(selectedTabIndex = tab) {
            listOf("标准", "复利", "科学").forEachIndexed { idx, name ->
                Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(name) })
            }
        }
        when (tab) {
            0 -> StdCalc()
            1 -> CompoundCalc()
            2 -> SciCalc()
        }
    }
}

@Composable private fun Display(expr: String, res: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.End) {
        Text(pretty(expr), fontSize = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.horizontalScroll(rememberScrollState()))
        Text(res, fontSize = 40.sp, color = MaterialTheme.colorScheme.primary,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.horizontalScroll(rememberScrollState()))
    }
}

@Composable private fun Key(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = container,
        modifier = modifier.padding(3.dp)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(label, fontSize = 20.sp, color = content, maxLines = 1)
        }
    }
}

@Composable private fun CalcKeyboard(modifier: Modifier = Modifier, rows: List<List<String>>,
    onKey: (String) -> Unit, equalHandler: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(8.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                row.forEach { k ->
                    Key(k, onClick = { if (k == "=") equalHandler() else onKey(k) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        container = when (k) {
                            "=" -> MaterialTheme.colorScheme.primary
                            "C", "⌫", "±" -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        content = when (k) {
                            "=" -> MaterialTheme.colorScheme.onPrimary
                            "C", "⌫", "±" -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        })
                }
            }
        }
    }
}

@Composable private fun StdCalc() {
    var expr by remember { mutableStateOf("") }
    var res by remember { mutableStateOf("") }
    fun recompute() { res = runCatching { fmt(Eval.eval(expr, true)) }.getOrDefault("") }
    Column(Modifier.fillMaxSize()) {
        Display(expr, res)
        CalcKeyboard(Modifier.weight(1f),
            rows = listOf(
                listOf("C", "⌫", "%", "÷"), listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "−"), listOf("1", "2", "3", "+"),
                listOf("±", "0", ".", "=")
            ),
            onKey = { k ->
                when (k) {
                    "C" -> { expr = ""; res = "" }
                    "⌫" -> { expr = expr.dropLast(1); recompute() }
                    "±" -> { expr += "(-"; recompute() }
                    else -> { expr += k; recompute() }
                }
            },
            equalHandler = {
                runCatching { expr = fmt(Eval.eval(expr, true)); res = "" }.onFailure { res = "错误" }
            }
        )
    }
}

@Composable private fun SciCalc() {
    var expr by remember { mutableStateOf("") }
    var res by remember { mutableStateOf("") }
    var rad by remember { mutableStateOf(true) }
    fun recompute() { res = runCatching { fmt(Eval.eval(expr, rad)) }.getOrDefault("") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (rad) "弧度" else "角度")
            Switch(checked = rad, onCheckedChange = { rad = it; recompute() })
        }
        Display(expr, res)
        CalcKeyboard(Modifier.weight(1f),
            rows = listOf(
                listOf("C", "⌫", "(", ")"), listOf("sin", "cos", "tan", "÷"),
                listOf("ln", "log", "sqrt", "×"), listOf("^", "!", "%", "−"),
                listOf("7", "8", "9", "+"), listOf("4", "5", "6", "π"),
                listOf("1", "2", "3", "e"), listOf("±", "0", ".", "=")
            ),
            onKey = { k ->
                when (k) {
                    "C" -> { expr = ""; res = "" }
                    "⌫" -> { expr = expr.dropLast(1); recompute() }
                    "±" -> { expr += "(-"; recompute() }
                    "π" -> { expr += "pi"; recompute() }
                    else -> { expr += k; recompute() }
                }
            },
            equalHandler = {
                runCatching { expr = fmt(Eval.eval(expr, rad)); res = "" }.onFailure { res = "错误" }
            }
        )
    }
}

@Composable private fun CompoundCalc() {
    var p by remember { mutableStateOf("10000") }
    var r by remember { mutableStateOf("3.5") }
    var y by remember { mutableStateOf("10") }
    var n by remember { mutableStateOf("12") }
    var a by remember { mutableStateOf("0") }
    var out by remember { mutableStateOf("点击“计算”查看结果") }

    @Composable fun field(label: String, value: String, onChange: (String) -> Unit) {
        OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        field("本金（元）", p) { p = it.filter(Char::isDigit).ifEmpty { "0" } }
        field("年利率（%）", r) { r = it.filter { c -> c.isDigit() || c == '.' }.ifEmpty { "0" } }
        field("年限", y) { y = it.filter(Char::isDigit).ifEmpty { "0" } }
        field("每年复利次数（月=12，季=4）", n) { n = it.filter(Char::isDigit).ifEmpty { "1" } }
        field("每期追加投入（元，可0）", a) { a = it.filter(Char::isDigit).ifEmpty { "0" } }

        Button(onClick = {
            out = runCatching {
                val P = p.toDouble(); val rate = r.toDouble() / 100.0
                val yrs = y.toDouble(); val times = n.toDouble().coerceAtLeast(1.0)
                val add = a.toDouble(); val m = times * yrs; val i = rate / times
                val fvP = P * (1 + i).pow(m)
                val fvA = if (i == 0.0) add * m else add * ((1 + i).pow(m) - 1) / i
                val fv = fvP + fvA; val invested = P + add * m; val interest = fv - invested
                "复利期数：${"%.0f".format(m)} 期\n期末终值：${money(fv)} 元\n累计投入：${money(invested)} 元\n累计利息：${money(interest)} 元"
            }.getOrElse { "输入有误，请检查数字" }
        }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text("计算") }

        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
            Text(out, Modifier.padding(16.dp), fontSize = 18.sp, lineHeight = 26.sp)
        }
        Spacer(Modifier.height(16.dp))
        Text("公式：终值 = 本金·(1+r/n)^(n·t) + 每期追加·[((1+r/n)^(n·t)−1)/(r/n)]（期末投入）",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
    }
}
