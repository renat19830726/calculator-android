package com.renat.calculator

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var display: TextView
    private lateinit var preview: TextView
    private val expression = StringBuilder()
    private var justEvaluated = false
    private var fetchingTemp = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.parseColor("#0C0E13")
        window.navigationBarColor = Color.parseColor("#0C0E13")

        display = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 46f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setSingleLine()
            setHorizontallyScrolling(true)
            text = "0"
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }

        preview = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(Color.parseColor("#9AA3B5"))
            gravity = Gravity.END
            text = ""
            visibility = View.GONE
            setPadding(dp(24), 0, dp(24), dp(10))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                orientation = GradientDrawable.Orientation.TL_BR
                colors = intArrayOf(Color.parseColor("#171A22"), Color.parseColor("#0C0E13"))
            }
            setPadding(dp(12), 0, dp(12), dp(18))
        }

        val charRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(
            charRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)).apply {
                topMargin = dp(8)
            }
        )
        val charButton = Button(this).apply {
            text = "中文 · иероглиф"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    colors = intArrayOf(Color.parseColor("#E63946"), Color.parseColor("#A61B12"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#F4A08C"))
                },
                null
            )
        }
        charButton.setOnClickListener { showRandomCharacter() }
        charRow.addView(
            charButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )

        root.addView(
            display,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1.3f)
        )
        root.addView(
            preview,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.END }
        )

        val rows = listOf(
            listOf("C", "(", ")", "\u00F7"),
            listOf("7", "8", "9", "\u00D7"),
            listOf("4", "5", "6", "\u2212"),
            listOf("1", "2", "3", "+"),
            listOf(".", "0", "\u232B", "=")
        )

        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            root.addView(
                rowLayout,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
            for (key in row) {
                val button = makeKey(key)
                button.setOnClickListener { onKey(key) }
                rowLayout.addView(
                    button,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(dp(7), dp(7), dp(7), dp(7))
                    }
                )
            }
        }

        val tempRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(
            tempRow,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(60)).apply {
                topMargin = dp(4)
            }
        )
        val tempButton = Button(this).apply {
            text = "\u00B0C \u0432\u043E \u0412\u043B\u0430\u0434\u0438\u0432\u043E\u0441\u0442\u043E\u043A\u0435"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            isAllCaps = false
            stateListAnimator = null
            setTextColor(Color.WHITE)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    orientation = GradientDrawable.Orientation.TOP_BOTTOM
                    colors = intArrayOf(Color.parseColor("#2FB573"), Color.parseColor("#1E8E5A"))
                    cornerRadius = dp(18).toFloat()
                    setStroke(dp(1), Color.parseColor("#4CD695"))
                },
                null
            )
        }
        tempButton.setOnClickListener { fetchTemperature() }
        tempRow.addView(
            tempButton,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT)
        )

        setContentView(root)
    }

    private fun makeKey(key: String): Button {
        val button = Button(this)
        button.text = key
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
        button.isAllCaps = false
        button.stateListAnimator = null

        val bgColors: IntArray
        val textColor: Int
        val strokeColor: Int?
        when {
            key == "=" -> {
                bgColors = intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#6366F1"))
                textColor = Color.WHITE
                strokeColor = null
            }
            key == "C" || key == "\u232B" -> {
                bgColors = intArrayOf(Color.parseColor("#3A2530"))
                textColor = Color.parseColor("#FF8A80")
                strokeColor = Color.parseColor("#7C4650")
            }
            key == "." || (key.length == 1 && key[0].isDigit()) -> {
                bgColors = intArrayOf(Color.parseColor("#232836"))
                textColor = Color.parseColor("#F2F4F8")
                strokeColor = Color.parseColor("#39415A")
            }
            else -> {
                bgColors = intArrayOf(Color.parseColor("#272E45"))
                textColor = Color.parseColor("#BFA9FF")
                strokeColor = Color.parseColor("#4A5480")
            }
        }

        val background = GradientDrawable().apply {
            if (bgColors.size > 1) {
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                colors = bgColors
            } else {
                setColor(bgColors[0])
            }
            cornerRadius = dp(18).toFloat()
        }
        button.background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), background, null)
        if (strokeColor != null) background.setStroke(dp(1), strokeColor)
        button.setTextColor(ColorStateList.valueOf(textColor))

        return button
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun onKey(key: String) {
        when (key) {
            "C" -> {
                expression.setLength(0)
                justEvaluated = false
                updateDisplay()
            }
            "\u232B" -> {
                if (expression.isNotEmpty()) expression.deleteCharAt(expression.length - 1)
                justEvaluated = false
                updateDisplay()
            }
            "=" -> evaluate()
            else -> {
                if (justEvaluated && (key == "(" || key == "." || key[0].isDigit())) {
                    expression.setLength(0)
                }
                expression.append(key)
                justEvaluated = false
                updateDisplay()
            }
        }
    }

    private fun evaluate() {
        val text = expression.toString().filterNot { it.isWhitespace() }
        if (text.isEmpty()) return
        try {
            val result = Parser(text).parse().stripTrailingZeros().toPlainString()
            expression.setLength(0)
            expression.append(result)
            justEvaluated = true
            updateDisplay()
        } catch (e: Exception) {
            display.text = "\u041E\u0448\u0438\u0431\u043A\u0430"
            preview.visibility = View.GONE
        }
    }

    private fun updateDisplay() {
        val text = if (expression.isEmpty()) "0" else expression.toString()
        display.text = text
        updatePreview(text)
    }

    private fun updatePreview(current: String) {
        if (justEvaluated || current == "0") {
            preview.visibility = View.GONE
            return
        }
        val result = try {
            Parser(current).parse().stripTrailingZeros().toPlainString()
        } catch (e: Exception) {
            null
        }
        if (result != null && result != current) {
            preview.text = "= $result"
            preview.visibility = View.VISIBLE
        } else {
            preview.visibility = View.GONE
        }
    }

    private fun showRandomCharacter() {
        val (char, pinyin, translation) = CHARACTERS.random()
        display.text = char.toString()
        preview.text = "$pinyin · $translation"
        preview.visibility = View.VISIBLE
    }

    private fun fetchTemperature() {
        if (fetchingTemp) return
        fetchingTemp = true
        preview.text = "\u0417\u0430\u0433\u0440\u0443\u0437\u043A\u0430\u2026"
        preview.visibility = View.VISIBLE
        Executors.newSingleThreadExecutor().execute {
            val text = try {
                val connection = URL(TEMP_URL).openConnection() as HttpURLConnection
                connection.connectTimeout = 8000
                connection.readTimeout = 8000
                val json = connection.inputStream.bufferedReader().use { it.readText() }
                formatTemperature(json) ?: "\u041D\u0435 \u0443\u0434\u0430\u043B\u043E\u0441\u044C \u043F\u043E\u043B\u0443\u0447\u0438\u0442\u044C"
            } catch (e: Exception) {
                "\u041D\u0435\u0442 \u0441\u0435\u0442\u0438"
            }
            Handler(Looper.getMainLooper()).post {
                fetchingTemp = false
                preview.text = text
                preview.visibility = View.VISIBLE
            }
        }
    }

    private fun formatTemperature(json: String): String? {
        val block = json.indexOf("\"current_weather\":{")
        if (block < 0) return null
        val key = "\"temperature\":"
        val start = json.indexOf(key, block)
        if (start < 0) return null
        var i = start + key.length
        while (i < json.length && json[i] == ' ') i++
        var end = i
        while (end < json.length && (json[end].isDigit() || json[end] == '-' || json[end] == '.')) end++
        val value = json.substring(i, end).toDoubleOrNull() ?: return null
        val whole = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
        val sign = if (value > 0) "+" else ""
        return "\u0412\u043B\u0430\u0434\u0438\u0432\u043E\u0441\u0442\u043E\u043A: $sign$whole\u00B0C"
    }

    companion object {
        private const val TEMP_URL =
            "https://api.open-meteo.com/v1/forecast?latitude=43.1155&longitude=131.8855&current_weather=true"

        private val CHARACTERS = listOf(
            Triple('我', 'wǒ', 'я'),
            Triple('你', 'nǐ', 'ты'),
            Triple('他', 'tā', 'он'),
            Triple('她', 'tā', 'она'),
            Triple('好', 'hǎo', 'хороший'),
            Triple('是', 'shì', 'быть, являться'),
            Triple('不', 'bù', 'не (отрицание)'),
            Triple('中', 'zhōng', 'середина; китайский'),
            Triple('国', 'guó', 'страна'),
            Triple('人', 'rén', 'человек'),
            Triple('大', 'dà', 'большой'),
            Triple('小', 'xiǎo', 'маленький'),
            Triple('上', 'shàng', 'вверх; наверху'),
            Triple('下', 'xià', 'вниз; внизу'),
            Triple('多', 'duō', 'много'),
            Triple('少', 'shǎo', 'мало'),
            Triple('学', 'xué', 'учиться'),
            Triple('爱', 'ài', 'любить; любовь'),
            Triple('吃', 'chī', 'есть, кушать'),
            Triple('喝', 'hē', 'пить'),
            Triple('看', 'kàn', 'смотреть, читать'),
            Triple('听', 'tīng', 'слушать'),
            Triple('说', 'shuō', 'говорить'),
            Triple('读', 'dú', 'читать'),
            Triple('写', 'xiě', 'писать'),
            Triple('水', 'shuǐ', 'вода'),
            Triple('米', 'mǐ', 'рис; зерно'),
            Triple('茶', 'chá', 'чай'),
            Triple('猫', 'māo', 'кошка'),
            Triple('狗', 'gǒu', 'собака'),
            Triple('天', 'tiān', 'небо; день'),
            Triple('日', 'rì', 'солнце; день'),
            Triple('月', 'yuè', 'луна; месяц'),
            Triple('山', 'shān', 'гора'),
            Triple('河', 'hé', 'река'),
            Triple('家', 'jiā', 'дом; семья'),
            Triple('钱', 'qián', 'деньги'),
            Triple('快', 'kuài', 'быстрый; скоро'),
            Triple('慢', 'màn', 'медленный'),
            Triple('谢', 'xiè', 'благодарить')
        )
    }
}

