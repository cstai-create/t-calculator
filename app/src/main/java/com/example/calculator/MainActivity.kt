package com.example.calculator

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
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
            listOf("标准", "复利", "科学", "汇率").forEachIndexed { idx, name ->
                Tab(selected = tab == idx, onClick = { tab = idx }, text = { Text(name) })
            }
        }
        when (tab) {
            0 -> StdCalc()
            1 -> CompoundCalc()
            2 -> SciCalc()
            3 -> ExchangeTab()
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

/* ---------------- 汇率转换 ---------------- */
private val COMMON_CCYS = listOf(
    "CNY","HKD","MOP","USD","EUR","GBP","JPY","KRW","TWD",
    "SGD","MYR","THB","AUD","CAD","NZD","CHF","INR","PHP"
)

private object FxStore {
    private const val SP = "fx_cache"

    fun save(ctx: Context, base: String, date: String, rates: Map<String, Double>) {
        val o = JSONObject()
        rates.forEach { (k, v) -> o.put(k, v) }
        ctx.getSharedPreferences(SP, Context.MODE_PRIVATE).edit()
            .putString("base", base).putString("date", date).putString("rates", o.toString()).apply()
    }

    fun load(ctx: Context, base: String): Pair<Map<String, Double>, String>? {
        val sp = ctx.getSharedPreferences(SP, Context.MODE_PRIVATE)
        if (sp.getString("base", "") != base) return null
        val date = sp.getString("date", "") ?: return null
        val js = sp.getString("rates", "") ?: return null
        return try {
            val o = JSONObject(js); val m = mutableMapOf<String, Double>()
            for (k in o.keys()) m[k] = o.getDouble(k)
            Pair(m, date)
        } catch (e: Exception) { null }
    }
}

private fun fetchRates(base: String): Pair<Map<String, Double>, String>? {
    var conn: HttpURLConnection? = null
    return try {
        conn = URL("https://open.er-api.com/v6/latest/$base").openConnection() as HttpURLConnection
        conn.connectTimeout = 12000; conn.readTimeout = 12000
        if (conn.responseCode != 200) null
        else {
            val body = conn.inputStream.bufferedReader().readText()
            val obj = JSONObject(body)
            if (obj.getString("result") != "success") null
            else {
                val ts = obj.optLong("time_last_update_unix", 0L) * 1000
                val date = if (ts > 0)
                    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ts))
                else "未知时间"
                val ro = obj.getJSONObject("rates")
                val m = mutableMapOf<String, Double>()
                for (k in ro.keys()) m[k] = ro.getDouble(k)
                Pair(m, date)
            }
        }
    } catch (e: Exception) { null } finally { conn?.disconnect() }
}

@Composable private fun CcyPicker(label: String, selected: String,
    options: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, shape = RoundedCornerShape(12.dp)) {
            Text("$selected $label", fontSize = 16.sp)
            Spacer(Modifier.width(4.dp))
            Text("▾", fontSize = 12.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { c ->
                DropdownMenuItem(text = { Text(c) }, onClick = { onSelect(c); expanded = false })
            }
        }
    }
}

@Composable private fun ExchangeTab() {
    val ctx = LocalContext.current
    var amount by remember { mutableStateOf("100") }
    var from by remember { mutableStateOf("HKD") }
    var to by remember { mutableStateOf("CNY") }
    var rates by remember { mutableStateOf<Map<String, Double>?>(null) }
    var updated by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("正在获取汇率…") }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        hint = "正在获取汇率…"
        val cached = withContext(Dispatchers.IO) { FxStore.load(ctx, from) }
        if (cached != null) { rates = cached.first; updated = cached.second; hint = "" }
        val net = withContext(Dispatchers.IO) { fetchRates(from) }
        if (net != null) {
            FxStore.save(ctx, from, net.second, net.first)
            rates = net.first; updated = net.second; hint = ""
        } else if (cached == null) {
            hint = "无法连接汇率服务，请联网后点下方刷新"
        } else {
            hint = "网络不可用，显示的是上次缓存"
        }
    }

    LaunchedEffect(from) { load() }

    val amt = amount.toDoubleOrNull()
    val rate = rates?.get(to)
    val resultText = when {
        rates == null -> hint
        amt == null -> ""
        rate == null -> "该货币暂不支持"
        else -> money(amt * rate)
    }
    val options = (COMMON_CCYS + from + to).distinct()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        // 从货币卡片
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { v ->
                        val f = v.filter { it.isDigit() || it == '.' }
                        val clean = if (f.count { it == '.' } > 1)
                            f.substring(0, f.indexOf('.', f.indexOf('.') + 1)) else f
                        amount = clean
                    },
                    label = { Text("金额") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                CcyPicker("", from, options) { from = it }
            }
        }

        // 中间：汇率信息 + 互换
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            val pairLine = rates?.get(to)?.let { "1 $from ≈ ${String.format(Locale.US, "%.4f", it)} $to" } ?: hint
            Text(pairLine, fontSize = 14.sp, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.weight(1f).padding(end = 8.dp))
            Button(onClick = { val t = from; from = to; to = t },
                shape = RoundedCornerShape(12.dp)) { Text("⇅ 互换", fontSize = 15.sp) }
        }

        // 到货币卡片（结果）
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Row(Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(
                    resultText.ifEmpty { "—" },
                    fontSize = 34.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                CcyPicker("", to, options) { to = it }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (updated.isEmpty()) "" else "汇率更新：$updated",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
            TextButton(onClick = { scope.launch { load() } }) { Text("刷新") }
        }
        Text("数据来自 open.er-api.com，每小时更新，仅供参考，交易以银行牌价为准。",
            fontSize = 11.sp, color = MaterialTheme.colorScheme.outline)
    }
}