private class Parser(private val input: String) {

    companion object {
        private val MC = MathContext(28, RoundingMode.HALF_UP)
    }

    private var pos = 0

    fun parse(): BigDecimal {
        val value = expr()
        if (pos != input.length) throw IllegalArgumentException("unexpected characters at position $pos")
        return value
    }

    private fun expr(): BigDecimal {
        var value = term()
        while (true) {
            when (peek()) {
                '+' -> { pos++; value += term() }
                '-', '\u2212' -> { pos++; value -= term() }
                else -> return value
            }
        }
    }

    private fun term(): BigDecimal {
        var value = factor()
        while (true) {
            when (peek()) {
                '*', '\u00D7' -> { pos++; value *= factor() }
                '/', '\u00F7' -> {
                    pos++
                    val divisor = factor()
                    if (divisor.signum() == 0) throw ArithmeticException("division by zero")
                    value = value.divide(divisor, MC)
                }
                else -> return value
            }
        }
    }

    private fun factor(): BigDecimal {
        when (peek()) {
            '-', '\u2212' -> { pos++; return factor().negate() }
            '+' -> { pos++; return factor() }
            else -> return primary()
        }
    }

    private fun primary(): BigDecimal {
        val c = peek() ?: throw IllegalArgumentException("unexpected end of input")
        if (c == '(') {
            pos++
            val value = expr()
            if (peek() != ')') throw IllegalArgumentException("expected ')'")
            pos++
            return value
        }
        return number()
    }

    private fun number(): BigDecimal {
        val start = pos
        var dotSeen = false
        while (pos < input.length) {
            val c = input[pos]
            if (c.isDigit()) {
                pos++
            } else if (c == '.' && !dotSeen) {
                dotSeen = true
                pos++
            } else {
                break
            }
        }
        var token = input.substring(start, pos)
        if (token.endsWith(".")) token = token.dropLast(1)
        if (token.isEmpty()) throw IllegalArgumentException("expected number")
        return try {
            BigDecimal(token)
        } catch (e: NumberFormatException) {
            throw IllegalArgumentException("invalid number: $token")
        }
    }

    private fun peek(): Char? = if (pos < input.length) input[pos] else null
}